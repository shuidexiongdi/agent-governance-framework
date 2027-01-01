package com.bank.agent.quickstart.web;

import com.bank.agent.governance.rbac.RequirePermission;
import com.bank.agent.quickstart.agent.QuickstartAgentService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 新场景 Agent 接口示例：业务代码只关心 query，治理能力由框架自动生效。 */
@RestController
@RequestMapping("/api/quickstart")
public class QuickstartController {

    private final QuickstartAgentService agentService;

    public QuickstartController(QuickstartAgentService agentService) {
        this.agentService = agentService;
    }

    public record AskRequest(String query, String sessionId) {}

    @PostMapping("/ask")
    @RequirePermission("biz.demo.run")
    public ResponseEntity<Map<String, Object>> ask(@RequestBody AskRequest request) {
        if (request == null || request.query() == null || request.query().isBlank()) {
            // 由 GovernanceExceptionHandler 统一映射为 {code,error,message,traceId,timestamp}
            throw new IllegalArgumentException("query 不能为空");
        }
        return ResponseEntity.ok(agentService.ask(request.query(), request.sessionId()));
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of("status", "UP");
    }
}
