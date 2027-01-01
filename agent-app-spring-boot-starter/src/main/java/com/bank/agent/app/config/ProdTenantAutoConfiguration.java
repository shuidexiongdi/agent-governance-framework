package com.bank.agent.app.config;

import com.bank.agent.governance.config.GovernanceAutoConfiguration;
import com.bank.agent.governance.config.GovernanceProperties;
import com.bank.agent.governance.tenant.TenantSchemaResolver;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

import javax.sql.DataSource;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * prod profile 多租户基础设施：每租户独立 PostgreSQL 连接池（schema-per-tenant + RLS 会话变量）
 * 与真实 Redis Pub/Sub 监听容器。唯一租户隔离规则由治理 Starter 的 TenantRoutingDataSource 消费。
 */
@AutoConfiguration(before = GovernanceAutoConfiguration.class)
@Profile("prod")
public class ProdTenantAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(ProdTenantAutoConfiguration.class);

    @Bean
    @ConditionalOnMissingBean
    public RedisMessageListenerContainer redisMessageListenerContainer(RedisConnectionFactory factory) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(factory);
        return container;
    }

    /** 提供 tenantDataSources Map（schema→DataSource），由 Starter 的 TenantIsolationAutoConfiguration 消费。 */
    @Bean(name = "tenantDataSources")
    public Map<String, DataSource> tenantDataSources(GovernanceProperties props) {
        var tenantProps = props.getTenant();
        String url = System.getenv().getOrDefault("PG_URL",
                "jdbc:postgresql://localhost:5432/agent_app");
        String user = System.getenv().getOrDefault("PG_USER", "agent_app");
        String password = System.getenv("PG_PASSWORD");
        if (password == null || password.isBlank()) {
            throw new IllegalStateException("PG_PASSWORD 必须通过环境变量提供");
        }
        String driver = "org.postgresql.Driver";

        TenantSchemaResolver resolver = new TenantSchemaResolver(tenantProps);
        Map<String, DataSource> dataSources = new LinkedHashMap<>();

        // public 兜底数据源（只做 DDL/管理，不放业务数据）
        HikariDataSource defaultDs = buildDs(url, user, password, driver,
                "public", "public");
        dataSources.put(tenantProps.getDefaultSchema(), defaultDs);

        for (String tenant : tenantProps.getTenants()) {
            String schema = resolver.schemaOf(tenant);
            HikariDataSource ds = buildDs(url, user, password, driver, schema, tenant);
            dataSources.put(schema, ds);
            log.info("租户数据源已注册 tenant={} schema={}", tenant, schema);
        }
        return dataSources;
    }

    private HikariDataSource buildDs(String url, String user, String password, String driver,
                                     String schema, String tenantForRls) {
        HikariDataSource ds = new HikariDataSource();
        ds.setJdbcUrl(url);
        ds.setUsername(user);
        ds.setPassword(password);
        ds.setDriverClassName(driver);
        ds.setMaximumPoolSize(10);
        ds.setPoolName("tenant-pool-" + schema);
        // 每个连接建立时绑定 search_path + app.current_tenant + app.current_schema（RLS 双条件）。
        ds.setConnectionInitSql("SELECT set_config('search_path', '" + safeLiteral(schema + ", public") +
                "', false), set_config('app.current_tenant', '" + safeLiteral(tenantForRls) +
                "', false), set_config('app.current_schema', '" + safeLiteral(schema) + "', false)");
        return ds;
    }

    private static String safeLiteral(String value) {
        return value == null ? "" : value.replace("'", "''");
    }
}
