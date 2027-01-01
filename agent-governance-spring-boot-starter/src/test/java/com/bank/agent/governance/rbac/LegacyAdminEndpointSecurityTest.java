package com.bank.agent.governance.rbac;

import com.bank.agent.governance.config.ConfigAdminController;
import com.bank.agent.governance.config.GovernanceProperties;
import com.bank.agent.governance.eval.EvalAdminController;
import com.bank.agent.governance.hitl.ApprovalController;
import com.bank.agent.governance.skill.SkillAdminController;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** P0：遗留管理端接口必须收归 /admin/**（管理端口隔离）并逐方法声明权限点。 */
class LegacyAdminEndpointSecurityTest {

    private static final List<Class<?>> LEGACY = List.of(
            SkillAdminController.class, ConfigAdminController.class,
            EvalAdminController.class, ApprovalController.class);

    @Test
    void legacyControllersAreUnderAdminPrefixWithMethodPermissions() {
        for (Class<?> type : LEGACY) {
            RequestMapping mapping = type.getAnnotation(RequestMapping.class);
            assertNotNull(mapping, type.getSimpleName() + " 缺少 @RequestMapping");
            String prefix = mapping.value().length > 0 ? mapping.value()[0] : mapping.path()[0];
            assertTrue(prefix.startsWith("/admin/"),
                    type.getSimpleName() + " 必须挂在 /admin/ 下（实际 " + prefix + "）");
            int handlers = 0;
            for (Method m : type.getDeclaredMethods()) {
                boolean isHandler = m.isAnnotationPresent(GetMapping.class)
                        || m.isAnnotationPresent(PostMapping.class);
                if (!isHandler) continue;
                handlers++;
                assertNotNull(m.getAnnotation(RequirePermission.class),
                        type.getSimpleName() + "#" + m.getName() + " 缺少 @RequirePermission");
            }
            assertTrue(handlers > 0, type.getSimpleName() + " 未发现接口方法");
        }
    }

    @Test
    void adminPortalToleratesDisabledSkillAndEvalPlatforms() {
        AdminPortalController portal = new AdminPortalController(
                new GovernanceProperties(), null, null, null, null, null, null, null, null, null);
        ResponseStatusException skill = assertThrows(ResponseStatusException.class, portal::skills);
        assertEquals(404, skill.getStatusCode().value());
        ResponseStatusException eval = assertThrows(ResponseStatusException.class, portal::evalReports);
        assertEquals(404, eval.getStatusCode().value());
    }

    @Test
    void adminPortalDecideReturnsUnifiedErrorBody() {
        AdminPortalController portal = new AdminPortalController(
                new GovernanceProperties(), null, null, null, null, null, null, null, null, null);
        var resp = portal.decide("any", Map.of("decision", "BOGUS"));
        assertEquals(400, resp.getStatusCode().value());
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) resp.getBody();
        assertNotNull(body);
        assertEquals(400, body.get("code"));
        assertEquals("bad_request", body.get("error"));
        assertNotNull(body.get("message"));
        assertNotNull(body.get("traceId"));
        assertNotNull(body.get("timestamp"));
    }

    @Test
    void switchRoleIsDeniedWhenDemoSwitchDisabled() {
        AdminPortalController portal = new AdminPortalController(
                new GovernanceProperties(), null, null, null, null, null, null, null, null, null);
        var resp = portal.switchRole(Map.of("roles", List.of("ADMIN")));
        assertEquals(403, resp.getStatusCode().value());
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) resp.getBody();
        assertNotNull(body);
        assertEquals("access_denied", body.get("error"));
        assertNotNull(body.get("traceId"));
    }
}
