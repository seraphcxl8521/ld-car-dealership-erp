package com.ld.cardealer.infra.security;

import org.redisson.api.RAtomicLong;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class RedisSecurityStateStore implements SecurityStateStore {

    private final RedissonClient redissonClient;

    public RedisSecurityStateStore(RedissonClient redissonClient) {
        this.redissonClient = redissonClient;
    }

    @Override
    public long incrementLoginFailure(String tenantId, String username, Duration ttl) {
        RAtomicLong counter = redissonClient.getAtomicLong(loginKey(tenantId, username));
        long count = counter.incrementAndGet();
        counter.expire(Duration.ofMillis(Math.max(1, ttl.toMillis())));
        return count;
    }

    @Override
    public long loginFailureCount(String tenantId, String username) {
        return redissonClient.getAtomicLong(loginKey(tenantId, username)).get();
    }

    @Override
    public void clearLoginFailure(String tenantId, String username) {
        redissonClient.getAtomicLong(loginKey(tenantId, username)).delete();
    }

    @Override
    public boolean isLoginLocked(String tenantId, String username) {
        return redissonClient.getAtomicLong(loginKey(tenantId, username)).isExists();
    }

    @Override
    public Duration loginLockRemaining(String tenantId, String username) {
        long remaining = redissonClient.getAtomicLong(loginKey(tenantId, username)).remainTimeToLive();
        if (remaining <= 0) {
            return Duration.ZERO;
        }
        return Duration.ofMillis(remaining);
    }

    @Override
    public void putState(String key, String value, Duration ttl) {
        if (key == null || key.isBlank() || value == null || ttl == null
                || ttl.isNegative() || ttl.isZero()) {
            return;
        }
        redissonClient.<String>getBucket(stateKey(key), StringCodec.INSTANCE).set(value, ttl);
    }

    @Override
    public String consumeState(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        RBucket<String> bucket = redissonClient.getBucket(stateKey(key), StringCodec.INSTANCE);
        return bucket.getAndDelete();
    }

    private String loginKey(String tenantId, String username) {
        return "erp:login:fail:" + tenantId + ":" + username;
    }

    private String stateKey(String key) {
        return "erp:state:" + key;
    }
}
