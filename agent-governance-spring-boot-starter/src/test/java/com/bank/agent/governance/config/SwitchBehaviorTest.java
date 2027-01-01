package com.bank.agent.governance.config;

import com.bank.agent.governance.eval.EvalHook;
import com.bank.agent.governance.eval.EvalSample;
import com.bank.agent.governance.hitl.Sensitive;
import com.bank.agent.governance.hitl.SensitiveOperationAspect;
import com.bank.agent.governance.rbac.GovernanceExceptionHandler;
import com.bank.agent.governance.runtime.InvocationContext;
import com.bank.agent.governance.runtime.InvocationRequest;
import com.bank.agent.governance.runtime.hook.EvalCaptureHook;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** P1：hitl.enabled / eval.enabled 开关真实生效；ResponseStatusException 映射统一错误体。 */
class SwitchBehaviorTest {

    static class Demo {
        @Sensitive
        public String sensitiveAction() {
            return "done";
        }
    }

    @Test
    void hitlDisabledBypassesApprovalAndProceeds() {
        // ApprovalService 传 null 仍可执行，证明走的是 hitl.enabled=false 放行分支
        SensitiveOperationAspect aspect = new SensitiveOperationAspect(
                null, new ObjectMapper(), false, null);
        AspectJProxyFactory factory = new AspectJProxyFactory(new Demo());
        factory.addAspect(aspect);
        Demo proxy = factory.getProxy();
        assertEquals("done", proxy.sensitiveAction());
    }

    @Test
    void evalDisabledSkipsCapture() {
        AtomicBoolean called = new AtomicBoolean(false);
        EvalHook hook = sample -> called.set(true);
        InvocationContext ctx = new InvocationContext(InvocationRequest.builder().build());
        ctx.setAttribute("evalSample", EvalSample.of("demo", "hi", "skill", true, 10));

        new EvalCaptureHook(hook, false).after(ctx);
        assertFalse(called.get(), "eval.enabled=false 时不得落评测样本");

        new EvalCaptureHook(hook, true).after(ctx);
        assertTrue(called.get(), "eval.enabled=true 时应正常采集");
    }

    @Test
    void responseStatusExceptionMapsToUnifiedErrorBody() {
        GovernanceExceptionHandler handler = new GovernanceExceptionHandler();
        ResponseEntity<Map<String, Object>> resp = handler.status(
                new ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "评测集不存在"));
        assertEquals(404, resp.getStatusCode().value());
        Map<String, Object> body = resp.getBody();
        assertNotNull(body);
        assertEquals(404, body.get("code"));
        assertEquals("not_found", body.get("error"));
        assertEquals("评测集不存在", body.get("message"));
        assertNotNull(body.get("traceId"));
        assertNotNull(body.get("timestamp"));
    }
}
