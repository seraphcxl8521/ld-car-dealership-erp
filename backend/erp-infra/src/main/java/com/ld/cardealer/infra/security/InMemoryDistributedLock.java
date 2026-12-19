package com.ld.cardealer.infra.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
@ConditionalOnProperty(name = "erp.redis.enabled", havingValue = "false", matchIfMissing = true)
public class InMemoryDistributedLock implements DistributedLock {

    private final ConcurrentHashMap<String, Long> locks = new ConcurrentHashMap<>();

    @Override
    public LockHandle tryAcquire(String key, Duration ttl) {
        long now = System.currentTimeMillis();
        long expiresAt = now + Math.max(1, ttl.toMillis());
        AtomicBoolean acquired = new AtomicBoolean(false);
        locks.compute(key, (ignored, currentExpiry) -> {
            if (currentExpiry == null || currentExpiry <= now) {
                acquired.set(true);
                return expiresAt;
            }
            return currentExpiry;
        });
        if (!acquired.get()) {
            return null;
        }
        return new Handle(key, expiresAt);
    }

    private final class Handle implements LockHandle {
        private final String key;
        private final long expiresAt;
        private final AtomicBoolean closed = new AtomicBoolean(false);

        private Handle(String key, long expiresAt) {
            this.key = key;
            this.expiresAt = expiresAt;
        }

        @Override
        public String key() {
            return key;
        }

        @Override
        public void close() {
            if (closed.compareAndSet(false, true)) {
                locks.remove(key, expiresAt);
            }
        }
    }
}
