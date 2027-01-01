package com.bank.agent.app.security;

import com.bank.agent.governance.config.GovernanceProperties;
import com.bank.agent.governance.context.JwtTokenParser;
import com.bank.agent.governance.context.TenantContextFilter;
import com.bank.agent.governance.observability.MetricsRegistry;
import io.micrometer.tracing.Tracer;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.util.AntPathMatcher;

import java.util.List;

/**
 * 支持公开路径白名单的身份过滤器：命中白名单的请求不解析身份（如健康检查/演示静态页），
 * 其余请求保持治理层强制身份校验。生产默认只放健康检查；demo 放行演示页面与静态资源。
 */
public class PublicPathTenantContextFilter extends TenantContextFilter {

    private final List<String> publicPaths;
    private final AntPathMatcher matcher = new AntPathMatcher();

    public PublicPathTenantContextFilter(GovernanceProperties.Auth props,
                                         JwtTokenParser parser,
                                         ObjectProvider<Tracer> tracerProvider,
                                         MetricsRegistry metrics,
                                         List<String> publicPaths) {
        super(props, parser, tracerProvider, metrics);
        this.publicPaths = publicPaths == null ? List.of() : List.copyOf(publicPaths);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        for (String pattern : publicPaths) {
            if (pattern.equals(path) || matcher.match(pattern, path)) {
                return true;
            }
        }
        return false;
    }
}
