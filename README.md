# agent-governance-framework

金融智能体**应用基础框架**。目标：让新业务场景只写“业务 Agent 本身”，即可获得满足金融监管要求的身份鉴别、租户隔离、权限与职责分离、人工终审、全链路审计、评测门禁、技能灰度与可观测性。

> 本仓库由原 `finance-agent-governance` 工程拆分而来；业务应用（如 `contract-callback-qc` 契约回访质检）作为独立仓库依赖本框架的 Starter 制品。

## 一、模块

| 模块 | 定位 | 内容 |
|---|---|---|
| `agent-governance-spring-boot-starter` | 治理层 Starter | 身份上下文（JWT/Header）、工作区隔离、意图路由、三级 ACL、RBAC、HITL、全链路审计、配置版本与灰度、评测平台与发布门禁、技能版本（SkillsHub）、输入安全、统一执行管线、六层可观测性、多租户隔离（schema-per-tenant + RLS + Redis 前缀）、AG-UI |
| `agent-app-spring-boot-starter` | 应用基础 Starter | `agent.app.*` 统一配置；demo/prod 身份接入（demo Header / prod 默认 JWT）；prod 多租户连接池与 Redis Pub/Sub；独立管理端口；通用运营页（`/admin.html`）；治理数据只读接口（demo）；请求体大小上限；H2 演示建表脚本 |
| `examples/quickstart-agent` | 新场景模板 | 最小合规 Agent 示例：仅依赖两个 Starter，拿到意图路由、ACL、输入安全、审计、HITL（`@Sensitive`）、RBAC 运营页，无治理样板代码 |

依赖方向（单向，禁止反向）：

```
业务场景应用（如 contract-callback-qc）
        │  依赖
        ▼
agent-app-spring-boot-starter（应用基础层）
        │  依赖
        ▼
agent-governance-spring-boot-starter（治理层）
```

## 二、合规能力基线（框架自带）

| 监管关注点 | 框架落点 |
|---|---|
| 身份鉴别与不可抵赖 | 生产 profile 默认走 `DefaultJwtTokenParser` 校验网关 JWT（HMAC `JWT_SECRET` ≥ 32 字节，缺失启动失败；支持 `issuer`/`audience`/`clock-skew-seconds` 校验，prod 强校验 issuer 非空；自定义认证实现 `JwtTokenParser` SPI）；demo 的 `X-*` Header 身份仅限本地演示，生产需显式 `agent.app.auth.header-identity-enabled=true` 才会启用并记录告警 |
| 租户隔离与数据边界 | `TenantRoutingDataSource` 按租户路由独立数据源，`connectionInitSql` 绑定 `search_path` 与 `app.current_tenant/app.current_schema`；`pg-schema-per-tenant.sql` 提供 RLS + CHECK 双层防御 + FORCE RLS；Redis key 强制 `tenant:{tenantId}:` 前缀；租户不在白名单直接拒绝（fail-closed） |
| 最小权限与职责分离 | `RbacPermission` 内置管理权限 + 业务自定义权限点（字符串，如 `biz.demo.run`）；`RbacRolePolicy`（ADMIN/COMPLIANCE/AUDITOR/QC，可通过 `agent.governance.rbac.roles.*` 覆盖，支持业务权限点）；`@RequirePermission("...")` 方法级/类级统一鉴权（`RbacAspect`）；管理端口与业务端口隔离（`AdminPortIsolationFilter`，含 `/admin.html`，由 `isolate-ports` 独立控制、不随 `rbac.enabled` 关闭）；全部管理端接口收归 `/admin/**` 并声明权限点；`ApprovalService` 强制审批人 ≠ 提交人且 ADMIN 无审批权 |
| 人工终审（HITL） | `@Sensitive` 切面挂起高风险动作，审批单存 Redis（租户前缀），审批通过后恢复执行；审批/拒绝均落审计 |
| 全链路审计与留存 | `AuditLogger` 结构化 JSON + 审计表双通道；身份证/银行卡脱敏，参数只存 SHA-256 摘要；`retention-days=3650` 为留存口径声明（框架不自动删除，实际留存由数据库分区/生命周期策略落实）；配置 `agent.app.audit.archive-root` 即启用默认文件冷归档 `JsonlFileAuditArchiveSink`（按 tenant/日期 JSONL 分片），可用自定义 `AuditArchiveSink` 覆盖 |
| 输入安全与提示词注入防护 | `InputSecurityFilter` 规则从配置中心热更新，PASS/WARN/BLOCK，命中写审计；在统一管线 `INPUT_SECURITY` 阶段先于任何模型调用执行；prod profile 未显式配置时默认 `fail-open=false`（检测异常即拒绝，显式开启 fail-open 会告警） |
| 模型输出不被越权采信 | 统一执行管线固定 Hook 顺序（安全 → 治理前置 → 评估/观测 → 审计）；业务判定可把确定性规则作为门禁权威、模型仅做辅助；输入/输出均有审计与评测留痕 |
| 变更受控、可回滚 | 配置版本灰度/回滚（`ConfigVersionRegistry`，Redis Pub/Sub 热更新）；技能版本发布必须绑定通过的评测门禁报告，支持灰度→转正→回滚（`SkillRegistry`） |
| 评测与发布门禁 | `EvalRunner` 支持多次运行一致性、分层切片指标；`EvalGate` 含绝对阈值、相对基线、关键样本不变量、高风险切片硬门槛、逐例回归与证据检查 |
| 可观测与责任追踪 | `traceId/spanId` 贯穿 HTTP 与异步线程；六层指标（access/intent/execution/tool/knowledge/presentation）统一命名；审计可回放；错误响应统一为 `{code,error,message,traceId,timestamp}`（`ErrorResponse` + 最高优先级治理异常处理器 + 应用兜底 Advice） |
| 输入边界与拒绝服务防护 | `RequestSizeLimitFilter` 限制请求体上限（默认 2MB，可配路径与字节数）；`TenantContextFilter` 未认证返回 401；业务超时由应用侧控制 |

