# 金融监管合规基线核对清单

> 用途：新场景 Agent 上线前由研发、合规/风险、运维三方共同核对。框架提供默认技术控制；标注“应用责任”的条目需业务场景自行落地。

## A. 身份与接入

| # | 控制要求 | 框架实现 | 默认 | 应用责任 |
|---|---|---|---|---|
| A1 | 生产身份不可伪造，角色来自可信凭证而非请求体 | `DefaultJwtTokenParser` 校验网关 JWT（HMAC、`issuer`/`audience`/`clock-skew-seconds`）；`AgentContext` 注入线程上下文；可替换 `JwtTokenParser` SPI | prod 默认启用；`JWT_SECRET` ≥32 字节、`issuer` 必须非空，缺失启动失败 | 通过环境变量/KMS 注入密钥；网关签发/轮换 JWT；如需 RS256/JWKS 实现 `JwtTokenParser` SPI |
| A2 | 请求未认证即拒绝（fail-closed） | `TenantContextFilter` 未解析到身份返回 401；`auth.allow-anonymous=false`；prod 启动校验 `auth.enabled=true` 且禁止匿名 | 是 | 不得设置 `allow-anonymous: true` 或关闭 `auth.enabled` |
| A3 | demo 身份开关不可带入生产 | `agent.app.auth.header-identity-enabled` 在 prod 默认关闭；开启才走 `HeaderTokenParser` | prod 关闭 | 上线评审确认该配置未开启，且移除临时 Header 联调配置 |
| A4 | 变更可追溯到人 | `AgentContext` 的 userId/channel/sessionId + traceId 进入审计与指标；prod JWT 缺少 scenario 时以 `agent.app.scenario` 兜底 | 是 | 网关透传真实用户标识；配置 `agent.app.scenario` |
| A5 | 探活不绕过业务鉴权 | prod 仅放行 `agent.app.auth.public-paths`（默认 `/actuator/health`、`/actuator/health/**`），其余仍强制认证 | 是 | 如需暴露其它公开端点须走评审并同步安全组 |

## B. 租户隔离与数据安全

| # | 控制要求 | 框架实现 | 默认 | 应用责任 |
|---|---|---|---|---|
| B1 | 多租户数据物理/逻辑隔离 | `TenantRoutingDataSource` + schema-per-tenant；`connectionInitSql` 设置 `search_path`、`app.current_tenant`、`app.current_schema` | prod 按 `TENANTS` 白名单装配 | 执行 `pg-schema-per-tenant.sql` 建 schema/RLS/CHECK |
| B2 | 纵深防御防跨租户读写 | PG RLS 双条件 + `CHECK (tenant_id=本schema租户)` + `FORCE ROW LEVEL SECURITY` | 脚本提供 | DBA 核实策略生效、应用账号非 superuser |
| B3 | 缓存/中间件隔离 | `TenantScopedStringRedisTemplate`：key 自动加 `tenant:{id}:` 前缀 | 开启 | 新增 Redis 操作须走 Scoped Template |
| B4 | 敏感数据脱敏 | `AuditLogger` 对身份证/银行卡脱敏；参数只存 SHA-256 摘要 | 是 | 业务表/日志中敏感字段按行内规范脱敏；禁止打印明文转写/证件号到日志 |
| B5 | 未授权租户拒绝 | `TenantSchemaResolver` 白名单校验，fail-closed；prod 启动校验 `tenant.enabled=true` 且 `tenants` 非空，不满足拒绝启动 | 是 | 租户清单与 `pg-schema-per-tenant.sql` 的 `-v tenants=...` 保持一致 |

## C. 权限与职责分离

| # | 控制要求 | 框架实现 | 默认 | 应用责任 |
|---|---|---|---|---|
| C1 | 最小权限、接口鉴权 | 内置管理权限 + 业务自定义权限点字符串；`@RequirePermission` 方法/类级 + `RbacAspect/RbacGuard`；角色矩阵 `agent.governance.rbac.roles.*`；管理端统一 `/admin/**` 并逐方法标注 | 管理面全部标注；业务接口按需标注（未标注=仅身份校验）；prod 启动强校验 `rbac.enabled=true` | 业务接口必须标注 `@RequirePermission("biz.xxx")` 并在角色矩阵授权；未授权统一 403 |
| C2 | 管理面与业务面隔离 | 独立管理端口（`admin-port`）+ `AdminPortIsolationFilter` 业务口访问 `/admin/**` 返回 403；隔离由 `isolate-ports` 独立控制、不随 `rbac.enabled` 关闭；`allow-role-switch-for-demo` prod 强校验为 false | 开启；prod 启动强校验 `isolate-ports=true` | 运维安全组仅放行内网访问管理端口 |
| C3 | 职责分离：提交人不能审批自己；配置管理员无审批权 | `ApprovalService.decide` 校验 approver ≠ 提交人 + 角色矩阵中 ADMIN 不含 `APPROVAL_DECIDE` | 内置矩阵；审批人从上下文取 | 自定义角色矩阵时保留 SoD 约束 |
| C4 | 越权拒绝留痕 | 拒绝返回 403；`RbacGuard` 写 `rbac_denied` 审计 | 是 | 定期审计 `rbac_denied` 事件 |

