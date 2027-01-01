package com.bank.agent.app.config;

import com.bank.agent.app.audit.JsonlFileAuditArchiveSink;
import com.bank.agent.app.web.AdminPageController;
import com.bank.agent.app.web.AgentExceptionHandler;
import com.bank.agent.app.web.RequestSizeLimitFilter;
import com.bank.agent.governance.config.GovernanceAutoConfiguration;
import com.bank.agent.governance.audit.AuditArchiveSink;
import com.bank.agent.governance.config.GovernanceProperties;
import org.apache.catalina.connector.Connector;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;

import java.nio.file.Path;

/**
 * 应用基础层通用装配：独立管理端口、管理页入口、请求体上限过滤器。
 * 业务应用无需重复实现，只需配置 agent.app.* 与 agent.governance.*。
 */
@AutoConfiguration(after = GovernanceAutoConfiguration.class)
@EnableConfigurationProperties(AgentAppProperties.class)
public class AppBaseAutoConfiguration {

    /** 阶段四-4：在同一个 ServletContext 上挂第二个 Tomcat Connector（管理端口）。 */
    @Bean
    @ConditionalOnMissingBean(name = "managementConnector")
    public WebServerFactoryCustomizer<TomcatServletWebServerFactory> managementConnector(
            GovernanceProperties props) {
        return factory -> {
            int adminPort = props.getRbac().getAdminPort();
            // 管理端口连接器与管理面隔离独立于 rbac.enabled：admin-port<=0 时不开放管理端口
            if (adminPort <= 0 || adminPort == factory.getPort()) {
                return;
            }
            Connector connector = new Connector(TomcatServletWebServerFactory.DEFAULT_PROTOCOL);
            connector.setPort(adminPort);
            connector.setScheme("http");
            // 管理口来源限制由运维安全组控制；应用层用 AdminPortIsolationFilter 二次管控
            factory.addAdditionalTomcatConnectors(connector);
        };
    }

    @Bean
    @ConditionalOnMissingBean
    public AdminPageController adminPageController() {
        return new AdminPageController();
    }

    @Bean
    @ConditionalOnMissingBean
    public AgentExceptionHandler agentExceptionHandler() {
        return new AgentExceptionHandler();
    }

    /** 配置 agent.app.audit.archive-root 后启用默认文件冷归档（按 tenant/日期 JSONL 分片）。 */
    @Bean
    @ConditionalOnMissingBean(AuditArchiveSink.class)
    @ConditionalOnExpression("'${agent.app.audit.archive-root:}'.trim().length() > 0")
    public AuditArchiveSink jsonlFileAuditArchiveSink(AgentAppProperties props, ObjectMapper objectMapper) {
        return new JsonlFileAuditArchiveSink(Path.of(props.getAudit().getArchiveRoot()), objectMapper);
    }

    @Bean
    @ConditionalOnMissingBean
    public RequestSizeLimitFilter requestSizeLimitFilter(AgentAppProperties props) {
        AgentAppProperties.RequestLimit limit = props.getRequestLimit();
        return new RequestSizeLimitFilter(limit.getMaxBodyBytes(), limit.getPaths());
    }
}
