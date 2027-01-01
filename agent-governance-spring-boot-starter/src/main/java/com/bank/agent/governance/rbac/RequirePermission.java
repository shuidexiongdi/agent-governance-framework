package com.bank.agent.governance.rbac;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 声明接口/控制器所需的 RBAC 权限点，由 RbacAspect 在调用前统一校验。
 * 管理面使用内置权限点（如 "EVAL_READ"、"CONFIG_WRITE"），业务接口可使用自定义业务权限点
 * （如 "biz.qc.run"），并通过 agent.governance.rbac.roles.* 配置授权。
 * 可标注在方法上（优先）或控制器类上（类级默认授权）。
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequirePermission {
    String value();
}
