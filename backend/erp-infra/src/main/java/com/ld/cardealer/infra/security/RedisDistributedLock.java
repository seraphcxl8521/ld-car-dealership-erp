package com.ld.cardealer.infra.security;

import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

@Component
public class RedisDistributedLock implements DistributedLock {

    private final RedissonClient redissonClient;

    public RedisDistributedLock(RedissonClient redissonClient) {
        this.redissonClient = redissonClient;
    }

    @Override
    public LockHandle tryAcquire(String key, Duration ttl) {
        String lockKey = "erp:lock:" + key;
        RLock lock = redissonClient.getLock(lockKey);
        try {
            if (!lock.tryLock(0, Math.max(1, ttl.toMillis()), TimeUnit.MILLISECONDS)) {
                return null;
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return null;
        }
        return new Handle(lockKey, lock);
    }

    private final class Handle implements LockHandle {
        private final String lockKey;
        private final RLock lock;

        private Handle(String lockKey, RLock lock) {
            this.lockKey = lockKey;
            this.lock = lock;
        }

        @Override
        public String key() {
            return lockKey;
        }

        @Override
        public void close() {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }
}
