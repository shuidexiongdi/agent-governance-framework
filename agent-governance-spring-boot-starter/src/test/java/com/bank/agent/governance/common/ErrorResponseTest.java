package com.bank.agent.governance.common;

import com.bank.agent.governance.context.AgentContext;
import com.bank.agent.governance.context.AgentContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ErrorResponseTest {

    @AfterEach
    void clear() {
        AgentContextHolder.clear();
    }

    @Test
    void bodyContainsUnifiedFieldsAndContextTraceId() {
        AgentContextHolder.set(new AgentContext("tenant-a", "u1", "web", "s1",
                List.of(), "demo", "trace-123"));
        Map<String, Object> body = ErrorResponse.body(403, "access_denied", "无权限");
        assertEquals(403, body.get("code"));
        assertEquals("access_denied", body.get("error"));
        assertEquals("无权限", body.get("message"));
        assertEquals("trace-123", body.get("traceId"));
        assertNotNull(body.get("timestamp"));
        assertTrue(String.valueOf(body.get("timestamp")).length() > 10);
    }

    @Test
    void defaultMessageUsedWhenMessageBlank() {
        Map<String, Object> body = ErrorResponse.body(404, "not_found", " ");
        assertEquals("资源不存在", body.get("message"));
        assertNotNull(body.get("traceId"));
    }
}
