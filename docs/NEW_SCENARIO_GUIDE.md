# 新场景 Agent 接入指南

本文说明如何基于本框架快速开发一个**满足金融监管要求**的新场景 Agent。参考实现：`examples/quickstart-agent`（4 个 Java 类：启动类/Agent 服务/@Sensitive 敏感动作/控制器 + 4 个资源文件：application.yml、application-prod.yml、intent-tree.yaml、quickstart-data.sql）。

## 1. 创建场景工程

```bash
cp -r examples/quickstart-agent ../my-scenario-agent
cd ../my-scenario-agent
```

修改 `pom.xml`：

```xml
<groupId>com.bank.my</groupId>
<artifactId>my-scenario-agent</artifactId>
<dependencies>
  <dependency>
    <groupId>com.bank.agent</groupId>
    <artifactId>agent-app-spring-boot-starter</artifactId>
    <version>1.0.0-SNAPSHOT</version>
  </dependency>
  <dependency>
    <groupId>com.bank.agent</groupId>
    <artifactId>agent-governance-spring-boot-starter</artifactId>
    <version>1.0.0-SNAPSHOT</version>
  </dependency>
</dependencies>
```

框架制品发布到行内私服后，将版本号改为正式版本即可。

## 2. 准备配置（application.yml）

必须明确的差异项：

```yaml
agent:
  app:
    scenario: my_scenario                 # 场景标识：写入审计/指标/工作区/租户
    request-limit:
      max-body-bytes: 2097152
      paths: ["/api/my/**"]
  governance:
    application: my-scenario-agent
    config:
      intent-tree-path: classpath:intent-tree.yaml
    hitl:
      approver-roles: [COMPLIANCE]
    rbac:
      admin-port: ${ADMIN_PORT:18091}      # 独立管理端口
      roles:                               # 同名角色覆盖内置矩阵；可授权业务自定义权限点
        ADMIN: [CONFIG_WRITE, SKILL_PUBLISH, EVAL_RUN, EVAL_READ, RBAC_READ, biz.demo.run]
        COMPLIANCE: [APPROVAL_DECIDE, AUDIT_READ, EVAL_READ, biz.demo.run]
        AUDITOR: [AUDIT_READ, EVAL_READ]
        QC: [biz.demo.run]
```

- demo（本地）：`spring.profiles.active=demo`，自动使用 Header 身份 + 内存 Redis + H2。
- prod：`SPRING_PROFILES_ACTIVE=prod`，自动走 JWT + 真实 PostgreSQL 多租户 + 真实 Redis；模板见 `examples/quickstart-agent/src/main/resources/application-prod.yml`，需提供 `JWT_SECRET`、`PG_PASSWORD`、`REDIS_PASSWORD`、`TENANTS`。**不要在 prod 打开 `agent.app.auth.header-identity-enabled`**。
- prod 启动强校验：未开启 `tenant.enabled=true`、`auth.enabled=true`、`rbac.enabled=true`、`rbac.isolate-ports=true`，或配置了 `auth.allow-anonymous=true`、`rbac.allow-role-switch-for-demo=true`、`auth.issuer` 为空、租户白名单为空时应用直接拒绝启动；健康检查默认放行 `/actuator/health`（可配 `agent.app.auth.public-paths`）。
- 开启 `agent.governance.ag-ui.enabled=true` 时必须提供 `AguiAdapter` 实现 Bean（否则 AG-UI 网关不装配，不会启动失败但无 `/api/agui/**` 端点）。
- prod 默认值：输入安全 `fail-open=false`（检测异常即拒绝，显式 `true` 会告警）；JWT 支持 `issuer`/`audience`/`clock-skew-seconds` 校验；配置 `agent.app.audit.archive-root` 启用默认文件冷归档。
- 错误响应统一为 `{code, error, message, traceId, timestamp}`（治理异常最高优先级，应用层兜底 400/404/405/500）。

## 3. 定义意图与权限基线

