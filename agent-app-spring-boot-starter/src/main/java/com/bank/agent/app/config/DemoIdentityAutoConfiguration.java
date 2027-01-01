package com.bank.agent.app.config;

import com.bank.agent.app.security.DemoTenantContextFilter;
import com.bank.agent.app.security.HeaderTokenParser;
import com.bank.agent.governance.config.GovernanceAutoConfiguration;
import com.bank.agent.governance.config.GovernanceProperties;
import com.bank.agent.governance.context.JwtTokenParser;
import com.bank.agent.governance.context.TenantContextFilter;
import com.bank.agent.governance.observability.MetricsRegistry;
import io.micrometer.tracing.Tracer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;

/**
 * demo profile 身份接入：从 X-* 请求头读取身份（X-Tenant-Id 必填），放行演示静态资源。
 * 必须在 GovernanceAutoConfiguration 之前注册，才能通过 @ConditionalOnMissingBean 覆盖默认 JWT 解析器。
 * 本地演示用，生产禁止启用。
 */
@AutoConfiguration(before = GovernanceAutoConfiguration.class)
@Profile("demo")
@ConditionalOnProperty(prefix = "agent.app.auth", name = "header-identity-enabled",
        havingValue = "true", matchIfMissing = true)
public class DemoIdentityAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public JwtTokenParser jwtTokenParser(AgentAppProperties props) {
        return new HeaderTokenParser(props.getScenario());
    }

    @Bean
    @ConditionalOnMissingBean
    public TenantContextFilter tenantContextFilter(GovernanceProperties props,
                                                   JwtTokenParser parser,
                                                   ObjectProvider<Tracer> tracerProvider,
                                                   MetricsRegistry metricsRegistry,
                                                   AgentAppProperties appProps) {
        return new DemoTenantContextFilter(props.getAuth(), parser, tracerProvider, metricsRegistry,
                appProps.getDemo().getPublicPaths());
    }
}
