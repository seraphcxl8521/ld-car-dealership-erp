package com.ld.cardealer.analytics.infrastructure.query;

import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class AnalyticsStoreQueries {

    private final AnalyticsQueryExecutor query;

    public AnalyticsStoreQueries(AnalyticsQueryExecutor query) {
        this.query = query;
    }

    public Long countOpenStore(long tenantId, long requestedStoreId) {
        return query.queryLong("""
                SELECT COUNT(*) FROM sys_store
                WHERE tenant_id = ? AND id = ? AND status = 'OPEN'
                """, tenantId, requestedStoreId);
    }

    public List<Long> listOpenStoreIds(long tenantId) {
        return query.query("""
                SELECT id FROM sys_store WHERE tenant_id = ? AND status = 'OPEN' ORDER BY id
                """, Long.class, tenantId);
    }
}
