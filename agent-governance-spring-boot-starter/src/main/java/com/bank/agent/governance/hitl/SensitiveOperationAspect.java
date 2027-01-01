package com.bank.agent.governance.hitl;

import com.bank.agent.governance.audit.AuditEvent;
import com.bank.agent.governance.audit.AuditLogger;
import com.bank.agent.governance.common.AccessDeniedException;
import com.bank.agent.governance.common.RiskLevel;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Arrays;

/**
 * @Sensitive 切面：拦截敏感工具，挂起等待审批；审批通过后放行。
 * 注意：被拦截方法的副作用必须幂等，因为恢复执行时节点会重跑。
 *
 * <p>当 {@code agent.governance.hitl.enabled=false} 时按配置关闭人工审批：
 * 敏感操作直接执行，同时记录告警日志与审计事件（decision=BYPASSED_HITL_DISABLED），
 * 便于事后追溯；生产环境不建议关闭。</p>
 */
@Aspect
public class SensitiveOperationAspect {

    private static final Logger log = LoggerFactory.getLogger(SensitiveOperationAspect.class);

    private final ApprovalService approvalService;
    private final ObjectMapper objectMapper;
    private final boolean hitlEnabled;
    private final AuditLogger auditLogger;

    public SensitiveOperationAspect(ApprovalService approvalService, ObjectMapper objectMapper) {
        this(approvalService, objectMapper, true, null);
    }

    public SensitiveOperationAspect(ApprovalService approvalService, ObjectMapper objectMapper,
                                    boolean hitlEnabled, AuditLogger auditLogger) {
        this.approvalService = approvalService;
        this.objectMapper = objectMapper;
        this.hitlEnabled = hitlEnabled;
        this.auditLogger = auditLogger;
    }

    @Around("@annotation(sensitive)")
    public Object around(ProceedingJoinPoint pjp, Sensitive sensitive) throws Throwable {
        MethodSignature signature = (MethodSignature) pjp.getSignature();
        String tool = sensitive.value().isEmpty()
                ? signature.getMethod().getName() : sensitive.value();
        String argsDigest = AuditLogger.digest(safeArgs(pjp.getArgs()));

        if (!hitlEnabled) {
            log.warn("HITL 已关闭（agent.governance.hitl.enabled=false），敏感操作直接放行 tool={}", tool);
            recordBypass(tool, argsDigest, sensitive.level());
            return pjp.proceed();
        }

        ApprovalRequest request = approvalService.request(tool, argsDigest,
                sensitive.level(), sensitive.approverRole(), sensitive.reason());

        switch (request.getStatus()) {
            case APPROVED -> {
                try {
                    return pjp.proceed();
                } finally {
                    approvalService.consume(request.getId());
                }
            }
            case REJECTED -> throw new AccessDeniedException("敏感操作被拒绝: " + request.getId());
            case EXPIRED -> throw new AccessDeniedException("审批已过期: " + request.getId());
            default -> throw new ApprovalRequiredException(request.getId(), tool);
        }
    }

    private void recordBypass(String tool, String argsDigest, RiskLevel risk) {
        if (auditLogger == null) {
            return;
        }
        try {
            var ctx = com.bank.agent.governance.context.AgentContextHolder.get();
            AuditEvent event = AuditEvent.of("sensitive_bypassed")
                    .toolName(tool)
                    .argsDigest(argsDigest)
                    .risk(risk)
                    .decision("BYPASSED_HITL_DISABLED")
                    .decisionPath("@Sensitive -> hitl.enabled=false");
            if (ctx != null) {
                event.tenantId(ctx.tenantId()).userId(ctx.userId())
                        .sessionId(ctx.sessionId()).scenario(ctx.scenario())
                        .traceId(ctx.traceId());
            }
            auditLogger.record(event);
        } catch (Exception e) {
            log.warn("HITL 关闭放行审计记录失败 tool={} err={}", tool, e.getMessage());
        }
    }

    private String safeArgs(Object[] args) {
        try {
            return objectMapper.writeValueAsString(Arrays.asList(args));
        } catch (Exception e) {
            log.warn("参数序列化失败，使用 toString 摘要", e);
            return Arrays.toString(args);
        }
    }
}
