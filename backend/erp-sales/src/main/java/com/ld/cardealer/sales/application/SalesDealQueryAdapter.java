package com.ld.cardealer.sales.application;

import com.ld.cardealer.infra.port.SalesDealQuery;
import com.ld.cardealer.sales.infrastructure.SalesOrderMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Service
public class SalesDealQueryAdapter implements SalesDealQuery {

    private final SalesOrderMapper salesOrderMapper;

    public SalesDealQueryAdapter(SalesOrderMapper salesOrderMapper) {
        this.salesOrderMapper = salesOrderMapper;
    }

    @Override
    public boolean hasDeliveredDeal(long tenantId, long customerId, long excludeStoreId) {
        Long count = salesOrderMapper.countDeliveredDealsAtOtherStores(
                tenantId, customerId, excludeStoreId);
        return count != null && count > 0;
    }

    @Override
    public List<DealAttribution> listDeliveredAttributions(long tenantId, List<Long> storeIds,
                                                           LocalDate from, LocalDate to) {
        if (storeIds == null || storeIds.isEmpty()) {
            return List.of();
        }
        List<Map<String, Object>> rows = salesOrderMapper.findDeliveredAttributions(
                tenantId, storeIds, from == null ? null : from.atStartOfDay(),
                to == null ? null : to.plusDays(1).atStartOfDay());
        return rows.stream().map(row -> new DealAttribution(
                ((Number) row.get("id")).longValue(),
                ((Number) row.get("store_id")).longValue(),
                row.get("source_channel_id") == null ? null
                        : ((Number) row.get("source_channel_id")).longValue(),
                row.get("source_campaign_id") == null ? null
                        : ((Number) row.get("source_campaign_id")).longValue(),
                ((Number) row.get("customer_id")).longValue(),
                row.get("delivered_at") == null ? null
                        : toDateTime(row.get("delivered_at")))).toList();
    }

    private LocalDateTime toDateTime(Object value) {
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toLocalDateTime();
        }
        if (value instanceof LocalDateTime dateTime) {
            return dateTime;
        }
        return LocalDateTime.parse(String.valueOf(value).replace(' ', 'T'));
    }
}