1. `src/main/resources/intent-tree.yaml`：每个意图声明 `id / patterns / skill / risk / hitl`。高风险或需人工终审的意图必须 `risk: HIGH` 或 `hitl: true`。
2. 演示/初始化数据 `db/quickstart-data.sql`：
   - `acl_agent_policy`：Agent 级策略 `NONE`（或按需 `FILTER/REJECT`）
   - `acl_skill_policy`：每个 Skill 的放行/过滤/拒绝策略
   - `acl_user_role`：用户角色绑定（审批权限来自 RBAC 而非请求体）
3. 生产环境按租户写入对应 schema（见 `pg-schema-per-tenant.sql`）。

## 4. 写业务 Agent：只接统一执行管线

```java
InvocationRequest request = InvocationRequest.builder()
        .agentId("my-agent")
        .scenario("my_scenario")
        .query(query)
        .sessionId(sessionId)
        .build();

InvocationResult result = pipeline.invoke(request, ctx -> {
    // 只写业务逻辑；入参安全、意图路由、ACL、风险识别、工作区、审计、指标由 Hook 完成
    return myBusinessService.handle(ctx.getQuery(), ctx);
});
```

业务接口权限：在 Controller 方法或类上标注权限点（内置名或自定义字符串），未授权返回 403 统一错误体：

```java
@PostMapping("/ask")
@RequirePermission("biz.demo.run")
public ResponseEntity<?> ask(@RequestBody AskRequest req) { ... }
```

关键约束：
- **不要绕过 `AgentInvocationPipeline` 直接调模型/工具**，否则审计与安全链路断裂。
- 高风险动作（改动业务状态、对外发送、资金/合约类结论提交）必须声明为独立 Spring Bean 上的 `@Sensitive` 方法：

```java
@Component
public class MySensitiveAction {
    @Sensitive(value = "my.close_case", level = RiskLevel.HIGH,
            approverRole = "COMPLIANCE", reason = "高风险结论提交")
    public void closeCase(String caseId) { ... }
}
```

不能与调用方写在同一个类里自调用（Spring AOP 代理会失效）。

## 5. 技能版本与评测门禁（可选但推荐）

- 启动时用 `SkillRegistry.bootstrap(skillId, spec, "system-seeder")` 建立 v1 基线；
- 预置评测集并对接 `EvalCaseExecutor`，改规则/提示词前先跑 `EvalRunner` + `EvalGate`；
- 发布技能新版本必须携带 `passed=true` 的门禁报告（`agent.governance.skill-hub.require-gate=true`），先灰度后转正，异常可回滚。

## 6. 本地验证清单

```bash
mvn test                       # 含框架上下文冒烟
mvn spring-boot:run            # demo 模式
# 1) 正常请求：200 且 decision=ROUTED
# 2) 注入攻击文本：400 input_security_blocked
# 3) 高风险意图：PENDING_APPROVAL + approvalId
# 4) 浏览器打开 http://localhost:18091/admin 查看审计/配置/技能/审批/RBAC
# 5) 访问 /api/** 不带 X-Tenant-Id：401
```

## 7. 上线前检查

逐项对照 [`FINANCIAL_COMPLIANCE_CHECKLIST.md`](FINANCIAL_COMPLIANCE_CHECKLIST.md)，并确认：

- [ ] `SPRING_PROFILES_ACTIVE=prod`，`agent.app.auth.header-identity-enabled` 未启用
- [ ] `JWT_SECRET`、PG/Redis 凭据来自环境变量/KMS，无明文配置
- [ ] 已按 `pg-schema-per-tenant.sql` 初始化 schema、RLS、默认 ACL，且 `-v tenants=...` 与 `TENANTS` 一致
- [ ] prod 启动校验通过（`tenant.enabled=true`、`auth.enabled=true`、`rbac.enabled=true`、`isolate-ports=true`、`allow-role-switch-for-demo=false`、租户白名单非空、`auth.issuer` 非空）；健康检查默认仅放行 `/actuator/health`
- [ ] 若开启 AG-UI，已提供 `AguiAdapter` Bean 并为相关角色授予 `agui.run` 权限点
- [ ] 审批角色与 RBAC 矩阵符合职责分离要求（提交人不能审批、ADMIN 无审批权）
- [ ] 审计留存期满足监管要求，冷归档 `AuditArchiveSink` 已接入
- [ ] 管理端口仅内网/安全组可达
