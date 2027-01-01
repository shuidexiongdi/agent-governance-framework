package com.bank.agent.app.security;

import com.bank.agent.governance.context.AgentContext;
import com.bank.agent.governance.context.JwtTokenParser;
import jakarta.servlet.http.HttpServletRequest;

import java.util.List;

/**
 * 仅用于本地演示/联调的身份解析器：从 X-Tenant-Id / X-User-Id / X-Roles 等请求头读取身份。
 * 生产环境不得信任客户端自报角色，必须由网关注入 JWT（走治理 Starter 的 DefaultJwtTokenParser）。
 */
public class HeaderTokenParser implements JwtTokenParser {

    private final String defaultScenario;

    public HeaderTokenParser(String defaultScenario) {
        this.defaultScenario = defaultScenario == null || defaultScenario.isBlank()
                ? "default" : defaultScenario;
    }

    @Override
    public AgentContext parse(HttpServletRequest request) {
        String tenant = request.getHeader("X-Tenant-Id");
        if (tenant == null || tenant.isBlank()) {
            return null;
        }
        String user = defaultIfBlank(request.getHeader("X-User-Id"), "demo-user");
        String channel = defaultIfBlank(request.getHeader("X-Channel"), "web");
        String session = defaultIfBlank(request.getHeader("X-Session-Id"), "demo-session");
        String roles = request.getHeader("X-Roles");
        List<String> roleList = roles == null || roles.isBlank()
                ? List.of() : List.of(roles.split(","));
        String scenario = defaultIfBlank(request.getHeader("X-Scenario-Id"), defaultScenario);
        return new AgentContext(tenant, user, channel, session, roleList, scenario, null);
    }

    private static String defaultIfBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
