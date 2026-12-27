package com.ld.cardealer.assistant.spi;

import com.cxl.ai.copilot.core.security.AiRateLimiter;
import com.ld.cardealer.infra.security.RateLimiter;

/**
 * 将 kit {@link AiRateLimiter} 桥接到 ERP 既有的 Redis / 内存双模式滑动窗口限流器。
 */
public class ErpAiRateLimiter implements AiRateLimiter {

    private final RateLimiter delegate;

    public ErpAiRateLimiter(RateLimiter delegate) {
        this.delegate = delegate;
    }

    @Override
    public Decision tryAcquire(String key, int limit, int windowSeconds) {
        RateLimiter.Decision decision = delegate.tryAcquire(key, limit, windowSeconds);
        return decision.allowed()
                ? Decision.allow(decision.remaining())
                : Decision.deny(decision.retryAfterSeconds());
    }
}
