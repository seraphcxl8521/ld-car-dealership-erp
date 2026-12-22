package com.ld.cardealer.crm.application;

import com.ld.cardealer.infra.port.PerformanceMetricProvider;
import com.ld.cardealer.crm.infrastructure.CrmQueryMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Service
public class CrmPerformanceMetricProvider implements PerformanceMetricProvider {

    private static final List<MetricCode> SUPPORTED = List.of(
            MetricCode.CRM_LEAD_CONVERSION_RATE,
            MetricCode.CRM_CARE_ON_TIME_RATE
    );

    private final CrmQueryMapper queryMapper;

    public CrmPerformanceMetricProvider(CrmQueryMapper queryMapper) {
        this.queryMapper = queryMapper;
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
        LocalDate start = query.periodStart();
        LocalDate end = query.periodEnd();
        Long leadTotal = queryMapper.countLeads(query.tenantId(), query.userId(),
                start.atStartOfDay(), end.plusDays(1).atStartOfDay());
        Long leadOrdered = queryMapper.countOrderedLeads(query.tenantId(), query.userId(),
                start.atStartOfDay(), end.plusDays(1).atStartOfDay());
        Long careDue = queryMapper.countCareTasks(query.tenantId(), query.userId(), start, end);
        Long careCompleted = queryMapper.countCompletedCareTasksOnTime(query.tenantId(),
                query.userId(), start, end);
        long totalLeads = leadTotal == null ? 0L : leadTotal;
        long orderedLeads = leadOrdered == null ? 0L : leadOrdered;
        long dueTasks = careDue == null ? 0L : careDue;
        long completedTasks = careCompleted == null ? 0L : careCompleted;
        BigDecimal conversion = totalLeads == 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf(orderedLeads).multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(totalLeads), 2, RoundingMode.HALF_UP);
        BigDecimal onTime = dueTasks == 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf(completedTasks).multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(dueTasks), 2, RoundingMode.HALF_UP);
        List<MetricValue> values = new ArrayList<>();
        for (MetricCode code : codes) {
            if (!SUPPORTED.contains(code)) {
                continue;
            }
            values.add(switch (code) {
                case CRM_LEAD_CONVERSION_RATE -> new MetricValue(code, conversion, "%",
                        conversion.toPlainString(), "线索成交转化率");
                case CRM_CARE_ON_TIME_RATE -> new MetricValue(code, onTime, "%",
                        onTime.toPlainString(), "关怀任务按期完成率");
                default -> null;
            });
        }
        return values.stream().filter(java.util.Objects::nonNull).toList();
    }
}
