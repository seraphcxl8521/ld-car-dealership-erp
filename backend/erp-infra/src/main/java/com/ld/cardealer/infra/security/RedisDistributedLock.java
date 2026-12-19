package com.ld.cardealer.infra.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

@Component
@ConditionalOnProperty(name = "erp.redis.enabled", havingValue = "true")
public class RedisDistributedLock implements DistributedLock {

    private static final DefaultRedisScript<Long> ACQUIRE_SCRIPT = new DefaultRedisScript<>("""
            if redis.call('SET', KEYS[1], ARGV[1], 'NX', 'PX', ARGV[2]) then
                return 1
            end
            return 0
            """, Long.class);

    private static final DefaultRedisScript<Long> RELEASE_SCRIPT = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) == ARGV[1] then
                return redis.call('DEL', KEYS[1])
            end
            return 0
            """, Long.class);

    private final StringRedisTemplate redisTemplate;

    public RedisDistributedLock(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Override
    public LockHandle tryAcquire(String key, Duration ttl) {
        String lockKey = "erp:lock:" + key;
        String token = UUID.randomUUID().toString();
        Long acquired = redisTemplate.execute(ACQUIRE_SCRIPT, List.of(lockKey), token,
                String.valueOf(Math.max(1, ttl.toMillis())));
        if (acquired == null || acquired != 1L) {
            return null;
        }
        return new Handle(lockKey, token);
    }

    private final class Handle implements LockHandle {
        private final String lockKey;
        private final String token;

        private Handle(String lockKey, String token) {
            this.lockKey = lockKey;
            this.token = token;
        }

        @Override
        public String key() {
            return lockKey;
        }

        @Override
        public void close() {
            redisTemplate.execute(RELEASE_SCRIPT, List.of(lockKey), token);
        }
    }
}
