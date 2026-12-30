package com.ld.cardealer.agent.spi;

import com.cxl.ai.copilot.core.security.EphemeralStateStore;
import com.cxl.ai.copilot.satoken.RedissonEphemeralStateStore;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Objects;
import java.util.Optional;

/**
 * 基于 kit Redisson 的短态存储；未装配 RedissonClient 时启动即失败，不回退进程内实现。
 */
@Component
public class ErpEphemeralStateStore implements EphemeralStateStore {

    private static final String KEY_PREFIX = "erp:agent:state:";

    private final EphemeralStateStore delegate;

    @Autowired
    public ErpEphemeralStateStore(ObjectProvider<RedissonClient> redissonClientProvider) {
        this(toDelegate(redissonClientProvider.getIfAvailable()));
    }

    ErpEphemeralStateStore(EphemeralStateStore delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    private static EphemeralStateStore toDelegate(RedissonClient redissonClient) {
        if (redissonClient == null) {
            throw new IllegalStateException("RedissonClient is required for ErpEphemeralStateStore");
        }
        return new RedissonEphemeralStateStore(redissonClient, KEY_PREFIX);
    }

    @Override
    public void put(String key, String value, Duration ttl) {
        delegate.put(key, value, ttl);
    }

    @Override
    public Optional<String> consume(String key) {
        return delegate.consume(key);
    }
}
