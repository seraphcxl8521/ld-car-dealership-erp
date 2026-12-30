package com.ld.cardealer.assistant.spi;

import com.cxl.ai.copilot.core.security.AiRateLimiter;
import com.cxl.ai.copilot.core.security.InMemoryRateLimiter;
import com.cxl.ai.copilot.satoken.RedissonRateLimiter;
import org.redisson.api.RedissonClient;

/**
 * 基于 kit Redisson 滑动窗口的限流器；未装配 RedissonClient（纯单测）时回退进程内实现。
 */
public class ErpAiRateLimiter implements AiRateLimiter {

    private static final String KEY_PREFIX = "erp:ai:rate:";

    private final AiRateLimiter delegate;

    public ErpAiRateLimiter(RedissonClient redissonClient) {
        this.delegate = redissonClient == null
                ? new InMemoryRateLimiter()
                : new RedissonRateLimiter(redissonClient, KEY_PREFIX);
    }

    @Override
    public Decision tryAcquire(String key, int limit, int windowSeconds) {
        return delegate.tryAcquire(key, limit, windowSeconds);
    }
}
