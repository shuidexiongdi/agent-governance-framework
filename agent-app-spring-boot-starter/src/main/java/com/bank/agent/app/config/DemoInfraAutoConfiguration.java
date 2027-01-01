package com.bank.agent.app.config;

import com.bank.agent.app.demo.InMemoryRedisConfig;
import com.bank.agent.app.web.GovernanceDataController;
import com.bank.agent.governance.config.ConfigVersionRegistry;
import com.bank.agent.governance.config.GovernanceProperties;
import com.bank.agent.governance.memory.MemoryService;
import com.bank.agent.governance.memory.Tokenizer;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * demo profile 基础设施工厂：内存 Redis + 治理数据只读接口。
 * 生产 profile 不加载本配置，使用真实 Redis 与独立管理端口。
 */
@AutoConfiguration(before = com.bank.agent.governance.config.GovernanceAutoConfiguration.class)
@Profile("demo")
public class DemoInfraAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public InMemoryRedisConfig.Store redisStore() {
        return new InMemoryRedisConfig.Store();
    }

    @Bean
    @ConditionalOnMissingBean
    public StringRedisTemplate stringRedisTemplate(InMemoryRedisConfig.Store store) {
        return new InMemoryRedisConfig.InMemoryStringRedisTemplate(store);
    }

    @Bean
    @ConditionalOnMissingBean
    public RedisMessageListenerContainer redisMessageListenerContainer(InMemoryRedisConfig.Store store) {
        return new InMemoryRedisConfig.InMemoryMessageListenerContainer(store);
    }

    @Bean
    @ConditionalOnMissingBean
    public GovernanceDataController governanceDataController(
            JdbcTemplate jdbc,
            InMemoryRedisConfig.Store store,
            ConfigVersionRegistry configRegistry,
            ObjectMapper objectMapper,
            ObjectProvider<MemoryService> memoryService,
            GovernanceProperties governanceProps,
            Tokenizer tokenizer) {
        return new GovernanceDataController(jdbc, store, configRegistry, objectMapper,
                memoryService, governanceProps, tokenizer);
    }
}
