package com.bank.agent.governance.rbac;

import com.bank.agent.governance.config.GovernanceProperties;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 阶段四-4：角色 → 权限点映射（RBAC）。
 *
 * <p>职责分离（SoD）内置约束：</p>
 * <ul>
 *   <li>ADMIN（系统管理员）：可发配置/灰度技能/跑评测，但<b>没有</b> APPROVAL_DECIDE 审批权，
 *       也没有审计读权限——"发配置的人不能审批自己触发的高风险结论"；</li>
 *   <li>COMPLIANCE（合规官）：有审批权 + 审计读 + 评测读，但<b>没有</b> CONFIG_WRITE/SKILL_PUBLISH——
 *       "审批的人不能改配置"；</li>
 *   <li>AUDITOR（审计员）：只读审计与评测，无任何写权限。</li>
 * </ul>
 * 权限矩阵可通过 {@code agent.governance.rbac.roles.*} 覆盖，便于对接企业自己的角色体系。
 * 权限点既可以是内置管理权限（{@link RbacPermission} 名称），也可以是业务自定义字符串
 * （如 {@code biz.qc.run}），由业务接口 {@code @RequirePermission("biz.qc.run")} 引用。
 */
public class RbacRolePolicy {

    private final Map<String, Set<String>> roles;

    public RbacRolePolicy(GovernanceProperties.Rbac props) {
        Map<String, Set<String>> builtin = new LinkedHashMap<>();
        builtin.put("ADMIN", setOf(
                RbacPermission.CONFIG_WRITE, RbacPermission.SKILL_PUBLISH,
                RbacPermission.EVAL_RUN, RbacPermission.EVAL_READ,
                RbacPermission.RBAC_READ));
        builtin.put("COMPLIANCE", setOf(
                RbacPermission.APPROVAL_DECIDE, RbacPermission.AUDIT_READ,
                RbacPermission.EVAL_READ));
        builtin.put("AUDITOR", setOf(
                RbacPermission.AUDIT_READ, RbacPermission.EVAL_READ));
        builtin.put("QC", Collections.emptySet());

        // 配置覆盖：同名角色用配置值替换，新增角色直接加入；支持自定义业务权限点字符串
        Map<String, Set<String>> merged = new LinkedHashMap<>(builtin);
        props.getRoles().forEach((name, permissions) -> {
            Set<String> set = new LinkedHashSet<>();
            if (permissions != null) {
                for (String p : permissions) {
                    if (p == null || p.isBlank()) {
                        continue;
                    }
                    set.add(normalize(p));
                }
            }
            merged.put(name.trim().toUpperCase(java.util.Locale.ROOT),
                    Collections.unmodifiableSet(set));
        });
        this.roles = Collections.unmodifiableMap(merged);
    }

    private static Set<String> setOf(RbacPermission... permissions) {
        Set<String> out = new LinkedHashSet<>();
        for (RbacPermission p : permissions) {
            out.add(p.name());
        }
        return Collections.unmodifiableSet(out);
    }

    /** 内置权限点统一大写；自定义业务权限点保留原样（区分大小写，建议全小写点分命名）。 */
    private static String normalize(String permission) {
        String t = permission == null ? "" : permission.trim();
        if (t.isEmpty()) {
            return t;
        }
        try {
            return RbacPermission.valueOf(t.toUpperCase(java.util.Locale.ROOT)).name();
        } catch (IllegalArgumentException notBuiltin) {
            return t;
        }
    }

    /** 判断角色集合是否拥有某权限（任一角色拥有即可）。 */
    public boolean allows(List<String> userRoles, RbacPermission permission) {
        return permission != null && allows(userRoles, permission.name());
    }

    /** 判断角色集合是否拥有某权限点（内置名或业务自定义字符串）。 */
    public boolean allows(List<String> userRoles, String permission) {
        if (userRoles == null || permission == null || permission.isBlank()) {
            return false;
        }
        String target = normalize(permission);
        for (String role : userRoles) {
            Set<String> permissions = roles.get(role == null ? ""
                    : role.trim().toUpperCase(java.util.Locale.ROOT));
            if (permissions != null && permissions.contains(target)) {
                return true;
            }
        }
        return false;
    }

    /** 权限矩阵视图，供管理页面展示。 */
    public Map<String, List<String>> matrix() {
        Map<String, List<String>> out = new LinkedHashMap<>();
        roles.forEach((role, permissions) -> {
            List<String> names = new ArrayList<>();
            permissions.forEach(names::add);
            Collections.sort(names);
            out.put(role, names);
        });
        return out;
    }

    public Set<String> roleNames() {
        return roles.keySet();
    }
}
