package com.ld.cardealer.assistant.spi;

import com.cxl.ai.copilot.core.security.AiRateLimiter;
import com.cxl.ai.copilot.satoken.RedissonRateLimiter;
import org.redisson.api.RedissonClient;

import java.util.Objects;

/**
 * 基于 kit Redisson 滑动窗口的限流器；未装配 RedissonClient 时启动即失败，不回退进程内实现。
 */
public class ErpAiRateLimiter implements AiRateLimiter {

    private static final String KEY_PREFIX = "erp:ai:rate:";

    private final AiRateLimiter delegate;

    public ErpAiRateLimiter(RedissonClient redissonClient) {
        this(toDelegate(redissonClient));
    }

    ErpAiRateLimiter(AiRateLimiter delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    private static AiRateLimiter toDelegate(RedissonClient redissonClient) {
        if (redissonClient == null) {
            throw new IllegalStateException("RedissonClient is required for ErpAiRateLimiter");
        }
        return new RedissonRateLimiter(redissonClient, KEY_PREFIX);
    }

    @Override
    public Decision tryAcquire(String key, int limit, int windowSeconds) {
        return delegate.tryAcquire(key, limit, windowSeconds);
    }
}
