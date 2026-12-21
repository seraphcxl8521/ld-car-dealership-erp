package com.ld.cardealer.infra.port;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface PerformanceMetricProvider {

    enum MetricCode {
        SALES_DELIVERED_COUNT,
        SALES_DELIVERED_AMOUNT,
        SALES_LOAN_PENETRATION,
        AFTERSALES_COMPLETED_COUNT,
        AFTERSALES_SETTLED_REVENUE,
        AFTERSALES_REWORK_RATE,
        CRM_LEAD_CONVERSION_RATE,
        CRM_CARE_ON_TIME_RATE
    }

    record MetricQuery(long tenantId, long employeeId, Long userId, long storeId,
                       LocalDate periodStart, LocalDate periodEnd, String periodKey) {
    }

    record MetricValue(MetricCode code, BigDecimal value, String unit, String displayValue,
                       String note) {
        public static MetricValue zero(MetricCode code, String note) {
            return new MetricValue(code, BigDecimal.ZERO, unitOf(code), "0", note);
        }

        public static String unitOf(MetricCode code) {
            return switch (code) {
                case SALES_DELIVERED_COUNT, AFTERSALES_COMPLETED_COUNT -> "台";
                case SALES_DELIVERED_AMOUNT, AFTERSALES_SETTLED_REVENUE -> "分";
                case SALES_LOAN_PENETRATION, AFTERSALES_REWORK_RATE,
                     CRM_LEAD_CONVERSION_RATE, CRM_CARE_ON_TIME_RATE -> "%";
            };
        }
    }

    List<MetricCode> supportedMetrics();

    List<MetricValue> fetch(MetricQuery query, List<MetricCode> codes);
}
