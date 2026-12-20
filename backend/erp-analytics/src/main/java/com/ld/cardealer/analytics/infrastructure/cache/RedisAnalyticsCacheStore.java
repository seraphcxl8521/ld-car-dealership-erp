package com.ld.cardealer.analytics.infrastructure.cache;

import com.ld.cardealer.analytics.cache.AnalyticsCacheStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Set;

@Component
@ConditionalOnProperty(name = "erp.redis.enabled", havingValue = "true")
public class RedisAnalyticsCacheStore implements AnalyticsCacheStore {

    private final StringRedisTemplate redisTemplate;

    public RedisAnalyticsCacheStore(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Override
    public String get(String key) {
        return redisTemplate.opsForValue().get(key);
    }

    @Override
    public void put(String key, String value, Duration ttl) {
        redisTemplate.opsForValue().set(key, value, ttl);
    }

    @Override
    public void evictTenant(long tenantId) {
        Set<String> keys = redisTemplate.keys("ana:" + tenantId + ":*");
        if (keys != null && !keys.isEmpty()) {
            redisTemplate.delete(keys);
        }
    }
}
