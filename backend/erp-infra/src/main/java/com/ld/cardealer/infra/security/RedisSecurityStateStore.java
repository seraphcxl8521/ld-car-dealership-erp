package com.ld.cardealer.infra.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
@ConditionalOnProperty(name = "erp.redis.enabled", havingValue = "true")
public class RedisSecurityStateStore implements SecurityStateStore {

    private static final DefaultRedisScript<Long> INCREMENT_SCRIPT = new DefaultRedisScript<>("""
            local value = redis.call('INCR', KEYS[1])
            redis.call('PEXPIRE', KEYS[1], ARGV[1])
            return value
            """, Long.class);

    private static final DefaultRedisScript<Long> REMAINING_PTTL_SCRIPT = new DefaultRedisScript<>(
            "return redis.call('PTTL', KEYS[1])", Long.class);

    private static final DefaultRedisScript<String> CONSUME_STATE_SCRIPT = new DefaultRedisScript<>("""
            local value = redis.call('GET', KEYS[1])
            if value then
                redis.call('DEL', KEYS[1])
            end
            return value
            """, String.class);

    private final StringRedisTemplate redisTemplate;

    public RedisSecurityStateStore(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Override
    public void blacklistToken(String jti, Duration ttl) {
        if (jti == null || jti.isBlank() || ttl.isNegative() || ttl.isZero()) {
            return;
        }
        redisTemplate.opsForValue().set(blacklistKey(jti), "1", ttl);
    }

    @Override
    public boolean isTokenBlacklisted(String jti) {
        if (jti == null || jti.isBlank()) {
            return false;
        }
        return Boolean.TRUE.equals(redisTemplate.hasKey(blacklistKey(jti)));
    }

    @Override
    public long incrementLoginFailure(String tenantId, String username, Duration ttl) {
        Long count = redisTemplate.execute(INCREMENT_SCRIPT, List.of(loginKey(tenantId, username)),
                String.valueOf(Math.max(1, ttl.toMillis())));
        return count == null ? 0L : count;
    }

    @Override
    public long loginFailureCount(String tenantId, String username) {
        String value = redisTemplate.opsForValue().get(loginKey(tenantId, username));
        if (value == null) {
            return 0L;
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }

    @Override
    public void clearLoginFailure(String tenantId, String username) {
        redisTemplate.delete(loginKey(tenantId, username));
    }

    @Override
    public boolean isLoginLocked(String tenantId, String username) {
        return redisTemplate.hasKey(loginKey(tenantId, username));
    }

    @Override
    public Duration loginLockRemaining(String tenantId, String username) {
        Long pttl = redisTemplate.execute(REMAINING_PTTL_SCRIPT, List.of(loginKey(tenantId, username)));
        if (pttl == null || pttl <= 0) {
            return Duration.ZERO;
        }
        return Duration.ofMillis(pttl);
    }

    @Override
    public void putState(String key, String value, Duration ttl) {
        if (key == null || key.isBlank() || value == null || ttl == null
                || ttl.isNegative() || ttl.isZero()) {
            return;
        }
        redisTemplate.opsForValue().set(stateKey(key), value, ttl);
    }

    @Override
    public String consumeState(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        return redisTemplate.execute(CONSUME_STATE_SCRIPT, List.of(stateKey(key)));
    }

    private String blacklistKey(String jti) {
        return "erp:blacklist:" + jti;
    }

    private String loginKey(String tenantId, String username) {
        return "erp:login:fail:" + tenantId + ":" + username;
    }

    private String stateKey(String key) {
        return "erp:state:" + key;
    }
}
