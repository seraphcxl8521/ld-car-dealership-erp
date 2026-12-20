package com.ld.cardealer.analytics.infrastructure.cache;

import com.ld.cardealer.analytics.cache.AnalyticsCacheStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
@ConditionalOnProperty(name = "erp.redis.enabled", havingValue = "false", matchIfMissing = true)
public class InMemoryAnalyticsCacheStore implements AnalyticsCacheStore {

    private record Entry(String value, long expiresAtMillis) {
    }

    private static final int MAX_ENTRIES = 10_000;

    private final Map<String, Entry> entries = new ConcurrentHashMap<>();

    @Override
    public String get(String key) {
        Entry entry = entries.get(key);
        if (entry == null) {
            return null;
        }
        if (System.currentTimeMillis() >= entry.expiresAtMillis()) {
            entries.remove(key, entry);
            return null;
        }
        return entry.value();
    }

    @Override
    public void put(String key, String value, Duration ttl) {
        if (entries.size() >= MAX_ENTRIES) {
            long now = System.currentTimeMillis();
            entries.entrySet().removeIf(item -> item.getValue().expiresAtMillis() <= now);
            if (entries.size() >= MAX_ENTRIES) {
                entries.clear();
            }
        }
        entries.put(key, new Entry(value, System.currentTimeMillis() + Math.max(1, ttl.toMillis())));
    }

    @Override
    public void evictTenant(long tenantId) {
        String prefix = "ana:" + tenantId + ":";
        entries.keySet().removeIf(key -> key.startsWith(prefix));
    }
}
