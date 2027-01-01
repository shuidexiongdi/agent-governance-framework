package com.bank.agent.app.config;

import com.bank.agent.app.security.PublicPathTenantContextFilter;
import com.bank.agent.governance.config.GovernanceProperties;
import com.bank.agent.governance.context.AgentContext;
import com.bank.agent.governance.context.JwtTokenParser;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProdComplianceAndIdentityTest {

    private static GovernanceProperties validProps() {
        GovernanceProperties props = new GovernanceProperties();
        props.getTenant().setEnabled(true);
        props.getTenant().setTenants(List.of("tenant-a", "tenant-b"));
        props.getAuth().setAllowAnonymous(false);
        props.getAuth().setIssuer("bank-gateway");
        return props;
    }

    @Test
    void prodGuardRejectsTenantIsolationDisabled() {
        GovernanceProperties props = validProps();
        props.getTenant().setEnabled(false);
        assertThrows(IllegalStateException.class, () -> ProdComplianceGuard.validate(props));
    }

    @Test
    void prodGuardRejectsEmptyTenantWhitelist() {
        GovernanceProperties props = validProps();
        props.getTenant().setTenants(List.of());
        assertThrows(IllegalStateException.class, () -> ProdComplianceGuard.validate(props));
    }

    @Test
    void prodGuardRejectsAnonymousAuth() {
        GovernanceProperties props = validProps();
        props.getAuth().setAllowAnonymous(true);
        assertThrows(IllegalStateException.class, () -> ProdComplianceGuard.validate(props));
    }

    @Test
    void prodGuardRejectsBlankIssuer() {
        GovernanceProperties props = validProps();
        props.getAuth().setIssuer(" ");
        assertThrows(IllegalStateException.class, () -> ProdComplianceGuard.validate(props));
    }

    @Test
    void prodGuardRejectsAuthDisabled() {
        GovernanceProperties props = validProps();
        props.getAuth().setEnabled(false);
        assertThrows(IllegalStateException.class, () -> ProdComplianceGuard.validate(props));
    }

    @Test
    void prodGuardRejectsRbacDisabled() {
        GovernanceProperties props = validProps();
        props.getRbac().setEnabled(false);
        assertThrows(IllegalStateException.class, () -> ProdComplianceGuard.validate(props));
    }

    @Test
    void prodGuardRejectsDemoRoleSwitch() {
        GovernanceProperties props = validProps();
        props.getRbac().setAllowRoleSwitchForDemo(true);
        assertThrows(IllegalStateException.class, () -> ProdComplianceGuard.validate(props));
    }

    @Test
    void prodGuardRejectsPortIsolationDisabled() {
        GovernanceProperties props = validProps();
        props.getRbac().setIsolatePorts(false);
        assertThrows(IllegalStateException.class, () -> ProdComplianceGuard.validate(props));
    }

    @Test
    void prodGuardAcceptsCompliantConfig() {
        ProdComplianceGuard.validate(validProps());
    }

    @Test
    void prodSecurityDefaultsToFailCloseWhenNotConfigured() {
        GovernanceProperties props = new GovernanceProperties();
        ProdSecurityDefaults.apply(props);
        assertFalse(props.getSecurity().isFailOpen());
    }

    @Test
    void prodSecurityRespectsExplicitFailOpen() {
        GovernanceProperties props = new GovernanceProperties();
        props.getSecurity().setFailOpen(true);
        ProdSecurityDefaults.apply(props);
        assertTrue(props.getSecurity().isFailOpen());
    }

    @Test
    void prodSecurityRespectsExplicitFailClose() {
        GovernanceProperties props = new GovernanceProperties();
        props.getSecurity().setFailOpen(false);
        ProdSecurityDefaults.apply(props);
        assertFalse(props.getSecurity().isFailOpen());
    }

    @Test
    void jwtParserWithoutScenarioGetsConfiguredScenarioFallback() {
        JwtTokenParser delegate = request -> new AgentContext(
                "tenant-a", "u1", "web", "s1", List.of("QC"), null, null);
        JwtTokenParser wrapped = ProdIdentityAutoConfiguration.withScenarioFallback(delegate, "prod_scenario");
        AgentContext ctx = wrapped.parse(new MockHttpServletRequest());
        assertEquals("prod_scenario", ctx.scenario());
        assertEquals("tenant-a", ctx.tenantId());
        assertEquals(List.of("QC"), ctx.roles());
    }

    @Test
    void existingScenarioFromParserIsPreserved() {
        JwtTokenParser delegate = request -> new AgentContext(
                "tenant-a", "u1", "web", "s1", List.of("QC"), "custom_scenario", null);
        AgentContext ctx = ProdIdentityAutoConfiguration
                .withScenarioFallback(delegate, "fallback_scenario")
                .parse(new MockHttpServletRequest());
        assertEquals("custom_scenario", ctx.scenario());
    }

    @Test
    void parserNullOrIdentityNullStaysNull() {
        JwtTokenParser wrapped = ProdIdentityAutoConfiguration
                .withScenarioFallback(request -> null, "fallback");
        assertNull(wrapped.parse(new MockHttpServletRequest()));
    }

    @Test
    void publicPathFilterOnlyBypassesConfiguredHealthPaths() {
        GovernanceProperties props = new GovernanceProperties();
        PublicPathTenantContextFilter filter = new PublicPathTenantContextFilter(
                props.getAuth(), request -> null, null, null,
                List.of("/actuator/health", "/actuator/health/**"));
        assertTrue(invokeShouldNotFilter(filter, "/actuator/health"));
        assertTrue(invokeShouldNotFilter(filter, "/actuator/health/liveness"));
        assertFalse(invokeShouldNotFilter(filter, "/api/quickstart/ask"));
        assertFalse(invokeShouldNotFilter(filter, "/admin/api/overview"));
    }

    private static boolean invokeShouldNotFilter(PublicPathTenantContextFilter filter, String path) {
        try {
            java.lang.reflect.Method m = PublicPathTenantContextFilter.class
                    .getDeclaredMethod("shouldNotFilter", jakarta.servlet.http.HttpServletRequest.class);
            m.setAccessible(true);
            MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
            return (boolean) m.invoke(filter, request);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
