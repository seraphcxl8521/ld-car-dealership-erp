package com.ld.cardealer.bootstrap.config;

import org.redisson.config.SingleServerConfig;
import org.redisson.spring.starter.RedissonAutoConfigurationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RedissonConfig {

    @Bean
    public RedissonAutoConfigurationCustomizer blankPasswordNormalizer() {
        return config -> {
            if (config.isSingleConfig()) {
                SingleServerConfig single = config.useSingleServer();
                if (single.getPassword() != null && single.getPassword().isBlank()) {
                    single.setPassword(null);
                }
            }
        };
    }
}
