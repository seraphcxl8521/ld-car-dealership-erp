package com.ld.cardealer.infra.security;

import java.time.Duration;

public interface SecurityStateStore {

    void blacklistToken(String jti, Duration ttl);

    boolean isTokenBlacklisted(String jti);

    long incrementLoginFailure(String tenantId, String username, Duration ttl);

    long loginFailureCount(String tenantId, String username);

    void clearLoginFailure(String tenantId, String username);

    boolean isLoginLocked(String tenantId, String username);

    Duration loginLockRemaining(String tenantId, String username);

    void putState(String key, String value, Duration ttl);

    String consumeState(String key);
}
