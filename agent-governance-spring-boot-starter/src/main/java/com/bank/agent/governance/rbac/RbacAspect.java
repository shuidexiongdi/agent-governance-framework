package com.bank.agent.governance.rbac;

import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.core.annotation.AnnotatedElementUtils;

import java.lang.reflect.Method;

/**
 * 拦截 @RequirePermission 注解（方法级优先、类级兜底），调用 RbacGuard 统一鉴权。
 * 支持内置管理权限与业务自定义权限点字符串。
 */
@Aspect
public class RbacAspect {

    private final RbacGuard guard;

    public RbacAspect(RbacGuard guard) {
        this.guard = guard;
    }

    @Before("@annotation(com.bank.agent.governance.rbac.RequirePermission) "
            + "|| @within(com.bank.agent.governance.rbac.RequirePermission)")
    public void check(JoinPoint jp) {
        RequirePermission required = resolve(jp);
        if (required == null || required.value() == null || required.value().isBlank()) {
            return;
        }
        guard.require(required.value());
    }

    private static RequirePermission resolve(JoinPoint jp) {
        if (jp.getSignature() instanceof MethodSignature signature) {
            Method method = signature.getMethod();
            RequirePermission methodLevel =
                    AnnotatedElementUtils.findMergedAnnotation(method, RequirePermission.class);
            if (methodLevel != null) {
                return methodLevel;
            }
        }
        Class<?> targetClass = jp.getTarget() != null
                ? jp.getTarget().getClass() : jp.getSignature().getDeclaringType();
        return AnnotatedElementUtils.findMergedAnnotation(targetClass, RequirePermission.class);
    }
}