> 合规是“框架 + 应用配置 + 运维”的共同结果。框架提供技术控制与安全默认值；上线前逐项核对 [`docs/FINANCIAL_COMPLIANCE_CHECKLIST.md`](docs/FINANCIAL_COMPLIANCE_CHECKLIST.md)。

## 三、构建

```bash
mvn clean install   # 安装两个 Starter 到本地仓库并运行全部测试
mvn test            # 仅测试
```

JDK 17+、Maven 3.9+。生产运行还需 PostgreSQL、Redis（驱动由应用引入）。

## 四、快速接入新场景

直接以 `examples/quickstart-agent` 为模板复制改包名即可：

```bash
cp -r examples/quickstart-agent ../my-new-agent
cd ../my-new-agent
# 1) 改 pom：artifactId / 包名；依赖两个 Starter
# 2) 改 application.yml：spring.application.name、agent.app.scenario、agent.governance.application
# 3) 改 intent-tree.yaml：新场景意图与技能
# 4) 改 db/quickstart-data.sql：租户 ACL 基线
# 5) 实现业务 Service：调用 AgentInvocationPipeline.invoke(...)
# 6) 业务接口用 @RequirePermission("biz.xxx") 声明权限点，并在 rbac.roles 配置授权
# 7) 高风险动作用 @Sensitive 独立 Bean
mvn test
mvn spring-boot:run
```

本地启动示例：

```bash
cd examples/quickstart-agent
mvn spring-boot:run
# 业务端口 18080，运营端口 18091
curl -s -X POST http://localhost:18080/api/quickstart/ask \
  -H 'Content-Type: application/json' \
  -H 'X-Tenant-Id: tenant-a' -H 'X-User-Id: demo-user' -H 'X-Roles: QC' \
  -d '{"query":"你好，请演示一下"}'
```

详细步骤、配置模板与常见坑见 [`docs/NEW_SCENARIO_GUIDE.md`](docs/NEW_SCENARIO_GUIDE.md)。

## 五、Demo 与生产

| 能力 | demo（默认，零外部依赖） | prod（金融生产） |
|---|---|---|
| 数据库 | H2 内存库 + `db/agent-app-schema.sql` | PostgreSQL，按租户独立 schema（`db/pg-schema-per-tenant.sql`）+ RLS |
| Redis | `InMemoryRedisConfig`（仅 demo profile） | 真实 Redis，key 带租户前缀 |
| 身份 | `X-Tenant-Id/X-User-Id/X-Roles` 请求头（演示） | 网关 JWT（`DefaultJwtTokenParser` + `JWT_SECRET`） |
| 管理面 | 业务端口 + 管理端口（18090/18091） | 独立管理端口 + 安全组 + RBAC |
| 审计 | 审计表 + 结构化日志 | 审计表/归档库 + 冷归档 + 留存策略 |

生产上线前：设置 `SPRING_PROFILES_ACTIVE=prod`、`JWT_SECRET`、`PG_PASSWORD`、`REDIS_PASSWORD`、`TENANTS`；确认 `agent.app.auth.header-identity-enabled` 未开启；执行 `pg-schema-per-tenant.sql`（租户列表与 `TENANTS` 一致）并配置备份/归档。prod 启动会校验 `tenant.enabled=true`、`auth.enabled=true`、`auth.allow-anonymous=false`、`auth.issuer` 非空、`rbac.enabled=true`、`rbac.allow-role-switch-for-demo=false`、`rbac.isolate-ports=true`、租户白名单非空，不满足直接拒绝启动。

## 六、文档

- [`docs/NEW_SCENARIO_GUIDE.md`](docs/NEW_SCENARIO_GUIDE.md)：新场景 Agent 接入步骤与模板
- [`docs/FINANCIAL_COMPLIANCE_CHECKLIST.md`](docs/FINANCIAL_COMPLIANCE_CHECKLIST.md)：金融监管合规基线核对清单（框架控制 ↔ 监管要求 ↔ 应用责任）
- [`docs/ARCHITECTURE_BOUNDARY.md`](docs/ARCHITECTURE_BOUNDARY.md)：框架与业务应用的职责边界、包结构、扩展点、版本发布
- [`agent-governance-spring-boot-starter/README.md`](agent-governance-spring-boot-starter/README.md)：治理层逐项能力与指标说明
