package com.bank.agent.governance.config;

import com.bank.agent.governance.common.ErrorResponse;
import com.bank.agent.governance.rbac.RequirePermission;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 配置治理管理端：路径位于 {@code /admin/**} 下，仅独立管理端口可达，
 * 读取需 EVAL_READ，发布/回滚需 CONFIG_WRITE。
 * 每次发布/回滚都会产生新版本号，可直接作为变更审计凭据。
 */
@RestController
@RequestMapping("/admin/api/governance/config")
public class ConfigAdminController {

    private final ConfigVersionRegistry registry;

    public ConfigAdminController(ConfigVersionRegistry registry) {
        this.registry = registry;
    }

    @GetMapping("/current")
    @RequirePermission("EVAL_READ")
    public Map<String, Object> current() {
        ConfigVersionRegistry.ConfigSnapshot snapshot = registry.current();
        return Map.of(
                "version", snapshot.version(),
                "keys", snapshot.entries().keySet(),
                "grayTenants", snapshot.grayTenants(),
                "updatedAt", snapshot.updatedAt().toString());
    }

    @PostMapping("/publish")
    @RequirePermission("CONFIG_WRITE")
    public ResponseEntity<?> publish(@RequestBody PublishRequest request) {
        if (request.entries() == null || request.entries().isEmpty()) {
            return ResponseEntity.badRequest().body(
                    ErrorResponse.body(400, "bad_request", "entries is empty"));
        }
        ConfigVersionRegistry.ConfigSnapshot snapshot =
                registry.publish(request.entries(), request.grayTenants());
        return ResponseEntity.ok(Map.of("version", snapshot.version()));
    }

    @PostMapping("/rollback")
    @RequirePermission("CONFIG_WRITE")
    public ResponseEntity<?> rollback() {
        try {
            ConfigVersionRegistry.ConfigSnapshot snapshot = registry.rollback();
            return ResponseEntity.ok(Map.of("version", snapshot.version()));
        } catch (IllegalStateException | IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(
                    ErrorResponse.body(400, "bad_request", e.getMessage()));
        }
    }

    public record PublishRequest(Map<String, String> entries, List<String> grayTenants) {}
}
