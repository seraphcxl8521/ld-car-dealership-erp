package com.ld.cardealer.infra.security;

import org.redisson.api.RScript;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

@Component
public class RedisRateLimiter implements RateLimiter {

    private static final String SLIDING_WINDOW_SCRIPT = """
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
                retry = math.max(1, tonumber(oldest[2]) + window - now)
            end
            return {0, 0, retry}
            """;

    private final RedissonClient redissonClient;

    public RedisRateLimiter(RedissonClient redissonClient) {
        this.redissonClient = redissonClient;
    }

    @Override
    public Decision tryAcquire(String key, int limit, long windowSeconds) {
        long now = System.currentTimeMillis();
        long windowMillis = Math.max(1, windowSeconds) * 1000L;
        String rateKey = "erp:rate:" + key;
        List<?> result = redissonClient.getScript(StringCodec.INSTANCE).eval(
                RScript.Mode.READ_WRITE, SLIDING_WINDOW_SCRIPT, RScript.ReturnType.MULTI,
                Collections.singletonList(rateKey),
                String.valueOf(now), String.valueOf(windowMillis), String.valueOf(limit),
                UUID.randomUUID().toString());
        if (result == null || result.size() < 3) {
            return Decision.reject(windowSeconds);
        }
        long allowed = toLong(result.get(0));
        long remaining = toLong(result.get(1));
        long retryMillis = toLong(result.get(2));
        if (allowed == 1L) {
            return Decision.allow(remaining);
        }
        return Decision.reject(Math.max(1, (retryMillis + 999) / 1000));
    }

    private long toLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        return value == null ? 0L : Long.parseLong(value.toString());
    }
}
