package com.ld.cardealer.infra.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

@Component
@ConditionalOnProperty(name = "erp.redis.enabled", havingValue = "true")
public class RedisRateLimiter implements RateLimiter {

    private static final DefaultRedisScript<List> SLIDING_WINDOW_SCRIPT = new DefaultRedisScript<>("""
            local key = KEYS[1]
            local now = tonumber(ARGV[1])
            local window = tonumber(ARGV[2])
            local limit = tonumber(ARGV[3])
            local member = ARGV[4]
            redis.call('ZREMRANGEBYSCORE', key, '-inf', now - window)
            local count = redis.call('ZCARD', key)
            if count < limit then
                redis.call('ZADD', key, now, member)
                redis.call('PEXPIRE', key, window)
                return {1, limit - count - 1, 0}
            end
            local oldest = redis.call('ZRANGE', key, 0, 0, 'WITHSCORES')
            local retry = window
            if oldest[2] then
                retry = math.max(1, now - tonumber(oldest[2]) + window)
            end
            return {0, 0, retry}
            """, List.class);

    private final StringRedisTemplate redisTemplate;

    public RedisRateLimiter(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Override
    public Decision tryAcquire(String key, int limit, long windowSeconds) {
        long now = System.currentTimeMillis();
        long windowMillis = Math.max(1, windowSeconds) * 1000L;
        String rateKey = "erp:rate:" + key;
        List<?> result = redisTemplate.execute(SLIDING_WINDOW_SCRIPT, List.of(rateKey),
                String.valueOf(now), String.valueOf(windowMillis), String.valueOf(limit),
                UUID.randomUUID().toString());
        if (result == null || result.size() < 3) {
            return Decision.reject(windowSeconds);
        }
        long allowed = ((Number) result.get(0)).longValue();
        long remaining = ((Number) result.get(1)).longValue();
        long retryMillis = ((Number) result.get(2)).longValue();
        if (allowed == 1L) {
            return Decision.allow(remaining);
        }
        return Decision.reject(Math.max(1, (retryMillis + 999) / 1000));
    }
}
