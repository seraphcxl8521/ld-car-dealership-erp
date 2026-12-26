package com.ld.cardealer.infra.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;

@Component
@ConditionalOnProperty(name = "erp.redis.enabled", havingValue = "false", matchIfMissing = true)
public class InMemorySecurityStateStore implements SecurityStateStore {

    private final ConcurrentHashMap<String, ExpiringValue> blacklist = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, LoginFailure> loginFailures = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, StateValue> states = new ConcurrentHashMap<>();

    @Override
    public void blacklistToken(String jti, Duration ttl) {
        if (jti == null || jti.isBlank() || ttl.isNegative() || ttl.isZero()) {
            return;
        }
        blacklist.put(jti, new ExpiringValue(System.currentTimeMillis() + ttl.toMillis()));
    }

    @Override
    public boolean isTokenBlacklisted(String jti) {
        ExpiringValue value = jti == null ? null : blacklist.get(jti);
        if (value == null) {
            return false;
        }
        if (value.expiresAt() <= System.currentTimeMillis()) {
            blacklist.remove(jti, value);
            return false;
        }
        return true;
    }

    @Override
    public long incrementLoginFailure(String tenantId, String username, Duration ttl) {
        String key = loginKey(tenantId, username);
        long now = System.currentTimeMillis();
        LoginFailure updated = loginFailures.compute(key, (ignored, current) -> {
            if (current == null || current.expiresAt() <= now) {
                return new LoginFailure(1, now + ttl.toMillis());
            }
            return new LoginFailure(current.count() + 1, now + ttl.toMillis());
        });
        return updated.count();
    }

    @Override
    public long loginFailureCount(String tenantId, String username) {
        String key = loginKey(tenantId, username);
        LoginFailure current = loginFailures.get(key);
        if (current == null || current.expiresAt() <= System.currentTimeMillis()) {
            loginFailures.remove(key, current);
            return 0;
        }
        return current.count();
    }

    @Override
    public void clearLoginFailure(String tenantId, String username) {
        loginFailures.remove(loginKey(tenantId, username));
    }

    @Override
    public boolean isLoginLocked(String tenantId, String username) {
        return loginLockRemaining(tenantId, username).toMillis() > 0;
    }

    @Override
    public Duration loginLockRemaining(String tenantId, String username) {
        String key = loginKey(tenantId, username);
        LoginFailure current = loginFailures.get(key);
        if (current == null) {
            return Duration.ZERO;
        }
        long remaining = current.expiresAt() - System.currentTimeMillis();
        if (remaining <= 0) {
            loginFailures.remove(key, current);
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
        states.put(key, new StateValue(value, System.currentTimeMillis() + ttl.toMillis()));
    }

    @Override
    public String consumeState(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        StateValue state = states.remove(key);
        if (state == null || state.expiresAt() <= System.currentTimeMillis()) {
            return null;
        }
        return state.value();
    }

    private String loginKey(String tenantId, String username) {
        return tenantId + ":" + username;
    }

    private record ExpiringValue(long expiresAt) {
    }

    private record LoginFailure(long count, long expiresAt) {
    }

    private record StateValue(String value, long expiresAt) {
    }
}