## D. 人工终审（HITL）与关键操作控制

| # | 控制要求 | 框架实现 | 默认 | 应用责任 |
|---|---|---|---|---|
| D1 | 高风险/影响客户权益的动作必须人工审批 | `@Sensitive` 切面挂起，生成审批单；审批通过后恢复执行，拒绝/过期抛异常 | HITL 开启，审批单 86400s 有效期 | 识别高风险动作并标注 `@Sensitive`，拆独立 Bean |
| D2 | 审批单幂等、防重复消费 | `ApprovalService` Redis 幂等键 + 审批单租户前缀 | 是 | 敏感方法副作用需幂等（恢复时会重跑） |
| D3 | 审批行为可追溯 | 审批请求/决策写审计（`approval_requested` 等） | 是 | 审批人角色配置（`approver-roles`）与行内岗位一致 |

## E. 审计、评测与变更管理

| # | 控制要求 | 框架实现 | 默认 | 应用责任 |
|---|---|---|---|---|
| E1 | 全链路留痕：谁、何时、对什么、做了什么决策 | `AgentInvocationPipeline` Hook 链（安全→治理前置→观测/评测→审计）+ `AuditLogger` 双通道（表 + JSON 日志）；配置 `agent.app.audit.archive-root` 自动启用 `JsonlFileAuditArchiveSink` 文件冷归档 | 开启；`retention-days=3650` 为口径声明 | 审计表归档/备份策略；生产配置归档目录持久卷，或自定义 `AuditArchiveSink` 接对象存储 |
| E2 | 日志留存满足业务存续期 | `retention-days=3650` 仅声明留存口径（框架不自动删除审计数据） | 3650 天 | 由 DBA 配置分区/生命周期策略与备份；`AuditArchiveSink` 接冷归档 |
| E3 | 输入安全：提示词注入/敏感词/内容审核 | `InputSecurityFilter` 在管线最前执行，规则从配置中心热更新，命中写审计 | 开启；prod 未显式配置时默认 fail-close（显式 fail-open 会告警） | 如确需放宽须显式配置 `agent.governance.security.fail-open=true` 并做风险评审 |
| E4 | 变更受控：配置/技能可灰度、可回滚 | `ConfigVersionRegistry`（Pub/Sub 热更新、历史版本回滚）；`SkillRegistry`（v1 基线→灰度→转正→回滚） | 开启 | 变更走评审；生产禁用 demo 角色切换 |
| E5 | 模型/规则变更前必须评测门禁 | `EvalRunner` + `EvalGate`（准确率/误报漏报/P95/HITL 率、基线对比、关键样本不变量、高风险切片、逐例回归） | `require-gate=true` | 维护审批过的评测集（`EvalCase` 元数据/approval 流程），发布技能绑定通过的门禁报告 |
| E6 | 结论可解释、证据可回放 | 审计 `decision_path`、`traceId`；评测报告保留四维证据 | 是 | 业务输出附证据行号/规则编号（参考质检应用做法） |

## F. 稳定性与可观测性

| # | 控制要求 | 框架实现 | 默认 | 应用责任 |
|---|---|---|---|---|
| F1 | 关键链路指标可监控告警 | 六层指标 `agent.governance.<layer>.*`（access/intent/execution/tool/knowledge/presentation），带 scenario/outcome 标签；错误响应统一含 `traceId/timestamp` | 开启 | 引入 actuator/prometheus 并配置告警阈值；`metrics.tags.application` 标识应用 |
| F2 | 超时/大请求防护 | `RequestSizeLimitFilter` 413 拒绝超限请求；业务超时由应用控制（参考质检应用 30s 504） | 默认 2MB，路径 `/api/**` | 按场景调整 `agent.app.request-limit.*`；对模型/下游调用设置超时与降级 |
| F3 | 阻断/失败可观测 | `agent_invocation_failed` 审计、`execution_blocked/error` 指标、biz 日志 | 是 | 对阻断率、错误率设监控 |
| F4 | 故障隔离不影响治理闭环 | Hook/审计异常捕获不吞主流程；审批拒绝显式返回 403 | 是 | 压测与故障演练纳入上线检查 |

## G. 上线前必须确认的“反模式”

- [ ] 业务代码绕过 `AgentInvocationPipeline` 直接调模型/工具
- [ ] prod 配置开启 `agent.app.auth.header-identity-enabled=true`、`auth.allow-anonymous=true`、关闭 `auth.enabled`/`rbac.enabled`、开启 `allow-role-switch-for-demo=true` 或关闭 `isolate-ports`（上述配置 prod 启动会被 ProdComplianceGuard 拒绝）
- [ ] `@Sensitive` 方法自调用导致切面失效
- [ ] 审批人角色配置使提交人/ADMIN 具备审批权
- [ ] 审计/日志打印明文证件号、银行卡号、完整转写
- [ ] 技能变更未绑定通过的门禁报告即发布
- [ ] 管理端口暴露公网或业务端口可访问 `/admin/**`
