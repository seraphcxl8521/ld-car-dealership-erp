package com.ld.cardealer.analytics.application;

import com.ld.cardealer.analytics.api.AnalyticsModels;
import com.ld.cardealer.analytics.infrastructure.query.AnalyticsQueryExecutor;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class AnalyticsQueryService {

    public record AnalyticsQuerySpec(String domain, List<String> metricCodes, String timeCaliber,
                                     String marginCaliber, String groupBy, Map<String, Object> filters,
                                     Boolean consolidated) {
    }

    public record AnalyticsQueryResult(String domain, String timeCaliber, String marginCaliber,
                                       List<String> metricCodes, List<Map<String, Object>> metrics,
                                       List<Map<String, Object>> rows, List<String> columns) {
    }

    private static final Set<String> DOMAINS = Set.of("OPERATING", "FINANCE", "AFTERSALES", "CRM");
    private static final Set<String> OPERATING_METRICS = Set.of(
            "DELIVERY_COUNT", "DELIVERY_REVENUE", "VEHICLE_REVENUE", "DERIVATIVE_REVENUE",
            "FINANCE_COUNT", "AVG_DELIVERY_CYCLE_DAYS", "FINANCE_PENETRATION",
            "DERIVATIVE_PER_UNIT", "NEW_ORDER_COUNT", "NEW_ORDER_AMOUNT", "INVENTORY_TOTAL",
            "IN_STOCK_COUNT", "SALES_LOCKED_COUNT", "DAMAGED_LOCKED_COUNT", "AGE_OVER_60_COUNT",
            "AGE_OVER_90_COUNT", "LOCK_TIMEOUT_RISK", "DIO_DAYS", "STOCK_SALES_RATIO",
            "INVENTORY_CAPITAL_CENTS", "NEW_CUSTOMER_COUNT", "DEAL_CUSTOMER_COUNT",
            "AVG_DEAL_AMOUNT", "MULTI_VEHICLE_COUNT", "MULTI_VEHICLE_RATE",
            "AFTERSALES_VISIT_COUNT", "AFTERSALES_NET_REVENUE", "AFTERSALES_AVG_REVENUE",
            "AFTERSALES_LABOR_REVENUE", "AFTERSALES_PART_REVENUE", "AFTERSALES_LABOR_RATIO",
            "AFTERSALES_PART_RATIO", "AFTERSALES_REWORK_RATE", "AFTERSALES_REVERSAL_COUNT",
            "AFTERSALES_REVERSAL_REFUND", "AFTERSALES_REVERSAL_SUPPLEMENT",
            "AFTERSALES_PART_DIO_DAYS", "AFTERSALES_SLOW_MOVING_SKU_COUNT",
            "AFTERSALES_SLOW_MOVING_RATIO", "AFTERSALES_LOW_STOCK_COUNT",
            "AFTERSALES_FIFO_COST", "AFTERSALES_DIRECT_MARGIN", "AFTERSALES_PART_MARGIN_RATE",
            "AFTERSALES_PART_STOCK_COST", "AFTERSALES_SLOW_MOVING_COST",
            "CRM_LEAD_COUNT", "CRM_FOLLOWING_COUNT", "CRM_VISITED_COUNT", "CRM_ORDERED_COUNT",
            "CRM_LOST_COUNT", "CRM_VISIT_RATE", "CRM_ORDER_RATE", "CRM_LOST_RATE",
            "CRM_AD_SPEND_CENTS", "CRM_DEAL_REVENUE_CENTS", "CRM_DEAL_GROSS_MARGIN",
            "CRM_CHANNEL_ROI", "CRM_CARE_DUE_COUNT", "CRM_CARE_FULFILLMENT_RATE",
            "CRM_CARE_OVERDUE_RATE", "CRM_CARE_APPT_ARRIVAL_RATE");
    private static final Set<String> FINANCE_METRICS = Set.of(
            "DELIVERY_REVENUE", "GROSS_MARGIN_CENTS", "GROSS_MARGIN_RATE", "SNAPSHOT_GROSS_MARGIN",
            "DYNAMIC_GROSS_MARGIN", "REBATE_CONTRIBUTION", "AVG_UNIT_MARGIN", "NEGATIVE_MARGIN_COUNT",
            "LOW_MARGIN_COUNT", "RECEIVED_CENTS", "PAID_CENTS", "NET_CASHFLOW_CENTS",
            "PENDING_REVIEW_COUNT", "PENDING_REVIEW_CENTS", "PENDING_OVERDUE_24H_COUNT",
            "PENDING_OVERDUE_24H_CENTS", "REFUND_CENTS", "REFUND_RATE", "PENALTY_RETAINED_CENTS",
            "RECEIVABLE_OUTSTANDING", "SPECIAL_DELIVERY_COUNT", "SPECIAL_DELIVERY_OUTSTANDING",
            "SPECIAL_DELIVERY_LOAN_OUTSTANDING", "CERT_DEFERRED_COUNT", "CERT_DEFERRED_MAX_DAYS");
    private static final Set<String> GROUP_BY = Set.of("NONE", "STORE", "BRAND", "SPU", "SKU", "MONTH");
    private static final Set<String> ALLOWED_FILTER_KEYS = Set.of("period", "startDate", "endDate",
            "storeId", "brandId", "spuId", "skuId", "salesConsultantId");

    private final AnalyticsSupport support;
    private final OperatingAnalyticsService operatingService;
    private final FinanceAnalyticsService financeService;
    private final AnalyticsQueryExecutor query;
    private final AuditService auditService;

    public AnalyticsQueryService(AnalyticsSupport support, OperatingAnalyticsService operatingService,
                                 FinanceAnalyticsService financeService, AnalyticsQueryExecutor query,
                                 AuditService auditService) {
        this.support = support;
        this.operatingService = operatingService;
        this.financeService = financeService;
        this.query = query;
        this.auditService = auditService;
    }

    public AnalyticsQueryResult query(AnalyticsQuerySpec spec) {
        if (spec == null) {
            throw BizException.badRequest("Analytics query spec is required");
        }
        String domain = spec.domain() == null ? "" : spec.domain().trim().toUpperCase();
        if (!DOMAINS.contains(domain)) {
            throw BizException.badRequest("Unsupported analytics domain: " + spec.domain());
        }
        TenantContext.CurrentUser current;
        if (domain.equals("AFTERSALES")) {
            current = support.requireAftersalesViewer();
        } else if (domain.equals("FINANCE")) {
            current = support.requireFinanceViewerWithReturn();
        } else {
            current = support.requireAnalyticsViewer();
        }
        if (domain.equals("CRM") && support.isSalesConsultantOnly(current)
                && spec.metricCodes() != null && spec.metricCodes().stream()
                .filter(code -> code != null)
                .map(code -> code.trim().toUpperCase())
                .anyMatch(code -> List.of("CRM_AD_SPEND_CENTS", "CRM_DEAL_REVENUE_CENTS",
                        "CRM_DEAL_GROSS_MARGIN", "CRM_CHANNEL_ROI", "CRM_CARE_DUE_COUNT",
                        "CRM_CARE_FULFILLMENT_RATE", "CRM_CARE_OVERDUE_RATE",
                        "CRM_CARE_APPT_ARRIVAL_RATE").contains(code))) {
            throw BizException.forbidden("Sales consultants can only query their own lead funnel");
        }
        if (spec.metricCodes() == null || spec.metricCodes().isEmpty()) {
            throw BizException.badRequest("metricCodes is required");
        }
        Set<String> allowed = domain.equals("FINANCE") ? FINANCE_METRICS : OPERATING_METRICS;
        List<String> metricCodes = new ArrayList<>();
        for (String code : spec.metricCodes()) {
            String normalized = code == null ? "" : code.trim().toUpperCase();
            if (!allowed.contains(normalized)) {
                throw BizException.badRequest("Metric is not in the analytics whitelist: " + code);
            }
            metricCodes.add(normalized);
        }
        String groupBy = spec.groupBy() == null || spec.groupBy().isBlank()
                ? "NONE" : spec.groupBy().trim().toUpperCase();
        if (!GROUP_BY.contains(groupBy)) {
            throw BizException.badRequest("groupBy is not in the analytics whitelist: " + spec.groupBy());
        }
        if (groupBy.equals("SKU") && domain.equals("FINANCE")) {
            throw BizException.badRequest("groupBy=SKU is not supported for finance analytics");
        }
        Map<String, Object> rawFilters = spec.filters() == null ? Map.of() : spec.filters();
        for (String key : rawFilters.keySet()) {
            if (!ALLOWED_FILTER_KEYS.contains(key)) {
                throw BizException.badRequest("Filter is not allowed in the analytics contract: " + key);
            }
        }
        String timeCaliber = domain.equals("AFTERSALES") || domain.equals("CRM")
                ? (spec.timeCaliber() == null || spec.timeCaliber().isBlank()
                ? "SETTLEMENT" : spec.timeCaliber().trim().toUpperCase())
                : support.normalizedTimeCaliber(spec.timeCaliber());
        String marginCaliber = support.normalizedMarginCaliber(spec.marginCaliber());
        if ((domain.equals("AFTERSALES") || domain.equals("CRM"))
                && !List.of("SETTLEMENT", "DELIVERY").contains(timeCaliber)) {
            throw BizException.badRequest("timeCaliber is not supported for " + domain);
        }
        AnalyticsModels.AnalyticsFilter filter = new AnalyticsModels.AnalyticsFilter(
                stringFilter(rawFilters, "period"),
                stringFilter(rawFilters, "startDate"),
                stringFilter(rawFilters, "endDate"),
                longFilter(rawFilters, "storeId"),
                longFilter(rawFilters, "brandId"),
                longFilter(rawFilters, "spuId"),
                longFilter(rawFilters, "skuId"),
                timeCaliber,
                marginCaliber,
                Boolean.TRUE.equals(spec.consolidated()),
                longFilter(rawFilters, "salesConsultantId"));
        List<Map<String, Object>> allMetrics = new ArrayList<>();
        List<Map<String, Object>> rows = new ArrayList<>();
        if (domain.equals("OPERATING")) {
            boolean aftersalesMetric = metricCodes.stream().anyMatch(code -> code.startsWith("AFTERSALES_"));
            boolean crmMetric = metricCodes.stream().anyMatch(code -> code.startsWith("CRM_"));
            boolean inventoryMetric = metricCodes.stream().anyMatch(code -> code.startsWith("INVENTORY")
                    || code.contains("STOCK") || code.contains("DAMAGED") || code.contains("AGE_OVER")
                    || code.contains("LOCK_TIMEOUT") || code.equals("DIO_DAYS"));
            boolean customerMetric = metricCodes.stream().anyMatch(code -> code.contains("CUSTOMER")
                    || code.contains("MULTI_VEHICLE") || code.equals("AVG_DEAL_AMOUNT"));
            if (aftersalesMetric) {
                AnalyticsModels.OperatingAftersalesResponse aftersales = operatingService.aftersales(filter);
                aftersales.metrics().forEach(metric -> allMetrics.add(toMetricMap(metric)));
                rows.addAll(groupRows(aftersales.workOrders(), groupBy, null, null, null));
            } else if (crmMetric) {
                AnalyticsModels.OperatingCrmResponse crm = operatingService.crm(filter);
                crm.metrics().forEach(metric -> allMetrics.add(toMetricMap(metric)));
                rows.addAll(groupRows(crm.leads(), groupBy, "channelName", null, null));
            } else if (inventoryMetric) {
                AnalyticsModels.OperatingInventoryResponse inventory = operatingService.inventory(filter);
                inventory.metrics().forEach(metric -> allMetrics.add(toMetricMap(metric)));
                rows.addAll(groupRows(inventory.vehicles(), groupBy, "brandName", "spuName", "skuName"));
            } else if (customerMetric) {
                AnalyticsModels.OperatingCustomersResponse customers = operatingService.customers(filter);
                customers.metrics().forEach(metric -> allMetrics.add(toMetricMap(metric)));
                rows.addAll(groupRows(customers.customers(), groupBy, "customerName", null, null));
            } else {
                AnalyticsModels.OperatingOrdersResponse orders = operatingService.orders(filter);
                orders.metrics().forEach(metric -> allMetrics.add(toMetricMap(metric)));
                rows.addAll(groupRows(orders.orders(), groupBy, "brandName", "spuName", "skuName"));
            }
        } else if (domain.equals("AFTERSALES")) {
            AnalyticsModels.OperatingAftersalesResponse aftersales = operatingService.aftersales(filter);
            aftersales.metrics().forEach(metric -> allMetrics.add(toMetricMap(metric)));
            rows.addAll(groupRows(aftersales.workOrders(), groupBy, null, null, null));
        } else if (domain.equals("CRM")) {
            AnalyticsModels.OperatingCrmResponse crm = operatingService.crm(filter);
            crm.metrics().forEach(metric -> allMetrics.add(toMetricMap(metric)));
            rows.addAll(groupRows(crm.leads(), groupBy, "channelName", null, null));
        } else {
            AnalyticsModels.FinanceProfitResponse profit = financeService.profit(filter);
            List<Map<String, Object>> financeMetrics = new ArrayList<>();
            profit.metrics().forEach(metric -> financeMetrics.add(toMetricMap(metric)));
            AnalyticsModels.FinanceCashflowResponse cashflow = financeService.cashflow(filter);
            cashflow.metrics().forEach(metric -> financeMetrics.add(toMetricMap(metric)));
            AnalyticsModels.FinanceRiskResponse risk = financeService.risk(filter);
            risk.metrics().forEach(metric -> financeMetrics.add(toMetricMap(metric)));
            allMetrics.addAll(financeMetrics);
            rows.addAll(groupRows(profit.vehicles(), groupBy, "brandName", "spuName", "skuName"));
        }
        List<Map<String, Object>> selectedMetrics = new ArrayList<>();
        for (String code : metricCodes) {
            Map<String, Object> match = allMetrics.stream()
                    .filter(metric -> code.equals(metric.get("code"))).findFirst().orElse(null);
            if (match == null) {
                throw BizException.badRequest("Metric is not available for the requested query: " + code);
            }
            selectedMetrics.add(match);
        }
        List<String> columns = new ArrayList<>();
        if (!rows.isEmpty()) {
            columns.addAll(rows.getFirst().keySet());
        }
        TenantContext.CurrentUser after = TenantContext.require();
        String metricSummary = String.join(",", metricCodes);
        auditService.record("SENSITIVE_READ", "ANALYTICS_QUERY", "ANALYTICS_QUERY", null,
                domain + ":" + metricSummary, null,
                "domain=" + domain + "; metrics=" + metricSummary + "; groupBy=" + groupBy
                        + "; timeCaliber=" + timeCaliber + "; marginCaliber=" + marginCaliber
                        + "; actor=" + after.actorType()
                        + (after.delegatedByUserId() == null ? "" : "; delegatedBy=" + after.delegatedByUserId()),
                "SUCCESS");
        return new AnalyticsQueryResult(domain, timeCaliber, marginCaliber, metricCodes,
                selectedMetrics, rows, columns);
    }

    private List<Map<String, Object>> groupRows(List<Map<String, Object>> rows, String groupBy,
                                                String brandKey, String spuKey, String skuKey) {
        if (!"BRAND".equals(groupBy) && !"SPU".equals(groupBy) && !"SKU".equals(groupBy)) {
            return rows.size() > 200 ? rows.subList(0, 200) : rows;
        }
        String key = "BRAND".equals(groupBy) ? brandKey : "SPU".equals(groupBy) ? spuKey : skuKey;
        if (key == null) {
            return rows.size() > 200 ? rows.subList(0, 200) : rows;
        }
        Map<String, Map<String, Object>> grouped = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            String group = String.valueOf(row.getOrDefault(key, "未分维度"));
            Map<String, Object> target = grouped.computeIfAbsent(group, k -> {
                Map<String, Object> bucket = new LinkedHashMap<>();
                bucket.put("groupKey", k);
                bucket.put("count", 0L);
                bucket.put("revenueCents", 0L);
                bucket.put("grossMarginCents", 0L);
                return bucket;
            });
            target.put("count", ((Number) target.get("count")).longValue() + 1);
            target.put("revenueCents", ((Number) target.get("revenueCents")).longValue()
                    + toLong(row.get("revenueCents")));
            target.put("grossMarginCents", ((Number) target.get("grossMarginCents")).longValue()
                    + toLong(row.get("grossMarginCents")));
        }
        return new ArrayList<>(grouped.values());
    }

    private long toLong(Object value) {
        if (value == null) {
            return 0L;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }

    private Map<String, Object> toMetricMap(AnalyticsModels.MetricValue metric) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("code", metric.code());
        map.put("label", metric.label());
        map.put("unit", metric.unit());
        map.put("cents", metric.cents());
        map.put("ratio", metric.ratio());
        map.put("count", metric.count());
        map.put("caliber", metric.caliber());
        return map;
    }

    private String stringFilter(Map<String, Object> filters, String key) {
        Object value = filters.get(key);
        return value == null ? null : String.valueOf(value);
    }

    private Long longFilter(Map<String, Object> filters, String key) {
        Object value = filters.get(key);
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException ex) {
            throw BizException.badRequest(key + " must be numeric");
        }
    }
}
