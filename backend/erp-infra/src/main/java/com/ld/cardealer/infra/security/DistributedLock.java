package com.ld.cardealer.infra.security;

import java.time.Duration;
import java.util.function.Supplier;

public interface DistributedLock {

    LockHandle tryAcquire(String key, Duration ttl);

    default <T> T executeWithLock(String key, Duration ttl, Supplier<T> action) {
        LockHandle handle = tryAcquire(key, ttl);
        if (handle == null) {
            throw LockAcquisitionException.forKey(key);
        }
        try (handle) {
            return action.get();
        }
    }

    default void runWithLock(String key, Duration ttl, Runnable action) {
        executeWithLock(key, ttl, () -> {
            action.run();
            return null;
        });
    }

    interface LockHandle extends AutoCloseable {
        String key();

        @Override
        void close();
    }

    final class LockAcquisitionException extends RuntimeException {
        private final String key;

        private LockAcquisitionException(String key) {
            super("Resource is busy, please retry: " + key);
            this.key = key;
        }

        public static LockAcquisitionException forKey(String key) {
            return new LockAcquisitionException(key);
        }

        public String key() {
            return key;
        }
    }
}
