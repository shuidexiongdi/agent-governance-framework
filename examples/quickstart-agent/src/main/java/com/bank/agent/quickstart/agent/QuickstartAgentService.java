package com.bank.agent.quickstart.agent;

import com.bank.agent.governance.hitl.ApprovalRequiredException;
import com.bank.agent.governance.runtime.AgentInvocationPipeline;
import com.bank.agent.governance.runtime.InvocationRequest;
import com.bank.agent.governance.runtime.InvocationResult;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 业务 Agent 的最小接入方式：构造 InvocationRequest 交给统一执行管线。
 * 意图路由、输入安全、权限、风险、工作区、审计、指标、评测埋点由框架 Hook 自动完成。
 */
@Service
public class QuickstartAgentService {

    private static final String AGENT_ID = "quickstart-agent";

    private final AgentInvocationPipeline pipeline;
    private final QuickstartSensitiveAction sensitiveAction;
    private final String scenario;

    public QuickstartAgentService(AgentInvocationPipeline pipeline,
                                  QuickstartSensitiveAction sensitiveAction,
                                  @Value("${agent.app.scenario:quickstart_demo}") String scenario) {
        this.pipeline = pipeline;
        this.sensitiveAction = sensitiveAction;
        this.scenario = scenario;
    }

    public Map<String, Object> ask(String query, String sessionId) {
        InvocationRequest request = InvocationRequest.builder()
                .agentId(AGENT_ID)
                .scenario(scenario)
                .query(query)
                .sessionId(sessionId == null || sessionId.isBlank()
                        ? "quickstart-" + System.currentTimeMillis() : sessionId)
                .build();
        Map<String, Object> out = new LinkedHashMap<>();
        try {
            InvocationResult result = pipeline.invoke(request, ctx -> {
                if ("quickstart_close_case".equals(ctx.getIntentId())) {
                    sensitiveAction.closeCase(ctx.getTenantId(), ctx.getQuery());
                    return "结案结论已提交";
                }
                return "已收到：" + ctx.getQuery();
            });
            out.put("answer", result.value());
            out.put("blocked", result.blocked());
            out.put("blockReason", result.blockReason());
            out.put("decision", result.decision());
            out.put("traceId", result.traceId());
            out.put("latencyMs", result.latencyMs());
            out.put("stageTimingsMs", result.stageTimingsMs());
        } catch (ApprovalRequiredException e) {
            out.put("answer", null);
            out.put("decision", "PENDING_APPROVAL");
            out.put("approvalId", e.getApprovalId());
            out.put("message", e.getMessage());
            out.put("hint", "高风险动作已挂起，请由 COMPLIANCE 角色审批后恢复执行");
        }
        return out;
    }
}
