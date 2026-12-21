package com.ld.cardealer.aftersales.application;

import com.ld.cardealer.infra.port.PerformanceMetricProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

@Service
public class AftersalesPerformanceMetricProvider implements PerformanceMetricProvider {

    private static final List<MetricCode> SUPPORTED = List.of(
            MetricCode.AFTERSALES_COMPLETED_COUNT,
            MetricCode.AFTERSALES_SETTLED_REVENUE,
            MetricCode.AFTERSALES_REWORK_RATE
    );

    private final JdbcTemplate jdbcTemplate;

    public AftersalesPerformanceMetricProvider(JdbcTemplate jdbcTemplate) {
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
        Long completed = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM aft_work_order
                WHERE tenant_id = ? AND service_advisor_id = ? AND status IN ('SETTLED', 'CLOSED')
                  AND COALESCE(closed_at, settled_at) >= ? AND COALESCE(closed_at, settled_at) < ?
                """, Long.class, query.tenantId(), query.userId(),
                query.periodStart().atStartOfDay(), query.periodEnd().plusDays(1).atStartOfDay());
        Long revenue = jdbcTemplate.queryForObject("""
                SELECT COALESCE(SUM(receivable_total_cents), 0)
                FROM aft_work_order
                WHERE tenant_id = ? AND service_advisor_id = ? AND status IN ('SETTLED', 'CLOSED')
                  AND COALESCE(closed_at, settled_at) >= ? AND COALESCE(closed_at, settled_at) < ?
                """, Long.class, query.tenantId(), query.userId(),
                query.periodStart().atStartOfDay(), query.periodEnd().plusDays(1).atStartOfDay());
        Long rework = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM aft_work_order
                WHERE tenant_id = ? AND service_advisor_id = ? AND status IN ('SETTLED', 'CLOSED')
                  AND orig_wo_id IS NOT NULL
                  AND COALESCE(closed_at, settled_at) >= ? AND COALESCE(closed_at, settled_at) < ?
                """, Long.class, query.tenantId(), query.userId(),
                query.periodStart().atStartOfDay(), query.periodEnd().plusDays(1).atStartOfDay());
        long count = completed == null ? 0L : completed;
        long totalRevenue = revenue == null ? 0L : revenue;
        long reworkCount = rework == null ? 0L : rework;
        BigDecimal reworkRate = count == 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf(reworkCount).multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP);
        List<MetricValue> values = new ArrayList<>();
        for (MetricCode code : codes) {
            if (!SUPPORTED.contains(code)) {
                continue;
            }
            values.add(switch (code) {
                case AFTERSALES_COMPLETED_COUNT -> new MetricValue(code, BigDecimal.valueOf(count), "台",
                        String.valueOf(count), "维保完工口径");
                case AFTERSALES_SETTLED_REVENUE -> new MetricValue(code, BigDecimal.valueOf(totalRevenue), "分",
                        String.valueOf(totalRevenue), "已结算工单产值");
                case AFTERSALES_REWORK_RATE -> new MetricValue(code, reworkRate, "%",
                        reworkRate.toPlainString(), "返修工单占比");
                default -> null;
            });
        }
        return values.stream().filter(java.util.Objects::nonNull).toList();
    }
}
