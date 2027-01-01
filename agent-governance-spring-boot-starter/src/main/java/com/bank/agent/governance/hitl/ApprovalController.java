package com.bank.agent.governance.hitl;

import com.bank.agent.governance.common.AccessDeniedException;
import com.bank.agent.governance.common.ErrorResponse;
import com.bank.agent.governance.context.AgentContext;
import com.bank.agent.governance.context.AgentContextHolder;
import com.bank.agent.governance.rbac.RequirePermission;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 审批回调接口（管理面）：路径位于 {@code /admin/**} 下，仅独立管理端口可达；
 * 查询需 AUDIT_READ，决策需 APPROVAL_DECIDE。
 *
 * <p>审批人身份与角色只从网关校验后的上下文读取，禁止请求体自报审批人或角色。</p>
 */
@RestController
@RequestMapping("/admin/api/governance/approvals")
public class ApprovalController {

    private final ApprovalService approvalService;

    public ApprovalController(ApprovalService approvalService) {
        this.approvalService = approvalService;
    }

    @GetMapping("/{id}")
    @RequirePermission("AUDIT_READ")
    public ResponseEntity<?> get(@PathVariable String id) {
        ApprovalRequest request = approvalService.find(id);
        return request == null
                ? ResponseEntity.status(404).body(ErrorResponse.body(404, "not_found", "审批单不存在: " + id))
                : ResponseEntity.ok(request);
    }

    /**
     * 决策请求体：{"decision":"APPROVED"}；审批人与角色强制取自 AgentContext。
     */
    @PostMapping("/{id}/decide")
    @RequirePermission("APPROVAL_DECIDE")
    public ResponseEntity<?> decide(@PathVariable String id,
                                    @RequestBody DecisionRequest body) {
        ApprovalStatus status;
        try {
            status = ApprovalStatus.valueOf(body.decision().toUpperCase());
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(
                    ErrorResponse.body(400, "bad_request", "illegal decision"));
        }
        if (status != ApprovalStatus.APPROVED && status != ApprovalStatus.REJECTED) {
            return ResponseEntity.badRequest().body(
                    ErrorResponse.body(400, "bad_request", "only APPROVED/REJECTED allowed"));
        }
        AgentContext ctx = AgentContextHolder.get();
        if (ctx == null) {
            return ResponseEntity.status(401).body(
                    ErrorResponse.body(401, "unauthorized", "missing identity"));
        }
        try {
            ApprovalRequest request = approvalService.decide(id, status, ctx.userId(), ctx.roles());
            return ResponseEntity.ok(request);
        } catch (AccessDeniedException e) {
            return ResponseEntity.status(403).body(
                    ErrorResponse.body(403, "access_denied", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(404).body(
                    ErrorResponse.body(404, "not_found", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(409).body(
                    ErrorResponse.body(409, "conflict", e.getMessage()));
        }
    }

    public record DecisionRequest(String decision, String approver, java.util.List<String> roles) {}
}
