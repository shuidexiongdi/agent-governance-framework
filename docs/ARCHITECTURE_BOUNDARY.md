# 架构边界与扩展点

## 1. 分层职责

| 层 | 仓库 / 模块 | 放什么 | 不放什么 |
|---|---|---|---|
| 治理层 | `agent-governance-spring-boot-starter` | 与具体业务无关的治理机制：身份上下文、意图路由、ACL/RBAC、HITL、审计、评测平台与门禁、技能版本、多租户路由、输入安全、统一执行管线、可观测性、AG-UI 协议 | 任何业务规则、业务表、业务页面、业务术语 |
| 应用基础层 | `agent-app-spring-boot-starter` | 启动一个合规 Agent 应用的通用外壳：`agent.app.*` 配置、demo/prod 身份接入、prod 多租户数据源与 Redis 容器、演示内存 Redis、独立管理端口、通用运营页 `admin.html`、治理数据只读接口、请求体大小上限、H2 通用建表脚本 | 业务接口、业务页面、业务种子数据、业务模型调用 |
| 业务场景层 | 独立仓库（如 `contract-callback-qc`） | 场景 Agent 业务逻辑、领域规则、案例/知识数据、业务 REST 接口、业务 UI、场景专属 `application*.yml`/`intent-tree.yaml`/业务建表与种子、业务评测集、技能基线 Seeder、业务审计归档实现 | 身份解析/租户配置/管理端口/通用运营页等基础设施（应使用框架提供的） |

## 2. 包结构约定

```
com.bank.agent.governance.*        治理层（Starter 自动装配）
com.bank.agent.app.config.*        应用基础层自动配置与属性
com.bank.agent.app.security.*      demo/prod 身份接入
com.bank.agent.app.demo.*          demo 内存 Redis
com.bank.agent.app.web.*           通用 Web 基础设施
com.bank.<业务>.…                   各业务应用自己的包
```

Spring Boot 自动装配入口固定在各自 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`，业务应用主类只需 `@SpringBootApplication`（扫描自身包），无需手动 `@Import`。

## 3. 扩展点（SPI）

| 扩展点 | 接口 | 用途 |
|---|---|---|
| 身份解析 | `JwtTokenParser` | 接行内统一认证/网关 JWT 验签；demo 使用 `HeaderTokenParser` |
| 工具/技能权限 | `PermissionRepository` + `SkillPermissionGuard` | 自定义权限存储或接行内权限系统 |
| 接口权限点 | `@RequirePermission("...")` + `RbacRolePolicy` (`agent.governance.rbac.roles.*`) | 管理面内置权限点；业务自定义权限点通过角色矩阵授权，支持方法级/类级注解 |
| 评测执行 | `EvalCaseExecutor` | 场景应用把自身 Agent 接入评测跑批（实现 `execute(EvalCase)`） |
| 评测裁判 | `Judger` (`RuleJudger`/`HumanJudger`/`LlmJudger`) | 规则/人工/模型裁判 |
| 技能产物存储 | `SkillArtifactStore` | 默认 JDBC 表；可接资产平台 |
| 审计冷归档 | `AuditArchiveSink` | 应用基础层默认提供 `JsonlFileAuditArchiveSink`（`agent.app.audit.archive-root` 开启，按 tenant/日期 JSONL）；对象存储等由业务实现覆盖 |
| 记忆存储 | `MemoryStore` | 默认 JDBC；可替换 |
| 业务 Agent 编排 | `AgentInvocationPipeline` + 业务 `InvocationExecutor` | 场景业务逻辑入口（必须走此管线） |
| 安全策略 | `SecurityPolicyRepository` | 默认从配置中心读取，可接行内策略平台 |
| 观测扩展 | `AgentHookProvider` / `InvocationHook` | 追加自定义 Hook（注意 `order`，不得绕过治理 Hook） |
| AG-UI 业务适配 | `AguiAdapter` | `ag-ui.enabled=true` 时必需；把业务执行映射为 AG-UI Run 的事件/状态 |

## 4. 依赖与构建边界

- 业务仓库只依赖 Maven 坐标（`com.bank.agent:agent-app-spring-boot-starter` / `agent-governance-spring-boot-starter`），不通过相对路径引用框架源码。
- 开发期：先在框架仓库执行 `mvn install`（或发布到行内私服），业务仓库再构建。
- 升级框架：业务仓库修改依赖版本号；框架变更须保持 `agent.governance.*` / `agent.app.*` 配置键与对外契约向后兼容，破坏性变更提升版本号并在框架 `README` 记录迁移说明。
- 职责边界检查建议接入 CI：业务仓库禁止新增 `com.bank.agent.governance` / `com.bank.agent.app` 包下的类（框架代码只从依赖引入），框架仓库禁止出现业务场景词（如 `contract-callback-qc`、`qc.contract_review` 等）。
- 版本治理：框架根 pom 即 parent/BOM，统一 Spring Boot/依赖/插件版本；业务应用在 `dependencyManagement` 中 `import` `com.bank.agent:agent-governance-framework` BOM 后，Starter 依赖无需写版本号。
- 错误响应契约：统一为 `{code, error, message, traceId, timestamp}`（`ErrorResponse`）；治理异常 `GovernanceExceptionHandler` 最高优先级，应用兜底 `AgentExceptionHandler` 最低优先级；所有 Controller 校验错误也使用 `ErrorResponse`，不再返回仅含 `message`/`error` 的自定义结构。
- 端口隔离与管理面：所有管理接口位于 `/admin/**`（管理门户 `/admin/api/**`、遗留治理管理接口 `/admin/api/governance/**`），仅管理端口可达；隔离由 `agent.governance.rbac.isolate-ports` 独立控制，不随 `rbac.enabled` 关闭；prod 由 `ProdComplianceGuard` 强制开启。
- 配置开关语义：`hitl.enabled` 控制 `@Sensitive` 是否挂起审批（关闭时放行并写审计）；`eval.enabled` 控制管线评测样本采集；统一执行管线不可关闭（无 `pipeline.enabled`）。
