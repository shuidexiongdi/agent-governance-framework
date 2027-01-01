package com.bank.agent.app.config;

import com.bank.agent.governance.config.GovernanceProperties;

/**
 * prod profile 合规启动校验：不满足金融监管基线配置时拒绝启动（fail-closed），
 * 避免新场景复制 demo 配置后误将租户隔离/身份校验/接口鉴权/管理面隔离关掉。
 */
final class ProdComplianceGuard {

    private ProdComplianceGuard() {
    }

    static void validate(GovernanceProperties props) {
        if (props.getTenant() == null || !props.getTenant().isEnabled()) {
            throw new IllegalStateException(
                    "prod profile 必须开启 agent.governance.tenant.enabled=true（schema-per-tenant + RLS + Redis 租户前缀），"
                            + "否则拒绝启动");
        }
        if (props.getAuth() == null || !props.getAuth().isEnabled()) {
            throw new IllegalStateException(
                    "prod profile 必须开启 agent.governance.auth.enabled=true（网关 JWT 身份校验），否则拒绝启动");
        }
        if (props.getAuth().isAllowAnonymous()) {
            throw new IllegalStateException(
                    "prod profile 禁止 agent.governance.auth.allow-anonymous=true，否则拒绝启动");
        }
        if (props.getAuth().getIssuer() == null || props.getAuth().getIssuer().isBlank()) {
            throw new IllegalStateException(
                    "prod profile 必须配置 agent.governance.auth.issuer（JWT 签发方校验），否则拒绝启动");
        }
        if (props.getRbac() == null || !props.getRbac().isEnabled()) {
            throw new IllegalStateException(
                    "prod profile 必须开启 agent.governance.rbac.enabled=true（接口级权限校验），否则拒绝启动");
        }
        if (props.getRbac().isAllowRoleSwitchForDemo()) {
            throw new IllegalStateException(
                    "prod profile 禁止 agent.governance.rbac.allow-role-switch-for-demo=true（角色必须来自网关 JWT），"
                            + "否则拒绝启动");
        }
        if (!props.getRbac().isIsolatePorts()) {
            throw new IllegalStateException(
                    "prod profile 必须开启 agent.governance.rbac.isolate-ports=true（管理面与业务面端口隔离），"
                            + "否则拒绝启动");
        }
        if (props.getTenant().getTenants() == null || props.getTenant().getTenants().isEmpty()) {
            throw new IllegalStateException(
                    "prod profile 必须显式配置 agent.governance.tenant.tenants 白名单（或通过 TENANTS 环境变量提供），"
                            + "否则拒绝启动");
        }
    }
}
