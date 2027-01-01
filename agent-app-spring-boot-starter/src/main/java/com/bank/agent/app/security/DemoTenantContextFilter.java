package com.bank.agent.app.security;

import com.bank.agent.governance.config.GovernanceProperties;
import com.bank.agent.governance.context.JwtTokenParser;
import com.bank.agent.governance.observability.MetricsRegistry;
import io.micrometer.tracing.Tracer;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;

/**
 * demo 模式专用 Filter：放行静态页面资源（默认 /、/index.html、/admin、/admin.html、/static/**、/actuator/**），
 * 其余请求保持治理层身份校验。生产环境使用 {@link PublicPathTenantContextFilter} 仅放行健康检查。
 */
public class DemoTenantContextFilter extends PublicPathTenantContextFilter {

    public DemoTenantContextFilter(GovernanceProperties.Auth props,
                                   JwtTokenParser parser,
                                   ObjectProvider<Tracer> tracerProvider,
                                   MetricsRegistry metrics,
                                   List<String> publicPaths) {
        super(props, parser, tracerProvider, metrics, publicPaths);
    }
}
