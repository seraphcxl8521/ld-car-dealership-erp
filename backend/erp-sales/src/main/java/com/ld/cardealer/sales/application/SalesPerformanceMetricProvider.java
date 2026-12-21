package com.ld.cardealer.sales.application;

import com.ld.cardealer.infra.port.PerformanceMetricProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

@Service
public class SalesPerformanceMetricProvider implements PerformanceMetricProvider {

    private static final List<MetricCode> SUPPORTED = List.of(
            MetricCode.SALES_DELIVERED_COUNT,
            MetricCode.SALES_DELIVERED_AMOUNT,
            MetricCode.SALES_LOAN_PENETRATION
    );

    private final JdbcTemplate jdbcTemplate;

    public SalesPerformanceMetricProvider(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<MetricCode> supportedMetrics() {
        return SUPPORTED;
    }

    @Override
    public List<MetricValue> fetch(MetricQuery query, List<MetricCode> codes) {
        if (query.userId() == null) {
            return codes.stream()
                    .filter(SUPPORTED::contains)
                    .map(code -> MetricValue.zero(code, "未绑定系统账号"))
                    .toList();
        }
        Long deliveredCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM sal_order
                WHERE tenant_id = ? AND sales_consultant_id = ? AND status = 'DELIVERED'
                  AND delivered_at >= ? AND delivered_at < ?
                """, Long.class, query.tenantId(), query.userId(),
                query.periodStart().atStartOfDay(), query.periodEnd().plusDays(1).atStartOfDay());
        Long deliveredAmount = jdbcTemplate.queryForObject("""
                SELECT COALESCE(SUM(vehicle_sale_price_cents), 0)
                FROM sal_order
                WHERE tenant_id = ? AND sales_consultant_id = ? AND status = 'DELIVERED'
                  AND delivered_at >= ? AND delivered_at < ?
                """, Long.class, query.tenantId(), query.userId(),
                query.periodStart().atStartOfDay(), query.periodEnd().plusDays(1).atStartOfDay());
        Long financeCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM sal_order
                WHERE tenant_id = ? AND sales_consultant_id = ? AND status = 'DELIVERED'
                  AND payment_method = 'FINANCE'
                  AND delivered_at >= ? AND delivered_at < ?
                """, Long.class, query.tenantId(), query.userId(),
                query.periodStart().atStartOfDay(), query.periodEnd().plusDays(1).atStartOfDay());
        long count = deliveredCount == null ? 0L : deliveredCount;
        long amount = deliveredAmount == null ? 0L : deliveredAmount;
        BigDecimal penetration = count == 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf(financeCount == null ? 0L : financeCount)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP);
        List<MetricValue> values = new ArrayList<>();
        for (MetricCode code : codes) {
            if (!SUPPORTED.contains(code)) {
                continue;
            }
            values.add(switch (code) {
                case SALES_DELIVERED_COUNT -> new MetricValue(code, BigDecimal.valueOf(count), "台",
                        String.valueOf(count), "交车确认口径");
                case SALES_DELIVERED_AMOUNT -> new MetricValue(code, BigDecimal.valueOf(amount), "分",
                        String.valueOf(amount), "交付订单成交总额");
                case SALES_LOAN_PENETRATION -> new MetricValue(code, penetration, "%",
                        penetration.toPlainString(), "按揭订单占比");
                default -> null;
            });
        }
        return values.stream().filter(java.util.Objects::nonNull).toList();
    }
}
