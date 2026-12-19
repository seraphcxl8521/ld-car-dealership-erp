package com.ld.cardealer.infra.security;

public interface RateLimiter {

    Decision tryAcquire(String key, int limit, long windowSeconds);

    record Decision(boolean allowed, long remaining, long retryAfterSeconds) {
        public static Decision allow(long remaining) {
            return new Decision(true, remaining, 0);
        }

        public static Decision reject(long retryAfterSeconds) {
            return new Decision(false, 0, Math.max(1, retryAfterSeconds));
        }
    }
}
