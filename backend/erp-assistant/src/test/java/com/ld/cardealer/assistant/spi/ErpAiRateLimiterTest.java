package com.ld.cardealer.assistant.spi;

import com.cxl.ai.copilot.core.security.AiRateLimiter;
import com.cxl.ai.copilot.core.security.InMemoryRateLimiter;
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ErpAiRateLimiterTest {

    @Test
    void failsFastWithoutRedissonClient() {
        assertThatThrownBy(() -> new ErpAiRateLimiter((RedissonClient) null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RedissonClient");
    }

    @Test
    void delegatesToConfiguredRateLimiter() {
        ErpAiRateLimiter limiter = new ErpAiRateLimiter(new InMemoryRateLimiter());

        AiRateLimiter.Decision first = limiter.tryAcquire("assistant:1001:3002:minute", 1, 60);
        AiRateLimiter.Decision second = limiter.tryAcquire("assistant:1001:3002:minute", 1, 60);

        assertThat(first.allowed()).isTrue();
        assertThat(first.remaining()).isZero();
        assertThat(second.allowed()).isFalse();
        assertThat(second.retryAfterSeconds()).isGreaterThanOrEqualTo(1);
    }
}
