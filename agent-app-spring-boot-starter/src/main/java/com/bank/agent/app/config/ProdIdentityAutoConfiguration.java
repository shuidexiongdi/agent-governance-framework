package com.bank.agent.app.config;

import com.bank.agent.app.security.HeaderTokenParser;
import com.bank.agent.app.security.PublicPathTenantContextFilter;
import com.bank.agent.governance.config.GovernanceAutoConfiguration;
import com.bank.agent.governance.config.GovernanceProperties;
import com.bank.agent.governance.context.AgentContext;
import com.bank.agent.governance.context.DefaultJwtTokenParser;
import com.bank.agent.governance.context.JwtTokenParser;
import com.bank.agent.governance.context.TenantContextFilter;
import com.bank.agent.governance.observability.MetricsRegistry;
import io.micrometer.tracing.Tracer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;

/**
 * prod profile 身份接入：
 * - 默认走治理 Starter 的网关 JWT 解析（DefaultJwtTokenParser，需配置 JWT_SECRET）；
 * - 仅当显式设置 agent.app.auth.header-identity-enabled=true 时才使用 Header 身份（仅限双租户联调，禁止上线）；
 * - 统一为 AgentContext 补齐 agent.app.scenario（JWT claim 通常不带场景），避免指标/HITL/审计丢失场景维度；
 * - 公开路径仅放行 agent.app.auth.public-paths（默认健康检查），其余请求必须认证。
 */
@AutoConfiguration(before = GovernanceAutoConfiguration.class)
@Profile("prod")
public class ProdIdentityAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(ProdIdentityAutoConfiguration.class);

    @Bean
    @ConditionalOnMissingBean
    public JwtTokenParser jwtTokenParser(GovernanceProperties govProps, AgentAppProperties appProps) {
        if (!govProps.getAuth().isEnabled()) {
            return request -> null;
        }
        JwtTokenParser delegate;
        if (appProps.getAuth().isHeaderIdentityEnabled()) {
            delegate = new HeaderTokenParser(appProps.getScenario());
        } else {
            delegate = new DefaultJwtTokenParser(govProps.getAuth());
        }
        return withScenarioFallback(delegate, appProps.getScenario());
    }

    @Bean
    @ConditionalOnMissingBean
    public TenantContextFilter tenantContextFilter(GovernanceProperties props,
                                                   JwtTokenParser parser,
                                                   ObjectProvider<Tracer> tracerProvider,
                                                   MetricsRegistry metricsRegistry,
                                                   AgentAppProperties appProps) {
        return new PublicPathTenantContextFilter(props.getAuth(), parser, tracerProvider,
                metricsRegistry, appProps.getAuth().getPublicPaths());
    }

    /** prod 启动前置校验：租户隔离必须开启、禁止匿名访问、JWT issuer 必填；Header 联调开关给出显著告警。 */
    @Bean
    public ApplicationRunner prodComplianceRunner(GovernanceProperties props, AgentAppProperties appProps) {
        return args -> {
            ProdComplianceGuard.validate(props);
            if (appProps.getAuth().isHeaderIdentityEnabled()) {
                log.warn("prod profile 显式启用了 X-* Header 身份解析（agent.app.auth.header-identity-enabled=true），"
                        + "仅限本地/双租户联调，上线前必须关闭并改用网关 JWT");
            }
        };
    }

    /** prod 输入安全默认 fail-close：未显式配置 fail-open 时切为 false；显式 true 时告警但尊重配置。 */
    @Bean
    public static BeanPostProcessor prodSecurityDefaultsPostProcessor() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (bean instanceof GovernanceProperties props) {
                    ProdSecurityDefaults.apply(props);
                }
                return bean;
            }
        };
    }

    /**
     * 解析器装饰器：JWT claim 通常不携带 scenario，此处用 agent.app.scenario 兜底，
     * 保证 access 指标、HITL 审批单、RBAC 拒绝审计、意图路由都能拿到场景维度。
     */
    static JwtTokenParser withScenarioFallback(JwtTokenParser delegate, String defaultScenario) {
        String fallback = defaultScenario == null || defaultScenario.isBlank()
                ? "default" : defaultScenario;
        return request -> {
            AgentContext ctx = delegate.parse(request);
            if (ctx == null) {
                return null;
            }
            String scenario = ctx.scenario() == null || ctx.scenario().isBlank()
                    ? fallback : ctx.scenario();
            return new AgentContext(ctx.tenantId(), ctx.userId(), ctx.channel(),
                    ctx.sessionId(), ctx.roles(), scenario, ctx.traceId());
        };
    }
}
