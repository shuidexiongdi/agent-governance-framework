package com.bank.agent.governance.rbac;

import com.bank.agent.governance.config.GovernanceProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 阶段四-4：管理端口隔离。
 *
 * <p>管理面接口（默认 {@code /admin/**}）只能从管理端口访问；从业务端口访问一律 403。
 * 业务接口保持双端口可访问（管理页面在同一应用内聚合业务数据，避免跨域）。</p>
 *
 * <p>这是网络层之外的应用层二次管控：生产环境应同时用安全组/iptables 限制管理端口来源 IP。</p>
 *
 * <p>端口隔离只由 {@code agent.governance.rbac.isolate-ports} 控制，与 {@code rbac.enabled} 解耦：
 * 即使关闭接口级 RBAC 授权，管理路径也不会暴露在业务端口上；{@code admin-port<=0} 视为不开放管理面，
 * 管理路径一律 403。</p>
 */
@Order(Ordered.HIGHEST_PRECEDENCE + 5)
public class AdminPortIsolationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(AdminPortIsolationFilter.class);

    private final GovernanceProperties.Rbac props;

    public AdminPortIsolationFilter(GovernanceProperties.Rbac props) {
        this.props = props;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        if (!props.isIsolatePorts()) {
            chain.doFilter(request, response);
            return;
        }
        String path = request.getRequestURI();
        boolean adminPath = path.equals("/admin") || path.equals("/admin.html")
                || path.startsWith(props.getAdminPathPrefix());
        if (adminPath) {
            if (props.getAdminPort() <= 0) {
                log.warn("管理面未开放（admin-port<=0） path={} port={}", path, request.getLocalPort());
                com.bank.agent.governance.common.ErrorResponse.write(response,
                        HttpServletResponse.SC_FORBIDDEN, "forbidden",
                        "management API disabled (admin-port<=0)");
                return;
            }
            if (request.getLocalPort() != props.getAdminPort()) {
                log.warn("管理路径跨端口访问被拒绝 path={} port={} expectedAdminPort={}",
                        path, request.getLocalPort(), props.getAdminPort());
                com.bank.agent.governance.common.ErrorResponse.write(response,
                        HttpServletResponse.SC_FORBIDDEN, "forbidden",
                        "management API only on admin port " + props.getAdminPort());
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
