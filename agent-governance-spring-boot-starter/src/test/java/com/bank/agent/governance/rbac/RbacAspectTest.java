package com.bank.agent.governance.rbac;

import com.bank.agent.governance.common.AccessDeniedException;
import com.bank.agent.governance.config.GovernanceProperties;
import com.bank.agent.governance.context.AgentContext;
import com.bank.agent.governance.context.AgentContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RbacAspectTest {

    static class DemoController {
        @RequirePermission("biz.demo.run")
        public String run() {
            return "ok";
        }

        public String health() {
            return "up";
        }
    }

    @RequirePermission("biz.demo.read")
    static class ClassLevelController {
        public String read() {
            return "read";
        }
    }

    private RbacAspect aspect() {
        GovernanceProperties.Rbac props = new GovernanceProperties.Rbac();
        props.getRoles().put("QC", List.of("biz.demo.run"));
        RbacGuard guard = new RbacGuard(new RbacRolePolicy(props), null);
        return new RbacAspect(guard);
    }

    @AfterEach
    void clear() {
        AgentContextHolder.clear();
    }

    @Test
    void methodLevelPermissionIsEnforced() {
        AspectJProxyFactory factory = new AspectJProxyFactory(new DemoController());
        factory.addAspect(aspect());
        DemoController proxy = factory.getProxy();
        AgentContextHolder.set(new AgentContext("tenant-a", "u1", "web", "s1",
                List.of("QC"), "demo", "t1"));
        assertEquals("ok", proxy.run());
        assertEquals("up", proxy.health(), "未标注权限的接口不应被拦截");

        AgentContextHolder.set(new AgentContext("tenant-a", "u1", "web", "s1",
                List.of("AUDITOR"), "demo", "t2"));
        assertThrows(AccessDeniedException.class, proxy::run);
    }

    @Test
    void classLevelPermissionIsEnforced() {
        AspectJProxyFactory factory = new AspectJProxyFactory(new ClassLevelController());
        factory.addAspect(aspect());
        ClassLevelController proxy = factory.getProxy();
        AgentContextHolder.set(new AgentContext("tenant-a", "u1", "web", "s1",
                List.of("QC"), "demo", "t1"));
        assertThrows(AccessDeniedException.class, proxy::read);
    }
}
