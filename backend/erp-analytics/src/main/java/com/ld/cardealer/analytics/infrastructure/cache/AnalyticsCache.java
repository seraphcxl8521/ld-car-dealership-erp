package com.ld.cardealer.analytics.infrastructure.cache;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.analytics.cache.AnalyticsCacheStore;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

@Component
public class AnalyticsCache {

    private final AnalyticsCacheStore store;
    private final ObjectMapper objectMapper;
    private final long minTtlSeconds;
    private final long maxTtlSeconds;

    public AnalyticsCache(AnalyticsCacheStore store, ObjectMapper objectMapper,
                          @Value("${erp.analytics.cache-ttl-min-seconds:30}") long minTtlSeconds,
                          @Value("${erp.analytics.cache-ttl-max-seconds:60}") long maxTtlSeconds) {
        this.store = store;
        this.objectMapper = objectMapper;
        this.minTtlSeconds = Math.max(1, minTtlSeconds);
        this.maxTtlSeconds = Math.max(this.minTtlSeconds, maxTtlSeconds);
    }

    /**
     * Cache key always binds tenant, data scope, cost-permission flag, metric code and query fingerprint.
     */
    public String key(String metricCode, Object queryFingerprint) {
        TenantContext.CurrentUser current = TenantContext.require();
        String scopeType = current.dataScope() == null ? "UNKNOWN" : current.dataScope();
        String scopeHash = sha256(scopeType + "|" + current.currentStoreId() + "|"
                + current.permittedStoreIds() + "|" + current.allStores() + "|"
                + (current.hasSelfScope() ? current.userId() : 0L));
        String costFlag = "v=" + current.canViewVehicleCost()
                + "|p=" + current.canViewPartCost()
                + "|a=" + canViewAftersalesCost(current);
        return "ana:" + current.tenantId() + ":" + scopeType + ":" + scopeHash + ":" + costFlag
                + ":" + metricCode + ":" + sha256(json(queryFingerprint));
    }

    public <T> T getOrCompute(String metricCode, Object queryFingerprint, Class<T> type, Supplier<T> loader) {
        String cacheKey = key(metricCode, queryFingerprint);
        String cached = store.get(cacheKey);
        if (cached != null) {
            try {
                return objectMapper.readValue(cached, type);
            } catch (JsonProcessingException ignored) {
                // Corrupt/legacy payload: recompute and overwrite.
            }
        }
        T value = loader.get();
        if (value != null) {
            long ttl = ThreadLocalRandom.current().nextLong(minTtlSeconds, maxTtlSeconds + 1);
            store.put(cacheKey, json(value), Duration.ofSeconds(ttl));
        }
        return value;
    }

    public void evictTenant(long tenantId) {
        store.evictTenant(tenantId);
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize analytics cache payload", ex);
        }
    }

    private boolean canViewAftersalesCost(TenantContext.CurrentUser current) {
        return current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE", "STORE_GM", "STORE_FINANCE",
                "AFTERSALES_MANAGER", "WAREHOUSE_KEEPER");
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to hash analytics cache key", ex);
        }
    }
}
