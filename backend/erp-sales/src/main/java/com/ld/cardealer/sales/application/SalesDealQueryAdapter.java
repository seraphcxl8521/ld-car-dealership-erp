package com.ld.cardealer.sales.application;

import com.ld.cardealer.infra.port.SalesDealQuery;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class SalesDealQueryAdapter implements SalesDealQuery {

    private final JdbcTemplate jdbcTemplate;

    public SalesDealQueryAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public boolean hasDeliveredDeal(long tenantId, long customerId, long excludeStoreId) {
        Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sal_order
                WHERE tenant_id = ? AND customer_id = ? AND status = 'DELIVERED'
                  AND store_id <> ?
                """, Long.class, tenantId, customerId, excludeStoreId);
        return count != null && count > 0;
    }

    @Override
    public List<DealAttribution> listDeliveredAttributions(long tenantId, List<Long> storeIds,
                                                           LocalDate from, LocalDate to) {
        if (storeIds == null || storeIds.isEmpty()) {
            return List.of();
        }
        String placeholders = String.join(",", storeIds.stream().map(id -> "?").toList());
        StringBuilder sql = new StringBuilder("""
                SELECT id, store_id, source_channel_id, source_campaign_id, customer_id, delivered_at
                FROM sal_order
                WHERE tenant_id = ? AND status = 'DELIVERED' AND store_id IN (%s)
                """.formatted(placeholders));
        java.util.List<Object> args = new java.util.ArrayList<>();
        args.add(tenantId);
        args.addAll(storeIds);
        if (from != null) {
            sql.append(" AND delivered_at >= ?");
            args.add(from.atStartOfDay());
        }
        if (to != null) {
            sql.append(" AND delivered_at < ?");
            args.add(to.plusDays(1).atStartOfDay());
        }
        sql.append(" ORDER BY id");
        return jdbcTemplate.query(sql.toString(), (rs, rowNum) -> new DealAttribution(
                rs.getLong("id"),
                rs.getLong("store_id"),
                rs.getObject("source_channel_id", Long.class),
                rs.getObject("source_campaign_id", Long.class),
                rs.getLong("customer_id"),
                rs.getTimestamp("delivered_at") == null ? null
                        : rs.getTimestamp("delivered_at").toLocalDateTime()), args.toArray());
    }
}
