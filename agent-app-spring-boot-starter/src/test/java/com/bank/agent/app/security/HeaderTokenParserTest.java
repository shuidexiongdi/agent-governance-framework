package com.bank.agent.app.security;

import com.bank.agent.governance.context.AgentContext;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class HeaderTokenParserTest {

    @Test
    void parsesDemoHeadersAndFallsBackToConfiguredScenario() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Tenant-Id", "tenant-a");
        request.addHeader("X-User-Id", "u1");
        request.addHeader("X-Roles", "QC,COMPLIANCE");
        AgentContext ctx = new HeaderTokenParser("demo_scenario").parse(request);
        assertEquals("tenant-a", ctx.tenantId());
        assertEquals("u1", ctx.userId());
        assertEquals(List.of("QC", "COMPLIANCE"), ctx.roles());
        assertEquals("demo_scenario", ctx.scenario());
    }

    @Test
    void missingTenantIsRejected() {
        assertNull(new HeaderTokenParser("demo").parse(new MockHttpServletRequest()));
    }
}
