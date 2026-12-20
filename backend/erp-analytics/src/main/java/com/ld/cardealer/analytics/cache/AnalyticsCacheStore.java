package com.ld.cardealer.analytics.cache;

import java.time.Duration;

public interface AnalyticsCacheStore {

    String get(String key);

    void put(String key, String value, Duration ttl);

    void evictTenant(long tenantId);
}
