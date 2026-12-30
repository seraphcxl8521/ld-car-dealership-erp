package com.ld.cardealer.analytics.infrastructure.cache;

import com.ld.cardealer.analytics.cache.AnalyticsCacheStore;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class RedisAnalyticsCacheStore implements AnalyticsCacheStore {

    private final RedissonClient redissonClient;

    public RedisAnalyticsCacheStore(RedissonClient redissonClient) {
        this.redissonClient = redissonClient;
    }

    @Override
    public String get(String key) {
        return redissonClient.<String>getBucket(key, StringCodec.INSTANCE).get();
    }

    @Override
    public void put(String key, String value, Duration ttl) {
        redissonClient.<String>getBucket(key, StringCodec.INSTANCE).set(value, ttl);
    }

    @Override
    public void evictTenant(long tenantId) {
        redissonClient.getKeys().deleteByPattern("ana:" + tenantId + ":*");
    }
}
