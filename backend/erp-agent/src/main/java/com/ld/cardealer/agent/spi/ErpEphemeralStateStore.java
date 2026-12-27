package com.ld.cardealer.agent.spi;

import com.cxl.ai.copilot.core.security.EphemeralStateStore;
import com.ld.cardealer.infra.security.SecurityStateStore;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

/**
 * 将 kit 一次性短期状态桥接到 ERP 既有 SecurityStateStore（Redis/内存双模式）。
 */
@Component
public class ErpEphemeralStateStore implements EphemeralStateStore {

    private final SecurityStateStore securityStateStore;

    public ErpEphemeralStateStore(SecurityStateStore securityStateStore) {
        this.securityStateStore = securityStateStore;
    }

    @Override
    public void put(String key, String value, Duration ttl) {
        securityStateStore.putState(key, value, ttl);
    }

    @Override
    public Optional<String> consume(String key) {
        return Optional.ofNullable(securityStateStore.consumeState(key));
    }
}
