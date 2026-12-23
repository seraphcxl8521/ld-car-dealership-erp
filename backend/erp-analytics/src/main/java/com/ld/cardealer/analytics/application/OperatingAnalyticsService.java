package com.ld.cardealer.analytics.application;

import com.ld.cardealer.analytics.api.AnalyticsModels;
import com.ld.cardealer.analytics.infrastructure.cache.AnalyticsCache;
import com.ld.cardealer.analytics.infrastructure.query.OperatingAnalyticsQueries;
import com.ld.cardealer.analytics.infrastructure.query.SqlCondition;
import com.ld.cardealer.analytics.infrastructure.readmodel.AnalyticsReadModelMapper;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class OperatingAnalyticsService {

    public record InventoryThresholds(int yellowDays, int redDays) {
    }

    private final AnalyticsSupport support;
    private final OperatingAnalyticsQueries queries;
    private final AnalyticsCache cache;
    private final AnalyticsReadModelMapper readModelMapper;

    public OperatingAnalyticsService(AnalyticsSupport support, OperatingAnalyticsQueries queries,
                                     AnalyticsCache cache, AnalyticsReadModelMapper readModelMapper) {
        this.support = support;
        this.queries = queries;
        this.cache = cache;
        this.readModelMapper = readModelMapper;
    }

    public InventoryThresholds inventoryThresholds(long tenantId) {
        return new InventoryThresholds(60, 90);
    }

    public AnalyticsModels.OperatingOrdersResponse orders(AnalyticsModels.AnalyticsFilter filter) {
        TenantContext.CurrentUser current = support.requireOrdersViewer();
        AnalyticsSupport.Scope scope = support.resolveScope(current, filter, false);
        AnalyticsSupport.DateRange range = support.resolveDateRange(filter);
        String timeCaliber = support.normalizedTimeCaliber(filter == null ? null : filter.timeCaliber());
        if ("SELF".equals(scope.type()) && !timeCaliber.equals("DELIVERY") && !timeCaliber.equals("ORDER")) {
            throw BizException.badRequest("Unsupported timeCaliber");
        }
        String brandFilter = filter == null || filter.brandId() == null ? null : String.valueOf(filter.brandId());
        String spuFilter = filter == null || filter.spuId() == null ? null : String.valueOf(filter.spuId());
        String skuFilter = filter == null || filter.skuId() == null ? null : String.valueOf(filter.skuId());
        Map<String, Object> fingerprint = new LinkedHashMap<>();
        fingerprint.put("range", range);
        fingerprint.put("timeCaliber", timeCaliber);
        fingerprint.put("scope", scope);
        fingerprint.put("brandId", brandFilter);
        fingerprint.put("spuId", spuFilter);
        fingerprint.put("skuId", skuFilter);
        return cache.getOrCompute("OPERATING_ORDERS", fingerprint,
                AnalyticsModels.OperatingOrdersResponse.class, () -> buildOrders(current, scope, range, timeCaliber,
                        brandFilter, spuFilter, skuFilter));
    }

    private AnalyticsModels.OperatingOrdersResponse buildOrders(TenantContext.CurrentUser current,
                                                                 AnalyticsSupport.Scope scope,
                                                                 AnalyticsSupport.DateRange range,
                                                                 String timeCaliber, String brandId,
                                                                 String spuId, String skuId) {
        List<AnalyticsModels.MetricValue> metrics = new ArrayList<>();
        String scopeType = support.effectiveScopeType(current);
        if ("DELIVERY".equals(timeCaliber)) {
            List<Map<String, Object>> deliveryRows = deliveryFacts(scope, range, brandId, spuId, skuId);
            long deliveryCount = deliveryRows.size();
            long totalRevenue = 0;
            long vehicleRevenue = 0;
            long derivativeRevenue = 0;
            long financeCount = 0;
            long cycleDaysSum = 0;
            long cycleCount = 0;
            for (Map<String, Object> row : deliveryRows) {
                long vehicle = support.toLong(row.get("vehicle_revenue_cents"));
                long derivative = support.toLong(row.get("derivative_revenue_cents"));
                vehicleRevenue += vehicle;
                derivativeRevenue += derivative;
                totalRevenue += vehicle + derivative;
                if ("FINANCE".equals(row.get("payment_method"))) {
                    financeCount++;
                }
                LocalDateTime createdAt = support.toDateTime(row.get("order_created_at"));
                LocalDateTime deliveredAt = support.toDateTime(row.get("delivered_at"));
                if (createdAt != null && deliveredAt != null) {
                    cycleDaysSum += Math.max(0, ChronoUnit.DAYS.between(createdAt.toLocalDate(),
                            deliveredAt.toLocalDate()));
                    cycleCount++;
                }
            }
            metrics.add(metric("DELIVERY_COUNT", "交车台数", "台", null, null, deliveryCount, "DELIVERY"));
            metrics.add(metric("DELIVERY_REVENUE", "交车成交总额", "元", totalRevenue, null, null, "DELIVERY"));
            metrics.add(metric("VEHICLE_REVENUE", "整车收入", "元", vehicleRevenue, null, null, "DELIVERY"));
            metrics.add(metric("DERIVATIVE_REVENUE", "衍生品收入", "元", derivativeRevenue, null, null, "DELIVERY"));
            metrics.add(metric("FINANCE_COUNT", "按揭交车台数", "台", null, null, financeCount, "DELIVERY"));
            metrics.add(metric("AVG_DELIVERY_CYCLE_DAYS", "平均交车周期（天）", "天", null,
                    cycleCount == 0 ? null : round(cycleDaysSum / (double) cycleCount, 2), cycleCount, "DELIVERY"));
            metrics.add(metric("FINANCE_PENETRATION", "按揭渗透率", "%", null,
                    support.ratio(financeCount, deliveryCount), null, "DELIVERY"));
            metrics.add(metric("DERIVATIVE_PER_UNIT", "衍生品单车产值", "元", null,
                    deliveryCount == 0 ? null : round(derivativeRevenue / (double) 100.0 / deliveryCount, 2),
                    null, "DELIVERY"));
        } else {
            List<Map<String, Object>> orderRows = orderFacts(scope, range, brandId, spuId, skuId);
            long orderCount = orderRows.size();
            long orderAmount = 0;
            for (Map<String, Object> row : orderRows) {
                orderAmount += support.toLong(row.get("vehicle_sale_price_cents"));
            }
            metrics.add(metric("NEW_ORDER_COUNT", "新增订单台数", "台", null, null, orderCount, "ORDER"));
            metrics.add(metric("NEW_ORDER_AMOUNT", "新增订单金额", "元", orderAmount, null, null, "ORDER"));
        }

        List<AnalyticsModels.TimeSeriesPoint> trend = new ArrayList<>();
        boolean trendFromSummary = false;
        if (!scope.isSelf() && !scope.storeIds().isEmpty() && spuId == null && skuId == null) {
            List<Map<String, Object>> dailyRows = readModelMapper.dailySalesByDate(
                    current.tenantId(), range.start().toString(), range.end().toString(), scope.storeIds());
            if (!dailyRows.isEmpty()) {
                Map<String, List<Map<String, Object>>> dailyByPeriod = new LinkedHashMap<>();
                for (Map<String, Object> row : dailyRows) {
                    LocalDate date = support.toDate(row.get("period_date"));
                    if (date != null) {
                        dailyByPeriod.computeIfAbsent(YearMonth.from(date).toString(), ignored -> new ArrayList<>())
                                .add(row);
                    }
                }
                for (YearMonth month = YearMonth.from(range.start()); !month.isAfter(YearMonth.from(range.end()));
                     month = month.plusMonths(1)) {
                    long count = 0;
                    long revenue = 0;
                    long vehicle = 0;
                    long derivative = 0;
                    for (Map<String, Object> row : dailyByPeriod.getOrDefault(month.toString(), List.of())) {
                        if ("DELIVERY".equals(timeCaliber)) {
                            count += support.toLong(row.get("delivery_count"));
                            revenue += support.toLong(row.get("delivery_revenue_cents"));
                            vehicle += support.toLong(row.get("vehicle_revenue_cents"));
                            derivative += support.toLong(row.get("derivative_revenue_cents"));
                        } else {
                            count += support.toLong(row.get("new_order_count"));
                            revenue += support.toLong(row.get("new_order_amount_cents"));
                            vehicle += support.toLong(row.get("new_order_amount_cents"));
                        }
                    }
                    trend.add(new AnalyticsModels.TimeSeriesPoint(month.toString(), count, revenue,
                            vehicle, derivative, null, null));
                }
                trendFromSummary = true;
            }
        }
        if (!trendFromSummary) {
            Map<String, List<Map<String, Object>>> byPeriod = new LinkedHashMap<>();
            if ("DELIVERY".equals(timeCaliber)) {
                for (Map<String, Object> row : deliveryFacts(scope, range, brandId, spuId, skuId)) {
                    String key = YearMonth.from(support.toDateTime(row.get("delivered_at"))).toString();
                    byPeriod.computeIfAbsent(key, ignored -> new ArrayList<>()).add(row);
                }
            } else {
                for (Map<String, Object> row : orderFacts(scope, range, brandId, spuId, skuId)) {
                    String key = YearMonth.from(support.toDateTime(row.get("created_at"))).toString();
                    byPeriod.computeIfAbsent(key, ignored -> new ArrayList<>()).add(row);
                }
            }
            for (YearMonth month = YearMonth.from(range.start()); !month.isAfter(YearMonth.from(range.end()));
                 month = month.plusMonths(1)) {
                List<Map<String, Object>> rows = byPeriod.getOrDefault(month.toString(), List.of());
                long revenue = 0;
                long vehicle = 0;
                long derivative = 0;
                for (Map<String, Object> row : rows) {
                    if ("DELIVERY".equals(timeCaliber)) {
                        vehicle += support.toLong(row.get("vehicle_revenue_cents"));
                        derivative += support.toLong(row.get("derivative_revenue_cents"));
                    } else {
                        vehicle += support.toLong(row.get("vehicle_sale_price_cents"));
                    }
                }
                revenue = vehicle + derivative;
                trend.add(new AnalyticsModels.TimeSeriesPoint(month.toString(), rows.size(), revenue,
                        vehicle, derivative, null, null));
            }
        }

        List<Map<String, Object>> funnel = buildFunnel(scope, range, brandId, spuId, skuId);
        List<Map<String, Object>> brandRanking = buildOrderBrandRanking(scope, range, timeCaliber, brandId);
        List<Map<String, Object>> storeRanking = buildOrderStoreRanking(current, scope, range, timeCaliber);
        List<Map<String, Object>> orders = "DELIVERY".equals(timeCaliber)
                ? deliveryDrillRows(current, scope, range, brandId, spuId, skuId)
                : orderDrillRows(current, scope, range, brandId, spuId, skuId);
        return new AnalyticsModels.OperatingOrdersResponse(timeCaliber, scopeType, metrics, trend,
                funnel, brandRanking, storeRanking, orders, support.allowedOperatingTabs(current));
    }

    public AnalyticsModels.OperatingInventoryResponse inventory(AnalyticsModels.AnalyticsFilter filter) {
        TenantContext.CurrentUser current = support.requireAnalyticsViewer();
        support.requireInventoryViewer(current);
        AnalyticsSupport.Scope scope = support.resolveScope(current, filter, false);
        AnalyticsSupport.DateRange range = support.resolveDateRange(filter);
        Map<String, Object> fingerprint = new LinkedHashMap<>();
        fingerprint.put("range", range);
        fingerprint.put("scope", scope);
        fingerprint.put("cost", support.costFlag(current));
        fingerprint.put("brandId", filter == null ? null : filter.brandId());
        fingerprint.put("spuId", filter == null ? null : filter.spuId());
        fingerprint.put("skuId", filter == null ? null : filter.skuId());
        return cache.getOrCompute("OPERATING_INVENTORY", fingerprint,
                AnalyticsModels.OperatingInventoryResponse.class,
                () -> buildInventory(current, scope, range, filter));
    }

    public AnalyticsModels.OperatingCustomersResponse customers(AnalyticsModels.AnalyticsFilter filter) {
        TenantContext.CurrentUser current = support.requireOrdersViewer();
        AnalyticsSupport.Scope scope = support.resolveScope(current, filter, false);
        AnalyticsSupport.DateRange range = support.resolveDateRange(filter);
        Map<String, Object> fingerprint = new LinkedHashMap<>();
        fingerprint.put("range", range);
        fingerprint.put("scope", scope);
        fingerprint.put("cost", support.costFlag(current));
        fingerprint.put("salesConsultantId", filter == null ? null : filter.salesConsultantId());
        return cache.getOrCompute("OPERATING_CUSTOMERS", fingerprint,
                AnalyticsModels.OperatingCustomersResponse.class,
                () -> buildCustomers(current, scope, range, filter));
    }

    public AnalyticsModels.OperatingAftersalesResponse aftersales(AnalyticsModels.AnalyticsFilter filter) {
        TenantContext.CurrentUser current = support.requireAftersalesViewer();
        AnalyticsSupport.Scope scope = support.resolveScope(current, filter, false);
        AnalyticsSupport.DateRange range = support.resolveDateRange(filter);
        Map<String, Object> fingerprint = new LinkedHashMap<>();
        fingerprint.put("range", range);
        fingerprint.put("scope", scope);
        fingerprint.put("cost", support.costFlag(current));
        fingerprint.put("partCost", support.canViewAftersalesCost(current));
        return cache.getOrCompute("OPERATING_AFTERSALES", fingerprint,
                AnalyticsModels.OperatingAftersalesResponse.class,
                () -> buildAftersales(current, scope, range));
    }

    public AnalyticsModels.OperatingCrmResponse crm(AnalyticsModels.AnalyticsFilter filter) {
        TenantContext.CurrentUser current = support.requireCrmViewer();
        AnalyticsSupport.Scope scope = support.resolveScope(current, filter, false);
        AnalyticsSupport.DateRange range = support.resolveDateRange(filter);
        Map<String, Object> fingerprint = new LinkedHashMap<>();
        fingerprint.put("range", range);
        fingerprint.put("scope", scope);
        fingerprint.put("cost", support.costFlag(current));
        fingerprint.put("partCost", current.canViewPartCost());
        fingerprint.put("salesConsultantId", filter == null ? null : filter.salesConsultantId());
        return cache.getOrCompute("OPERATING_CRM", fingerprint,
                AnalyticsModels.OperatingCrmResponse.class,
                () -> buildCrm(current, scope, range, filter));
    }

    public AnalyticsModels.DrilldownResponse drilldown(String drillType, AnalyticsModels.AnalyticsFilter filter) {
        if (drillType == null || drillType.isBlank()) {
            throw BizException.badRequest("drillType is required");
        }
        String type = drillType.trim().toUpperCase();
        TenantContext.CurrentUser current;
        if (type.startsWith("AFTERSALES_")) {
            current = support.requireAftersalesViewer();
        } else if (type.startsWith("CRM_")) {
            current = support.requireCrmViewer();
        } else if (type.contains("INVENTORY") || type.contains("OVER_AGE") || type.contains("DAMAGE")
                || type.contains("LOCK")) {
            current = support.requireInventoryViewerWithReturn();
        } else {
            current = support.requireOrdersViewer();
        }
        if (type.contains("INVENTORY") || type.contains("OVER_AGE") || type.contains("DAMAGE")
                || type.contains("LOCK")) {
            support.requireInventoryViewer(current);
        }
        boolean aftersalesType = type.startsWith("AFTERSALES_");
        boolean crmType = type.startsWith("CRM_");
        AnalyticsSupport.Scope scope = support.resolveScope(current, filter, false);
        AnalyticsSupport.DateRange range = support.resolveDateRange(filter);
        String timeCaliber = support.normalizedTimeCaliber(filter == null ? null : filter.timeCaliber());
        String marginCaliber = support.normalizedMarginCaliber(filter == null ? null : filter.marginCaliber());
        List<Map<String, Object>> rows;
        if ("AFTERSALES_WORK_ORDERS".equals(type)) {
            rows = aftersalesDrillRows(current, scope, range, "WORK_ORDERS");
        } else if ("AFTERSALES_REWORK".equals(type)) {
            rows = aftersalesDrillRows(current, scope, range, "REWORK");
        } else if ("AFTERSALES_SLOW_PARTS".equals(type)) {
            rows = slowMovingPartRows(current, scope);
        } else if ("AFTERSALES_LOW_STOCK".equals(type)) {
            rows = lowStockPartRows(current, scope);
        } else if ("CRM_LEADS".equals(type)) {
            rows = crmLeadRows(current, scope, range, filter);
        } else if ("CRM_OVERDUE_CARE".equals(type)) {
            rows = crmOverdueCareRows(current, scope, range);
        } else if ("CRM_CROSS_STORE_RETENTION".equals(type)) {
            support.requireAftersalesViewer();
            rows = retentionVehicleRows(current, scope, "CROSS_STORE");
        } else if ("CRM_DORMANT_VEHICLES".equals(type)) {
            support.requireAftersalesViewer();
            rows = retentionVehicleRows(current, scope, "DORMANT");
        } else if ("DELIVERY_ORDERS".equals(type) || "ORDER".equals(type)) {
            rows = deliveryDrillRows(current, scope, range, null, null, null);
        } else if ("NEW_ORDERS".equals(type)) {
            rows = orderDrillRows(current, scope, range, null, null, null);
        } else if (type.contains("INVENTORY") || type.contains("OVER_AGE")
                || type.contains("DAMAGE") || type.contains("LOCK")) {
            rows = inventoryVehicleRows(current, scope, range, filter, type);
        } else {
            rows = deliveryDrillRows(current, scope, range, null, null, null);
        }
        if (crmType && support.isSalesConsultantOnly(current) && !"CRM_LEADS".equals(type)) {
            throw BizException.forbidden("Sales consultants can only drill down their own leads");
        }
        return new AnalyticsModels.DrilldownResponse(type, timeCaliber, marginCaliber, rows.size(), rows);
    }

    private List<Map<String, Object>> buildFunnel(AnalyticsSupport.Scope scope, AnalyticsSupport.DateRange range,
                                                   String brandId, String spuId, String skuId) {
        SqlCondition scopeCondition = scope.isSelf()
                ? support.selfCondition(scope, "s.sales_consultant_id")
                : support.storeCondition(scope, "s.store_id");
        Map<String, Long> counts = new LinkedHashMap<>();
        Map<String, Long> amounts = new LinkedHashMap<>();
        for (Map<String, Object> row : queries.funnel(currentTenant(), range.startAt(), range.endExclusive(),
                scopeCondition, parseId(brandId), parseId(spuId), parseId(skuId))) {
            counts.put(String.valueOf(row.get("status")), support.toLong(row.get("cnt")));
            amounts.put(String.valueOf(row.get("status")), support.toLong(row.get("amount_cents")));
        }
        List<String> stages = List.of("DRAFT", "SIGNED", "DEPOSIT_PAID", "FULL_PAID",
                "DELIVERY_APPROVED", "DELIVERED");
        long stageBase = 0;
        for (String status : stages) {
            stageBase += counts.getOrDefault(status, 0L);
        }
        List<Map<String, Object>> funnel = new ArrayList<>();
        long previous = 0;
        long first = 0;
        for (String status : stages) {
            long count = counts.getOrDefault(status, 0L);
            if (first == 0 && count > 0) {
                first = count;
            }
            if (status.equals("DELIVERED")) {
                count = counts.getOrDefault("DELIVERED", 0L);
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("status", status);
            row.put("count", count);
            row.put("amountCents", amounts.getOrDefault(status, 0L));
            row.put("stageConversion", support.ratio(count, first));
            funnel.add(row);
        }
        Map<String, Object> lost = new LinkedHashMap<>();
        lost.put("status", "LOST");
        lost.put("count", counts.getOrDefault("REFUNDING", 0L) + counts.getOrDefault("CANCELLED", 0L));
        lost.put("amountCents", amounts.getOrDefault("REFUNDING", 0L) + amounts.getOrDefault("CANCELLED", 0L));
        lost.put("stageConversion", support.ratio(support.toLong(lost.get("count")).longValue(),
                counts.values().stream().mapToLong(Long::longValue).sum()));
        funnel.add(lost);
        return funnel;
    }

    private List<Map<String, Object>> buildOrderBrandRanking(AnalyticsSupport.Scope scope,
                                                              AnalyticsSupport.DateRange range,
                                                              String timeCaliber, String brandId) {
        SqlCondition scopeCondition = scope.isSelf()
                ? support.selfCondition(scope, "s.sales_consultant_id")
                : support.storeCondition(scope, "s.store_id");
        Long parsedBrandId = parseId(brandId);
        if ("DELIVERY".equals(timeCaliber)) {
            return queries.brandRankingDelivery(currentTenant(), range.startAt(), range.endExclusive(),
                    scopeCondition, parsedBrandId);
        }
        return queries.brandRankingOrder(currentTenant(), range.startAt(), range.endExclusive(),
                scopeCondition, parsedBrandId);
    }

    private List<Map<String, Object>> buildOrderStoreRanking(TenantContext.CurrentUser current,
                                                              AnalyticsSupport.Scope scope,
                                                              AnalyticsSupport.DateRange range,
                                                              String timeCaliber) {
        if (scope.isSelf() || "STORE".equals(scope.type())) {
            return List.of();
        }
        SqlCondition storeFilter = support.storeCondition(scope, "s.store_id");
        List<Map<String, Object>> rows;
        if ("DELIVERY".equals(timeCaliber)) {
            rows = queries.storeRankingDelivery(current.tenantId(), range.startAt(), range.endExclusive(),
                    storeFilter);
        } else {
            rows = queries.storeRankingOrder(current.tenantId(), range.startAt(), range.endExclusive(),
                    storeFilter);
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> mapped = new LinkedHashMap<>();
            mapped.put("storeId", row.get("store_id"));
            mapped.put("storeName", row.get("store_name"));
            mapped.put("count", support.toLong(row.get("cnt")));
            mapped.put("revenueCents", support.toLong(row.get("revenue_cents")));
            result.add(mapped);
        }
        return result;
    }

    private List<Map<String, Object>> deliveryFacts(AnalyticsSupport.Scope scope, AnalyticsSupport.DateRange range,
                                                     String brandId, String spuId, String skuId) {
        SqlCondition scopeCondition = scope.isSelf()
                ? support.selfCondition(scope, "s.sales_consultant_id")
                : support.storeCondition(scope, "d.store_id");
        return queries.deliveryFacts(currentTenant(), range.startAt(), range.endExclusive(), scopeCondition,
                parseId(brandId), parseId(spuId), parseId(skuId));
    }

    private List<Map<String, Object>> orderFacts(AnalyticsSupport.Scope scope, AnalyticsSupport.DateRange range,
                                                  String brandId, String spuId, String skuId) {
        SqlCondition scopeCondition = scope.isSelf()
                ? support.selfCondition(scope, "s.sales_consultant_id")
                : support.storeCondition(scope, "s.store_id");
        return queries.orderFacts(currentTenant(), range.startAt(), range.endExclusive(), scopeCondition,
                parseId(brandId), parseId(spuId), parseId(skuId));
    }

    private long currentTenant() {
        return TenantContext.tenantId();
    }

    private Long parseId(String value) {
        return value == null ? null : Long.parseLong(value);
    }

    private AnalyticsModels.MetricValue metric(String code, String label, String unit, Long cents,
                                               Double ratio, Long count, String caliber) {
        return new AnalyticsModels.MetricValue(code, label, unit, cents, ratio, count, caliber);
    }

    private List<Map<String, Object>> deliveryDrillRows(TenantContext.CurrentUser current,
                                                        AnalyticsSupport.Scope scope,
                                                        AnalyticsSupport.DateRange range,
                                                        String brandId, String spuId, String skuId) {
        List<Map<String, Object>> rows = new ArrayList<>();
        boolean costVisible = current.canViewVehicleCost();
        for (Map<String, Object> fact : deliveryFacts(scope, range, brandId, spuId, skuId)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("orderId", fact.get("order_id"));
            row.put("orderNo", fact.get("order_no"));
            row.put("vin", fact.get("vin"));
            row.put("storeId", fact.get("store_id"));
            row.put("customerId", fact.get("customer_id"));
            row.put("salesConsultantId", fact.get("sales_consultant_id"));
            row.put("brandName", fact.get("brand_name"));
            row.put("spuName", fact.get("spu_name"));
            row.put("skuName", fact.get("sku_name"));
            row.put("paymentMethod", fact.get("payment_method"));
            row.put("orderMode", fact.get("order_mode"));
            row.put("deliveredAt", fact.get("delivered_at"));
            row.put("accountingPeriod", fact.get("accounting_period"));
            row.put("deliveryApprovalId", fact.get("delivery_approval_id"));
            row.put("certificateHandedOver", fact.get("certificate_handed_over"));
            row.put("vehicleRevenueCents", support.toLong(fact.get("vehicle_sale_price_cents")));
            row.put("derivativeRevenueCents", support.toLong(fact.get("derivative_revenue_cents")));
            row.put("revenueCents", support.toLong(fact.get("vehicle_sale_price_cents"))
                    + support.toLong(fact.get("derivative_revenue_cents")));
            if (costVisible) {
                String deliveryPeriod = String.valueOf(fact.get("accounting_period"));
                if ("null".equals(deliveryPeriod) || deliveryPeriod.isBlank()) {
                    LocalDateTime deliveredAt = support.toDateTime(fact.get("delivered_at"));
                    deliveryPeriod = YearMonth.from(deliveredAt == null ? LocalDateTime.now() : deliveredAt).toString();
                }
                appendVehicleMargin(row, current.tenantId(), support.toLong(fact.get("vehicle_unit_id")),
                        deliveryPeriod, "SNAPSHOT");
            }
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> orderDrillRows(TenantContext.CurrentUser current,
                                                     AnalyticsSupport.Scope scope,
                                                     AnalyticsSupport.DateRange range,
                                                     String brandId, String spuId, String skuId) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> fact : orderFacts(scope, range, brandId, spuId, skuId)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("orderId", fact.get("id"));
            row.put("orderNo", fact.get("order_no"));
            row.put("vin", fact.get("vin"));
            row.put("storeId", fact.get("store_id"));
            row.put("customerId", fact.get("customer_id"));
            row.put("salesConsultantId", fact.get("sales_consultant_id"));
            row.put("brandName", fact.get("brand_name"));
            row.put("spuName", fact.get("spu_name"));
            row.put("skuName", fact.get("sku_name"));
            row.put("status", fact.get("status"));
            row.put("orderMode", fact.get("order_mode"));
            row.put("paymentMethod", fact.get("payment_method"));
            row.put("createdAt", fact.get("created_at"));
            row.put("deliveredAt", fact.get("delivered_at"));
            row.put("revenueCents", support.toLong(fact.get("vehicle_sale_price_cents")));
            rows.add(row);
        }
        return rows;
    }

    private AnalyticsModels.OperatingInventoryResponse buildInventory(TenantContext.CurrentUser current,
                                                                       AnalyticsSupport.Scope scope,
                                                                       AnalyticsSupport.DateRange range,
                                                                       AnalyticsModels.AnalyticsFilter filter) {
        boolean costVisible = current.canViewVehicleCost();
        List<Map<String, Object>> vehicles = inventoryVehicleRows(current, scope, range, filter, "INVENTORY");
        long total = vehicles.size();
        long inTransit = 0;
        long inStock = 0;
        long salesLocked = 0;
        long transferLocked = 0;
        long pdiPassed = 0;
        long damaged = 0;
        long age030 = 0;
        long age3160 = 0;
        long age6190 = 0;
        long age90Plus = 0;
        long certInStore = 0;
        long certPledged = 0;
        long certNotArrived = 0;
        long certRedeemed = 0;
        long timeoutLocks = 0;
        long purchaseTotal = 0;
        LocalDate statDate = LocalDate.now();
        for (Map<String, Object> vehicle : vehicles) {
            String status = String.valueOf(vehicle.get("status"));
            switch (status) {
                case "IN_TRANSIT" -> inTransit++;
                case "IN_STOCK" -> inStock++;
                case "SALES_LOCKED" -> salesLocked++;
                case "TRANSFER_LOCKED" -> transferLocked++;
                case "PDI_PASSED" -> pdiPassed++;
                default -> {
                }
            }
            if ("DAMAGED_LOCKED".equals(vehicle.get("damageStatus"))) {
                damaged++;
            }
            long age = support.toLong(vehicle.get("ageDays"));
            if (age <= 30) {
                age030++;
            } else if (age <= 60) {
                age3160++;
            } else if (age <= 90) {
                age6190++;
            } else {
                age90Plus++;
            }
            String cert = String.valueOf(vehicle.get("certStatus"));
            switch (cert) {
                case "IN_STORE" -> certInStore++;
                case "PLEDGED" -> certPledged++;
                case "NOT_ARRIVED" -> certNotArrived++;
                case "REDEEMED" -> certRedeemed++;
                default -> {
                }
            }
            LocalDateTime lockExpireAt = support.toDateTime(vehicle.get("lockExpireAt"));
            if (lockExpireAt != null && lockExpireAt.isBefore(LocalDateTime.now())) {
                timeoutLocks++;
            }
            purchaseTotal += support.toLong(vehicle.get("purchasePriceCents"));
        }
        List<AnalyticsModels.MetricValue> metrics = new ArrayList<>();
        metrics.add(metric("INVENTORY_TOTAL", "在库总台数", "台", null, null, total, "CURRENT"));
        metrics.add(metric("IN_STOCK_COUNT", "可售现车", "台", null, null, inStock, "CURRENT"));
        metrics.add(metric("SALES_LOCKED_COUNT", "销售锁定", "台", null, null, salesLocked, "CURRENT"));
        metrics.add(metric("DAMAGED_LOCKED_COUNT", "质损隔离", "台", null, null, damaged, "CURRENT"));
        metrics.add(metric("AGE_OVER_60_COUNT", "超60天库存", "台", null, null, age6190 + age90Plus, "CURRENT"));
        metrics.add(metric("AGE_OVER_90_COUNT", "超90天库存", "台", null, null, age90Plus, "CURRENT"));
        metrics.add(metric("LOCK_TIMEOUT_RISK", "锁车超时风险", "台", null, null, timeoutLocks, "CURRENT"));
        long deliveryCount = 0;
        SqlCondition scopeCondition = support.storeCondition(scope, "d.store_id");
        if (!scope.isSelf() && !scope.storeIds().isEmpty()) {
            Long deliveryValue = queries.countDeliveries(current.tenantId(), range.startAt(),
                    range.endExclusive(), scopeCondition);
            deliveryCount = deliveryValue == null ? 0L : deliveryValue;
        }
        Double dio = deliveryCount == 0 ? null : round((total * (double) range.days()) / deliveryCount, 2);
        metrics.add(metric("DIO_DAYS", "库存周转天数（DIO）", "天", null, dio, deliveryCount, "PERIOD"));
        Double stockSalesRatio = deliveryCount == 0 ? null : round(total / (double) deliveryCount, 2);
        metrics.add(metric("STOCK_SALES_RATIO", "库销比", "倍", null, stockSalesRatio, deliveryCount, "PERIOD"));
        if (costVisible) {
            metrics.add(metric("INVENTORY_CAPITAL_CENTS", "库存资金占用额", "元", purchaseTotal, null, null, "CURRENT"));
        }
        List<Map<String, Object>> structure = List.of(
                stageRow("IN_TRANSIT", inTransit, total),
                stageRow("IN_STOCK", inStock, total),
                stageRow("SALES_LOCKED", salesLocked, total),
                stageRow("TRANSFER_LOCKED", transferLocked, total),
                stageRow("PDI_PASSED", pdiPassed, total));
        List<Map<String, Object>> ageBuckets = List.of(
                bucketRow("0-30", age030, total, "NORMAL"),
                bucketRow("31-60", age3160, total, "NORMAL"),
                bucketRow("61-90", age6190, total, "WARNING"),
                bucketRow("90+", age90Plus, total, "DANGER"));
        List<Map<String, Object>> certDistribution = List.of(
                bucketRow("IN_STORE", certInStore, total, "NORMAL"),
                bucketRow("PLEDGED", certPledged, total, "WARNING"),
                bucketRow("NOT_ARRIVED", certNotArrived, total, "WARNING"),
                bucketRow("REDEEMED", certRedeemed, total, "NORMAL"));
        List<Map<String, Object>> brandSellThrough = buildBrandSellThrough(current, scope, range);
        List<Map<String, Object>> timeoutLockRows = vehicles.stream()
                .filter(row -> {
                    LocalDateTime expire = support.toDateTime(row.get("lockExpireAt"));
                    return expire != null && expire.isBefore(LocalDateTime.now());
                })
                .toList();
        return new AnalyticsModels.OperatingInventoryResponse(costVisible, metrics, structure, ageBuckets,
                certDistribution, brandSellThrough, timeoutLockRows, vehicles);
    }

    private List<Map<String, Object>> inventoryVehicleRows(TenantContext.CurrentUser current,
                                                           AnalyticsSupport.Scope scope,
                                                           AnalyticsSupport.DateRange range,
                                                           AnalyticsModels.AnalyticsFilter filter,
                                                           String drillType) {
        boolean costVisible = current.canViewVehicleCost();
        SqlCondition scopeCondition = support.storeCondition(scope, "u.store_id");
        List<Map<String, Object>> rows = new ArrayList<>();
        LocalDate today = LocalDate.now();
        for (Map<String, Object> source : queries.inventoryVehicleRows(current.tenantId(), scopeCondition,
                filter == null ? null : filter.brandId(), filter == null ? null : filter.spuId(),
                filter == null ? null : filter.skuId())) {
            LocalDateTime inboundAt = support.toDateTime(source.get("inbound_at"));
            long ageDays = inboundAt == null ? 0L : Math.max(0L,
                    ChronoUnit.DAYS.between(inboundAt.toLocalDate(), today));
            boolean timeout = source.get("lock_expire_at") != null
                    && support.toDateTime(source.get("lock_expire_at")).isBefore(LocalDateTime.now());
            if (drillType.contains("OVER_AGE") && ageDays <= 60) {
                continue;
            }
            if (drillType.contains("DAMAGE") && !"DAMAGED_LOCKED".equals(source.get("damage_status"))) {
                continue;
            }
            if (drillType.contains("LOCK") && !timeout) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("vehicleId", source.get("id"));
            row.put("storeId", source.get("store_id"));
            row.put("vin", source.get("vin"));
            row.put("brandName", source.get("brand_name"));
            row.put("spuName", source.get("spu_name"));
            row.put("skuName", source.get("sku_name"));
            row.put("status", source.get("status"));
            row.put("damageStatus", source.get("damage_status"));
            row.put("certStatus", source.get("cert_status"));
            row.put("pdiStatus", source.get("pdi_status"));
            row.put("lockedBizType", source.get("locked_biz_type"));
            row.put("lockedBizId", source.get("locked_biz_id"));
            row.put("lockExpireAt", source.get("lock_expire_at"));
            row.put("inboundAt", source.get("inbound_at"));
            row.put("ageDays", ageDays);
            row.put("ageWarning", ageDays > 90 ? "DANGER" : ageDays > 60 ? "WARNING" : "NORMAL");
            if (costVisible) {
                row.put("purchasePriceCents", support.toLong(source.get("purchase_price_cents")));
            }
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> buildBrandSellThrough(TenantContext.CurrentUser current,
                                                            AnalyticsSupport.Scope scope,
                                                            AnalyticsSupport.DateRange range) {
        if (scope.isSelf() || scope.storeIds().isEmpty()) {
            return List.of();
        }
        SqlCondition storeFilter = support.storeCondition(scope, "u.store_id");
        SqlCondition deliveryFilter = support.storeCondition(scope, "d.store_id");
        SqlCondition storeBrandFilter = support.storeCondition(scope, "stb.store_id");
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : queries.brandSellThrough(current.tenantId(), range.startAt(),
                range.endExclusive(), storeFilter, deliveryFilter, storeBrandFilter)) {
            Map<String, Object> mapped = new LinkedHashMap<>();
            long stock = support.toLong(row.get("stock_count"));
            long delivery = support.toLong(row.get("delivery_count"));
            mapped.put("brandId", row.get("brand_id"));
            mapped.put("brandName", row.get("brand_name"));
            mapped.put("stockCount", stock);
            mapped.put("deliveryCount", delivery);
            mapped.put("stockSalesRatio", delivery == 0 ? null : round(stock / (double) delivery, 2));
            result.add(mapped);
        }
        return result;
    }

    private AnalyticsModels.OperatingCustomersResponse buildCustomers(TenantContext.CurrentUser current,
                                                                       AnalyticsSupport.Scope scope,
                                                                       AnalyticsSupport.DateRange range,
                                                                       AnalyticsModels.AnalyticsFilter filter) {
        List<Map<String, Object>> customers = customerRows(scope, range, filter);
        long newCustomers = customers.size();
        List<Map<String, Object>> deliveries = deliveryFacts(scope, range, null, null, null);
        java.util.Set<Long> customerIds = new java.util.LinkedHashSet<>();
        long revenueTotal = 0;
        for (Map<String, Object> delivery : deliveries) {
            Object customerId = delivery.get("customer_id");
            if (customerId != null) {
                customerIds.add(support.toLong(customerId));
            }
            revenueTotal += support.toLong(delivery.get("vehicle_sale_price_cents"))
                    + support.toLong(delivery.get("derivative_revenue_cents"));
        }
        Long transactingCustomers = (long) customerIds.size();
        List<AnalyticsModels.MetricValue> metrics = new ArrayList<>();
        metrics.add(metric("NEW_CUSTOMER_COUNT", "新增建档客户数", "人", null, null, newCustomers, "PERIOD"));
        metrics.add(metric("DEAL_CUSTOMER_COUNT", "成交客户数", "人", null, null, transactingCustomers, "PERIOD"));
        metrics.add(metric("AVG_DEAL_AMOUNT", "人均客单价", "元", null,
                transactingCustomers == 0 ? null : round(revenueTotal / 100.0 / transactingCustomers, 2),
                transactingCustomers, "PERIOD"));
        long repeatCustomers = 0;
        long multiVehicleCustomers = 0;
        List<Map<String, Object>> sourceDistribution = new ArrayList<>();
        List<Map<String, Object>> brandDistribution = new ArrayList<>();
        if (!scope.isSelf() && !scope.storeIds().isEmpty()) {
            SqlCondition storeFilter = support.storeCondition(scope, "cv.sold_store_id");
            Long totalVehicles = queries.countCustomerVehicles(current.tenantId(), storeFilter);
            List<Map<String, Object>> sourceRows = queries.customerVehicleSources(current.tenantId(), storeFilter);
            for (Map<String, Object> row : sourceRows) {
                long cnt = support.toLong(row.get("cnt"));
                Map<String, Object> mapped = new LinkedHashMap<>();
                mapped.put("sourceType", row.get("source_type"));
                mapped.put("count", cnt);
                mapped.put("ratio", support.ratio(cnt, totalVehicles == null ? 0L : totalVehicles));
                sourceDistribution.add(mapped);
            }
            List<Map<String, Object>> brandRows = queries.customerVehicleBrands(current.tenantId(), storeFilter);
            for (Map<String, Object> row : brandRows) {
                Map<String, Object> mapped = new LinkedHashMap<>();
                mapped.put("brandName", row.get("brand_name"));
                mapped.put("count", support.toLong(row.get("cnt")));
                brandDistribution.add(mapped);
            }
            Long multi = queries.countMultiVehicleCustomers(current.tenantId(), storeFilter);
            multiVehicleCustomers = multi == null ? 0L : multi;
            SqlCondition repeatCondition = support.storeCondition(scope, "s.store_id");
            Long repeat = queries.countRepeatCustomers(current.tenantId(), repeatCondition);
            repeatCustomers = repeat == null ? 0L : repeat;
        }
        metrics.add(metric("MULTI_VEHICLE_COUNT", "多车保有客户", "人", null, null, multiVehicleCustomers, "CURRENT"));
        metrics.add(metric("MULTI_VEHICLE_RATE", "复购/多车保有率", "%", null,
                transactingCustomers == 0 ? null : support.ratio(multiVehicleCustomers, transactingCustomers.longValue()),
                null, "CURRENT"));
        return new AnalyticsModels.OperatingCustomersResponse(metrics, sourceDistribution,
                brandDistribution, customers);
    }

    private List<Map<String, Object>> customerRows(AnalyticsSupport.Scope scope,
                                                   AnalyticsSupport.DateRange range,
                                                   AnalyticsModels.AnalyticsFilter filter) {
        Long tenantId = TenantContext.tenantId();
        if (scope.isSelf()) {
            return mapCustomerRows(queries.customerRowsForSelf(tenantId, scope.selfConsultantId()));
        }
        return mapCustomerRows(queries.customerRows(tenantId, range.startAt(), range.endExclusive(),
                filter == null ? null : filter.brandId()));
    }

    private List<Map<String, Object>> settledWorkOrders(TenantContext.CurrentUser current,
                                                         AnalyticsSupport.Scope scope,
                                                         AnalyticsSupport.DateRange range) {
        boolean costVisible = support.canViewAftersalesCost(current);
        SqlCondition scopeCondition = support.storeCondition(scope, "wo.store_id");
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> source : queries.settledWorkOrders(current.tenantId(), range.startAt(),
                range.endExclusive(), scopeCondition)) {
            Map<String, Object> row = new LinkedHashMap<>(source);
            long net = support.toLong(source.get("receivable_total_cents"));
            long fifo = support.toLong(source.get("fifo_cost_cents"));
            row.put("net_revenue_cents", net);
            row.put("direct_margin_cents", costVisible ? net - fifo : null);
            if (!costVisible) {
                row.put("fifo_cost_cents", null);
            }
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> reversalsInRange(TenantContext.CurrentUser current,
                                                       AnalyticsSupport.Scope scope,
                                                       AnalyticsSupport.DateRange range) {
        return reversalsInRange(current, scope, range, null);
    }

    private List<Map<String, Object>> reversalsInRange(TenantContext.CurrentUser current,
                                                       AnalyticsSupport.Scope scope,
                                                       AnalyticsSupport.DateRange range,
                                                       String repairType) {
        SqlCondition scopeCondition = support.storeCondition(scope, "r.store_id");
        return queries.reversals(current.tenantId(), range.startAt(), range.endExclusive(),
                scopeCondition, repairType);
    }

    private List<Map<String, Object>> partStockRows(TenantContext.CurrentUser current,
                                                    AnalyticsSupport.Scope scope) {
        SqlCondition scopeCondition = support.storeCondition(scope, "st.store_id");
        return queries.partStockRows(current.tenantId(), scopeCondition);
    }

    private List<Map<String, Object>> slowMovingPartRows(TenantContext.CurrentUser current,
                                                          AnalyticsSupport.Scope scope) {
        LocalDate cutoff = LocalDate.now().minusDays(180);
        boolean costVisible = support.canViewAftersalesCost(current);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> source : partStockRows(current, scope)) {
            LocalDateTime reference = referenceOutboundTime(source);
            if (!reference.toLocalDate().isBefore(cutoff)) {
                continue;
            }
            rows.add(mapPartStockRow(source, reference, costVisible));
        }
        return rows;
    }

    private List<Map<String, Object>> lowStockPartRows(TenantContext.CurrentUser current,
                                                        AnalyticsSupport.Scope scope) {
        boolean costVisible = support.canViewAftersalesCost(current);
        List<Map<String, Object>> rows = new ArrayList<>();
        SqlCondition scopeCondition = support.storeCondition(scope, "st.store_id");
        for (Map<String, Object> source : queries.lowStockPartRows(current.tenantId(), scopeCondition)) {
            rows.add(mapPartStockRow(source, referenceOutboundTime(source), costVisible));
        }
        return rows;
    }

    private LocalDateTime referenceOutboundTime(Map<String, Object> source) {
        LocalDateTime lastOutbound = support.toDateTime(source.get("last_outbound_at"));
        LocalDateTime createdAt = support.toDateTime(source.get("created_at"));
        return lastOutbound != null ? lastOutbound : (createdAt != null ? createdAt : LocalDateTime.now());
    }

    private Map<String, Object> mapPartStockRow(Map<String, Object> source, LocalDateTime reference,
                                                boolean costVisible) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("stockId", source.get("id"));
        row.put("storeId", source.get("store_id"));
        row.put("warehouseId", source.get("warehouse_id"));
        row.put("warehouseName", source.get("warehouse_name"));
        row.put("partSkuId", source.get("part_sku_id"));
        row.put("partCode", source.get("part_code"));
        row.put("partName", source.get("part_name"));
        row.put("onHandQty", support.toLong(source.get("on_hand_qty")));
        row.put("availableQty", support.toLong(source.get("available_qty")));
        row.put("minSafetyQty", support.toLong(source.get("min_safety_qty")));
        row.put("lastOutboundAt", source.get("last_outbound_at"));
        row.put("ageDays", Math.max(0L, ChronoUnit.DAYS.between(reference.toLocalDate(), LocalDate.now())));
        if (costVisible) {
            row.put("stockCostCents", support.toLong(source.get("total_cost_cents")));
        }
        return row;
    }

    private List<Map<String, Object>> aftersalesDrillRows(TenantContext.CurrentUser current,
                                                           AnalyticsSupport.Scope scope,
                                                           AnalyticsSupport.DateRange range,
                                                           String mode) {
        boolean costVisible = support.canViewAftersalesCost(current);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> source : settledWorkOrders(current, scope, range)) {
            if ("REWORK".equals(mode) && source.get("orig_wo_id") == null) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("workOrderId", source.get("id"));
            row.put("workOrderNo", source.get("wo_no"));
            row.put("storeId", source.get("store_id"));
            row.put("origWorkOrderId", source.get("orig_wo_id"));
            row.put("vin", source.get("vin"));
            row.put("repairType", source.get("repair_type"));
            row.put("status", source.get("status"));
            row.put("settledAt", source.get("settled_at"));
            row.put("closedAt", source.get("closed_at"));
            row.put("laborRevenueCents", support.toLong(source.get("labor_total_cents")));
            row.put("partRevenueCents", support.toLong(source.get("part_total_cents")));
            row.put("netRevenueCents", support.toLong(source.get("net_revenue_cents")));
            row.put("reversalRefundCents", support.toLong(source.get("reversal_refund_cents")));
            row.put("reversalSupplementCents", support.toLong(source.get("reversal_supplement_cents")));
            if (costVisible) {
                row.put("fifoCostCents", support.toLong(source.get("fifo_cost_cents")));
                row.put("directMarginCents", support.toLong(source.get("direct_margin_cents")));
            }
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> partOutboundRows(TenantContext.CurrentUser current,
                                                       AnalyticsSupport.Scope scope,
                                                       AnalyticsSupport.DateRange range) {
        SqlCondition scopeCondition = support.storeCondition(scope, "t.store_id");
        return queries.partOutboundRows(current.tenantId(), range.startAt(), range.endExclusive(),
                scopeCondition);
    }

    private AnalyticsModels.OperatingAftersalesResponse buildAftersales(TenantContext.CurrentUser current,
                                                                         AnalyticsSupport.Scope scope,
                                                                         AnalyticsSupport.DateRange range) {
        boolean costVisible = support.canViewAftersalesCost(current);
        List<Map<String, Object>> workOrders = settledWorkOrders(current, scope, range);
        List<Map<String, Object>> reversals = reversalsInRange(current, scope, range);
        List<Map<String, Object>> stockRows = partStockRows(current, scope);
        List<Map<String, Object>> outboundRows = partOutboundRows(current, scope, range);
        long visitCount = workOrders.size();
        long laborRevenue = 0;
        long partRevenue = 0;
        long netRevenue = 0;
        long fifoCost = 0;
        long reworkCount = 0;
        for (Map<String, Object> wo : workOrders) {
            laborRevenue += support.toLong(wo.get("labor_total_cents"));
            partRevenue += support.toLong(wo.get("part_total_cents"));
            netRevenue += support.toLong(wo.get("net_revenue_cents"));
            fifoCost += support.toLong(wo.get("fifo_cost_cents"));
            if (wo.get("orig_wo_id") != null) {
                reworkCount++;
            }
        }
        long reversalRefund = reversals.stream().mapToLong(r -> support.toLong(r.get("refund_cents"))).sum();
        long reversalSupplement = reversals.stream().mapToLong(r -> support.toLong(r.get("supplement_cents"))).sum();
        long partOutboundCost = 0;
        for (Map<String, Object> txn : outboundRows) {
            long txnCost = support.toLong(txn.get("total_cost_cents"));
            partOutboundCost += "IN".equals(String.valueOf(txn.get("direction"))) ? -txnCost : txnCost;
        }
        partOutboundCost = Math.max(0L, partOutboundCost);
        long stockCost = 0;
        long slowCost = 0;
        long slowSkuCount = 0;
        LocalDate cutoff = LocalDate.now().minusDays(180);
        for (Map<String, Object> stock : stockRows) {
            long cost = support.toLong(stock.get("total_cost_cents"));
            stockCost += cost;
            if (referenceOutboundTime(stock).toLocalDate().isBefore(cutoff)) {
                slowSkuCount++;
                slowCost += cost;
            }
        }
        long lowStockCount = lowStockPartRows(current, scope).size();
        long directMargin = costVisible ? netRevenue - fifoCost : 0;
        Double partMarginRate = (costVisible && partRevenue != 0)
                ? round((partRevenue - fifoCost) / (double) partRevenue, 6) : null;
        Double dio = (costVisible && partOutboundCost != 0)
                ? round(stockCost * (double) range.days() / partOutboundCost, 2) : null;
        List<AnalyticsModels.MetricValue> metrics = new ArrayList<>();
        metrics.add(metric("AFTERSALES_VISIT_COUNT", "进厂台次", "台", null, null, visitCount, "SETTLEMENT"));
        metrics.add(metric("AFTERSALES_NET_REVENUE", "工单净产值", "元", netRevenue, null, null, "SETTLEMENT"));
        metrics.add(metric("AFTERSALES_AVG_REVENUE", "单车产值", "元",
                visitCount == 0 ? null : Math.round(netRevenue / (double) visitCount), null, visitCount, "SETTLEMENT"));
        metrics.add(metric("AFTERSALES_LABOR_REVENUE", "工时收入", "元", laborRevenue, null, null, "SETTLEMENT"));
        metrics.add(metric("AFTERSALES_PART_REVENUE", "配件收入", "元", partRevenue, null, null, "SETTLEMENT"));
        metrics.add(metric("AFTERSALES_LABOR_RATIO", "工时收入占比", "%", null,
                support.ratio(laborRevenue, netRevenue), null, "SETTLEMENT"));
        metrics.add(metric("AFTERSALES_PART_RATIO", "配件收入占比", "%", null,
                support.ratio(partRevenue, netRevenue), null, "SETTLEMENT"));
        metrics.add(metric("AFTERSALES_REWORK_RATE", "返修率", "%", null,
                support.ratio(reworkCount, visitCount), null, "SETTLEMENT"));
        metrics.add(metric("AFTERSALES_REVERSAL_COUNT", "反结算次数", "次", null, null,
                (long) reversals.size(), "SETTLEMENT"));
        metrics.add(metric("AFTERSALES_REVERSAL_REFUND", "反结算退补金额（退）", "元", reversalRefund, null, null, "SETTLEMENT"));
        metrics.add(metric("AFTERSALES_REVERSAL_SUPPLEMENT", "反结算退补金额（补）", "元", reversalSupplement, null, null, "SETTLEMENT"));
        metrics.add(metric("AFTERSALES_PART_DIO_DAYS", "配件库存周转天数（DIO）", "天", null, dio, null, "PERIOD"));
        metrics.add(metric("AFTERSALES_SLOW_MOVING_SKU_COUNT", "180天呆滞件SKU数", "个", null, null, slowSkuCount, "CURRENT"));
        metrics.add(metric("AFTERSALES_SLOW_MOVING_RATIO", "呆滞件成本占比", "%", null,
                support.ratio(slowCost, stockCost), null, "CURRENT"));
        metrics.add(metric("AFTERSALES_LOW_STOCK_COUNT", "低安全库存预警数", "个", null, null, lowStockCount, "CURRENT"));
        if (costVisible) {
            metrics.add(metric("AFTERSALES_FIFO_COST", "配件FIFO成本", "元", fifoCost, null, null, "SETTLEMENT"));
            metrics.add(metric("AFTERSALES_DIRECT_MARGIN", "售后直接毛利", "元", directMargin, null, null, "SETTLEMENT"));
            metrics.add(metric("AFTERSALES_PART_MARGIN_RATE", "配件毛利率", "%", null, partMarginRate, null, "SETTLEMENT"));
            metrics.add(metric("AFTERSALES_PART_STOCK_COST", "配件库存总成本", "元", stockCost, null, null, "CURRENT"));
            metrics.add(metric("AFTERSALES_SLOW_MOVING_COST", "180天呆滞件成本", "元", slowCost, null, null, "CURRENT"));
        }
        List<Map<String, Object>> repairTypes = buildRepairTypeBreakdown(current, scope, range, workOrders, costVisible);
        List<Map<String, Object>> trend = buildAftersalesTrend(workOrders, range, costVisible);
        List<Map<String, Object>> slowMoving = slowMovingPartRows(current, scope);
        List<Map<String, Object>> lowStock = lowStockPartRows(current, scope);
        List<Map<String, Object>> workOrderRows = aftersalesDrillRows(current, scope, range, "WORK_ORDERS");
        return new AnalyticsModels.OperatingAftersalesResponse("SETTLEMENT", costVisible,
                costVisible ? fifoCost : null,
                costVisible ? stockCost : null,
                costVisible ? slowCost : null,
                costVisible ? directMargin : null,
                costVisible ? partMarginRate : null,
                costVisible ? dio : null,
                metrics, repairTypes, trend, workOrderRows, slowMoving, lowStock);
    }

    private List<Map<String, Object>> buildRepairTypeBreakdown(TenantContext.CurrentUser current,
                                                                AnalyticsSupport.Scope scope,
                                                                AnalyticsSupport.DateRange range,
                                                                List<Map<String, Object>> workOrders,
                                                                boolean costVisible) {
        Map<String, Map<String, Object>> grouped = new LinkedHashMap<>();
        for (Map<String, Object> wo : workOrders) {
            String repairType = String.valueOf(wo.get("repair_type"));
            Map<String, Object> bucket = grouped.computeIfAbsent(repairType, key -> {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("repairType", key);
                row.put("visitCount", 0L);
                row.put("netRevenueCents", 0L);
                row.put("laborRevenueCents", 0L);
                row.put("partRevenueCents", 0L);
                row.put("fifoCostCents", 0L);
                row.put("directMarginCents", 0L);
                row.put("reworkCount", 0L);
                row.put("reversalCount", 0L);
                row.put("reversalRefundCents", 0L);
                row.put("reversalSupplementCents", 0L);
                return row;
            });
            bucket.put("visitCount", support.toLong(bucket.get("visitCount")) + 1);
            bucket.put("netRevenueCents", support.toLong(bucket.get("netRevenueCents"))
                    + support.toLong(wo.get("net_revenue_cents")));
            bucket.put("laborRevenueCents", support.toLong(bucket.get("laborRevenueCents"))
                    + support.toLong(wo.get("labor_total_cents")));
            bucket.put("partRevenueCents", support.toLong(bucket.get("partRevenueCents"))
                    + support.toLong(wo.get("part_total_cents")));
            bucket.put("fifoCostCents", support.toLong(bucket.get("fifoCostCents"))
                    + support.toLong(wo.get("fifo_cost_cents")));
            bucket.put("directMarginCents", support.toLong(bucket.get("directMarginCents"))
                    + (costVisible ? support.toLong(wo.get("direct_margin_cents")) : 0L));
            if (wo.get("orig_wo_id") != null) {
                bucket.put("reworkCount", support.toLong(bucket.get("reworkCount")) + 1);
            }
        }
        List<Map<String, Object>> rows = new ArrayList<>(grouped.values());
        for (Map<String, Object> row : rows) {
            for (Map<String, Object> reversal : reversalsInRange(current, scope, range,
                    String.valueOf(row.get("repairType")))) {
                row.put("reversalCount", support.toLong(row.get("reversalCount")) + 1);
                row.put("reversalRefundCents", support.toLong(row.get("reversalRefundCents"))
                        + support.toLong(reversal.get("refund_cents")));
                row.put("reversalSupplementCents", support.toLong(row.get("reversalSupplementCents"))
                        + support.toLong(reversal.get("supplement_cents")));
            }
            if (!costVisible) {
                row.put("fifoCostCents", null);
                row.put("directMarginCents", null);
            }
        }
        return rows;
    }

    private List<Map<String, Object>> buildAftersalesTrend(List<Map<String, Object>> workOrders,
                                                            AnalyticsSupport.DateRange range,
                                                            boolean costVisible) {
        List<Map<String, Object>> trend = new ArrayList<>();
        for (YearMonth month = YearMonth.from(range.start()); !month.isAfter(YearMonth.from(range.end()));
             month = month.plusMonths(1)) {
            long visits = 0;
            long revenue = 0;
            long margin = 0;
            for (Map<String, Object> wo : workOrders) {
                LocalDateTime confirmedAt = support.toDateTime(wo.get("confirmed_at"));
                if (confirmedAt != null && YearMonth.from(confirmedAt).equals(month)) {
                    visits++;
                    revenue += support.toLong(wo.get("net_revenue_cents"));
                    margin += support.toLong(wo.get("direct_margin_cents"));
                }
            }
            Map<String, Object> point = new LinkedHashMap<>();
            point.put("period", month.toString());
            point.put("visitCount", visits);
            point.put("netRevenueCents", revenue);
            point.put("directMarginCents", costVisible ? margin : null);
            trend.add(point);
        }
        return trend;
    }

    private List<Map<String, Object>> crmLeadRows(TenantContext.CurrentUser current,
                                                   AnalyticsSupport.Scope scope,
                                                   AnalyticsSupport.DateRange range,
                                                   AnalyticsModels.AnalyticsFilter filter) {
        boolean selfOnly = support.isSalesConsultantOnly(current);
        SqlCondition scopeCondition = selfOnly
                ? support.userCondition(current.userId(), "l.owner_user_id")
                : support.storeCondition(scope, "l.store_id");
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> source : queries.crmLeads(current.tenantId(), range.startAt(),
                range.endExclusive(), scopeCondition,
                selfOnly || filter == null ? null : filter.salesConsultantId())) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("leadId", source.get("id"));
            row.put("storeId", source.get("store_id"));
            row.put("leadNo", source.get("lead_no"));
            row.put("customerId", source.get("customer_id"));
            row.put("customerName", source.get("customer_name"));
            row.put("ownerUserId", source.get("owner_user_id"));
            row.put("channelId", source.get("channel_id"));
            row.put("channelName", source.get("channel_name"));
            row.put("parentChannelName", source.get("parent_channel_name"));
            row.put("campaignId", source.get("campaign_id"));
            row.put("campaignName", source.get("campaign_name"));
            row.put("status", source.get("status"));
            row.put("intentionLevel", source.get("intention_level"));
            row.put("convertedOrderId", source.get("converted_order_id"));
            row.put("lostReason", source.get("lost_reason"));
            row.put("createdAt", source.get("created_at"));
            row.put("updatedAt", source.get("updated_at"));
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> crmOverdueCareRows(TenantContext.CurrentUser current,
                                                          AnalyticsSupport.Scope scope,
                                                          AnalyticsSupport.DateRange range) {
        SqlCondition scopeCondition = support.storeCondition(scope, "t.store_id");
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> source : queries.crmOverdueCare(current.tenantId(), range.start(),
                range.end(), scopeCondition)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", source.get("id"));
            row.put("storeId", source.get("store_id"));
            row.put("taskNo", source.get("task_no"));
            row.put("careType", source.get("care_type"));
            row.put("customerId", source.get("customer_id"));
            row.put("customerVehicleId", source.get("customer_vehicle_id"));
            row.put("vin", source.get("vin"));
            row.put("dueDate", source.get("due_date"));
            row.put("assigneeUserId", source.get("assignee_user_id"));
            row.put("status", source.get("status"));
            row.put("followResult", source.get("follow_result"));
            row.put("appointmentId", source.get("appointment_id"));
            row.put("completedAt", source.get("completed_at"));
            row.put("createdAt", source.get("created_at"));
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> retentionVehicleRows(TenantContext.CurrentUser current,
                                                            AnalyticsSupport.Scope scope,
                                                            String mode) {
        SqlCondition scopeCondition = support.storeCondition(scope, "cv.sold_store_id");
        List<Map<String, Object>> source = queries.retentionVehicles(current.tenantId(), scopeCondition);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> item : source) {
            String category = classifyRetention(item);
            if (!mode.equals(category)) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("vehicleId", item.get("id"));
            row.put("vin", item.get("vin"));
            row.put("customerId", item.get("customer_id"));
            row.put("brandName", item.get("brand_name"));
            row.put("modelName", item.get("model_name"));
            row.put("soldStoreId", item.get("sold_store_id"));
            row.put("soldStoreName", item.get("sold_store_name"));
            row.put("soldOrderId", item.get("sold_order_id"));
            row.put("deliveredAt", item.get("delivered_at"));
            row.put("lastServiceStoreId", item.get("last_service_store_id"));
            row.put("lastServiceStoreName", item.get("last_service_store_name"));
            row.put("lastServiceAt", item.get("last_service_at"));
            row.put("lastServiceMileageKm", item.get("last_service_mileage_km"));
            row.put("retentionCategory", category);
            rows.add(row);
        }
        return rows;
    }

    private String classifyRetention(Map<String, Object> vehicle) {
        LocalDateTime deliveredAt = support.toDateTime(vehicle.get("delivered_at"));
        LocalDateTime lastServiceAt = support.toDateTime(vehicle.get("last_service_at"));
        Long soldStoreId = vehicle.get("sold_store_id") == null ? null
                : support.toLong(vehicle.get("sold_store_id"));
        Long lastStoreId = vehicle.get("last_service_store_id") == null ? null
                : support.toLong(vehicle.get("last_service_store_id"));
        LocalDate today = LocalDate.now();
        boolean neverServiced = lastServiceAt == null;
        if (neverServiced) {
            if (deliveredAt != null && !deliveredAt.toLocalDate().isAfter(today.minusDays(180))) {
                return "DORMANT";
            }
            return "SELF_RETAINED";
        }
        if (lastServiceAt.toLocalDate().isBefore(today.minusDays(365))) {
            return "DORMANT";
        }
        if (lastStoreId != null && soldStoreId != null && !lastStoreId.equals(soldStoreId)) {
            return "CROSS_STORE";
        }
        return "SELF_RETAINED";
    }

    private AnalyticsModels.OperatingCrmResponse buildCrm(TenantContext.CurrentUser current,
                                                            AnalyticsSupport.Scope scope,
                                                            AnalyticsSupport.DateRange range,
                                                            AnalyticsModels.AnalyticsFilter filter) {
        boolean selfOnly = support.isSalesConsultantOnly(current);
        boolean costVisible = current.canViewVehicleCost();
        List<Map<String, Object>> leads = crmLeadRows(current, scope, range, filter);
        long newLeads = leads.size();
        long following = 0;
        long visited = 0;
        long ordered = 0;
        long lost = 0;
        for (Map<String, Object> lead : leads) {
            String status = String.valueOf(lead.get("status"));
            switch (status) {
                case "NEW" -> {
                }
                case "FOLLOWING" -> following++;
                case "TEST_DRIVEN" -> {
                    following++;
                    visited++;
                }
                case "ORDERED" -> ordered++;
                case "LOST" -> lost++;
                default -> {
                }
            }
        }
        List<Map<String, Object>> funnel = new ArrayList<>();
        funnel.add(funnelStage("NEW", newLeads, newLeads));
        funnel.add(funnelStage("FOLLOWING", following + visited, newLeads));
        funnel.add(funnelStage("VISITED", visited, newLeads));
        funnel.add(funnelStage("ORDERED", ordered, newLeads));
        funnel.add(funnelStage("LOST", lost, newLeads));
        List<AnalyticsModels.MetricValue> metrics = new ArrayList<>();
        metrics.add(metric("CRM_LEAD_COUNT", "线索量", "条", null, null, newLeads, "PERIOD"));
        metrics.add(metric("CRM_FOLLOWING_COUNT", "跟进中线索", "条", null, null, following, "PERIOD"));
        metrics.add(metric("CRM_VISITED_COUNT", "到店线索", "条", null, null, visited, "PERIOD"));
        metrics.add(metric("CRM_ORDERED_COUNT", "成交线索", "条", null, null, ordered, "PERIOD"));
        metrics.add(metric("CRM_LOST_COUNT", "战败线索", "条", null, null, lost, "PERIOD"));
        metrics.add(metric("CRM_VISIT_RATE", "到店转化率", "%", null, support.ratio(visited, newLeads), null, "PERIOD"));
        metrics.add(metric("CRM_ORDER_RATE", "成交转化率", "%", null, support.ratio(ordered, newLeads), null, "PERIOD"));
        metrics.add(metric("CRM_LOST_RATE", "战败率", "%", null, support.ratio(lost, newLeads), null, "PERIOD"));
        List<Map<String, Object>> channelRanking = new ArrayList<>();
        long adSpend = 0;
        long dealRevenue = 0;
        long dealMargin = 0;
        List<Map<String, Object>> careStats = new ArrayList<>();
        List<Map<String, Object>> retention = new ArrayList<>();
        if (!selfOnly) {
            channelRanking = buildChannelRanking(current, scope, range, leads);
            for (Map<String, Object> row : channelRanking) {
                adSpend += support.toLong(row.get("adSpendCents"));
                dealRevenue += support.toLong(row.get("dealRevenueCents"));
                dealMargin += support.toLong(row.get("dealGrossMarginCents"));
            }
            Double roi = adSpend == 0 ? null : round(dealMargin / (double) adSpend, 6);
            metrics.add(metric("CRM_AD_SPEND_CENTS", "投放花费", "元", adSpend, null, null, "PERIOD"));
            metrics.add(metric("CRM_DEAL_REVENUE_CENTS", "归因成交收入", "元", dealRevenue, null, null, "PERIOD"));
            metrics.add(metric("CRM_DEAL_GROSS_MARGIN", "归因交车快照毛利", "元", dealMargin, null, null, "PERIOD"));
            metrics.add(metric("CRM_CHANNEL_ROI", "渠道毛利ROI", "倍", null, roi, null, "PERIOD"));
            careStats = buildCareStats(current, scope, range);
            for (Map<String, Object> care : careStats) {
                if ("TOTAL".equals(care.get("scope"))) {
                    metrics.add(metric("CRM_CARE_DUE_COUNT", "关怀任务到期数", "条", null, null,
                            support.toLong(care.get("dueCount")), "PERIOD"));
                    metrics.add(metric("CRM_CARE_FULFILLMENT_RATE", "关怀任务履约率", "%", null,
                            (Double) care.get("fulfillmentRate"), null, "PERIOD"));
                    metrics.add(metric("CRM_CARE_OVERDUE_RATE", "关怀任务逾期率", "%", null,
                            (Double) care.get("overdueRate"), null, "PERIOD"));
                    metrics.add(metric("CRM_CARE_APPT_ARRIVAL_RATE", "预约到店转化率", "%", null,
                            (Double) care.get("appointmentArrivalRate"), null, "PERIOD"));
                }
            }
            retention = buildRetention(current, scope);
        }
        List<Map<String, Object>> leadRows = selfOnly ? leads : crmLeadRows(current, scope, range, filter);
        return new AnalyticsModels.OperatingCrmResponse(selfOnly, costVisible, metrics, funnel,
                channelRanking, careStats, retention, leadRows);
    }

    private Map<String, Object> funnelStage(String stage, long count, long base) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("stage", stage);
        row.put("count", count);
        row.put("conversionRate", support.ratio(count, base));
        return row;
    }

    private long careDueCount(List<Map<String, Object>> careStats) {
        for (Map<String, Object> row : careStats) {
            if ("TOTAL".equals(row.get("scope"))) {
                return support.toLong(row.get("dueCount"));
            }
        }
        return 0L;
    }

    private List<Map<String, Object>> buildChannelRanking(TenantContext.CurrentUser current,
                                                           AnalyticsSupport.Scope scope,
                                                           AnalyticsSupport.DateRange range,
                                                           List<Map<String, Object>> leads) {
        boolean costVisible = current.canViewVehicleCost();
        Map<String, Map<String, Object>> grouped = new LinkedHashMap<>();
        for (Map<String, Object> lead : leads) {
            long channelId = support.toLong(lead.get("channelId"));
            long campaignId = support.toLong(lead.get("campaignId"));
            String key = channelId + ":" + campaignId;
            Map<String, Object> bucket = grouped.computeIfAbsent(key, ignored -> {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("channelId", channelId);
                row.put("channelName", lead.get("channelName"));
                row.put("parentChannelName", lead.get("parentChannelName"));
                row.put("campaignId", campaignId);
                row.put("campaignName", lead.get("campaignName"));
                row.put("leadCount", 0L);
                row.put("visitedCount", 0L);
                row.put("orderedCount", 0L);
                row.put("lostCount", 0L);
                row.put("adSpendCents", 0L);
                row.put("dealRevenueCents", 0L);
                row.put("dealGrossMarginCents", 0L);
                return row;
            });
            bucket.put("leadCount", support.toLong(bucket.get("leadCount")) + 1);
            String status = String.valueOf(lead.get("status"));
            if ("TEST_DRIVEN".equals(status)) {
                bucket.put("visitedCount", support.toLong(bucket.get("visitedCount")) + 1);
            }
            if ("ORDERED".equals(status)) {
                bucket.put("orderedCount", support.toLong(bucket.get("orderedCount")) + 1);
                appendDealAttribution(current, scope, range, support.toLong(lead.get("leadId")),
                        costVisible, bucket);
            }
            if ("LOST".equals(status)) {
                bucket.put("lostCount", support.toLong(bucket.get("lostCount")) + 1);
            }
        }
        SqlCondition campaignStoreFilter = support.storeOrTenantWideCondition(scope, "cp.store_id");
        for (Map<String, Object> campaign : queries.campaignsInRange(current.tenantId(),
                range.endExclusive(), range.startAt(), campaignStoreFilter)) {
            long channelId = support.toLong(campaign.get("channel_id"));
            long campaignId = support.toLong(campaign.get("id"));
            String key = channelId + ":" + campaignId;
            Map<String, Object> bucket = grouped.computeIfAbsent(key, ignored -> {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("channelId", channelId);
                row.put("channelName", "");
                row.put("parentChannelName", "");
                row.put("campaignId", campaignId);
                row.put("campaignName", campaign.get("campaign_name"));
                row.put("leadCount", 0L);
                row.put("visitedCount", 0L);
                row.put("orderedCount", 0L);
                row.put("lostCount", 0L);
                row.put("adSpendCents", 0L);
                row.put("dealRevenueCents", 0L);
                row.put("dealGrossMarginCents", 0L);
                return row;
            });
            long storeId = support.toLong(campaign.get("store_id"));
            if (!scope.storeIds().contains(storeId) && storeId != 0L) {
                continue;
            }
            bucket.put("adSpendCents", support.toLong(bucket.get("adSpendCents"))
                    + support.toLong(campaign.get("actual_cost_cents")));
        }
        for (Map<String, Object> bucket : grouped.values()) {
            long leadsCount = support.toLong(bucket.get("leadCount"));
            long visitedCount = support.toLong(bucket.get("visitedCount"));
            long orderedCount = support.toLong(bucket.get("orderedCount"));
            long adSpend = support.toLong(bucket.get("adSpendCents"));
            long revenue = support.toLong(bucket.get("dealRevenueCents"));
            long margin = support.toLong(bucket.get("dealGrossMarginCents"));
            bucket.put("visitRate", support.ratio(visitedCount, leadsCount));
            bucket.put("orderRate", support.ratio(orderedCount, leadsCount));
            bucket.put("roi", adSpend == 0 ? null : round(margin / (double) adSpend, 6));
            bucket.put("revenueRoi", adSpend == 0 ? null : round(revenue / (double) adSpend, 6));
            if (!costVisible) {
                bucket.put("dealGrossMarginCents", null);
                bucket.put("roi", null);
            }
        }
        return new ArrayList<>(grouped.values());
    }

    private void appendDealAttribution(TenantContext.CurrentUser current,
                                       AnalyticsSupport.Scope scope,
                                       AnalyticsSupport.DateRange range,
                                       long leadId, boolean costVisible, Map<String, Object> bucket) {
        List<Map<String, Object>> deals = queries.attributedDeals(current.tenantId(), leadId,
                range.startAt(), range.endExclusive());
        for (Map<String, Object> deal : deals) {
            long revenue = support.toLong(deal.get("vehicle_sale_price_cents"))
                    + support.toLong(deal.get("derivative_cents"));
            bucket.put("dealRevenueCents", support.toLong(bucket.get("dealRevenueCents")) + revenue);
            if (costVisible) {
                LocalDateTime deliveredAt = support.toDateTime(deal.get("delivered_at"));
                String period = deal.get("accounting_period") == null
                        ? YearMonth.from(deliveredAt == null ? range.end().atStartOfDay() : deliveredAt).toString()
                        : String.valueOf(deal.get("accounting_period"));
                Long cost = queries.snapshotCost(current.tenantId(),
                        support.toLong(deal.get("vehicle_unit_id")), period);
                long snapshotCost = cost == null ? 0L : cost;
                bucket.put("dealGrossMarginCents", support.toLong(bucket.get("dealGrossMarginCents"))
                        + revenue - snapshotCost);
            }
        }
    }

    private List<Map<String, Object>> buildCareStats(TenantContext.CurrentUser current,
                                                     AnalyticsSupport.Scope scope,
                                                     AnalyticsSupport.DateRange range) {
        SqlCondition scopeCondition = support.storeCondition(scope, "t.store_id");
        List<Map<String, Object>> tasks = queries.careTasks(current.tenantId(), range.start(),
                range.end(), scopeCondition);
        Map<Long, long[]> byStore = new LinkedHashMap<>();
        long[] total = new long[5];
        LocalDate today = LocalDate.now();
        for (Map<String, Object> task : tasks) {
            long storeId = support.toLong(task.get("store_id"));
            long[] counts = byStore.computeIfAbsent(storeId, ignored -> new long[5]);
            accumulateCare(counts, task, today);
            accumulateCare(total, task, today);
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map.Entry<Long, long[]> entry : byStore.entrySet()) {
            rows.add(careRow("STORE", entry.getKey(), entry.getValue()));
        }
        rows.add(careRow("TOTAL", null, total));
        return rows;
    }

    private void accumulateCare(long[] counts, Map<String, Object> task, LocalDate today) {
        counts[0]++;
        String status = String.valueOf(task.get("status"));
        boolean completed = List.of("COMPLETED", "CLOSED").contains(status);
        if (completed) {
            counts[1]++;
        } else if (!"SKIPPED".equals(status)) {
            LocalDate due = support.toDate(task.get("due_date"));
            if (due != null && due.isBefore(today)) {
                counts[2]++;
            }
        }
        boolean appointed = List.of("APPOINTED", "COMPLETED").contains(status)
                || task.get("appointment_id") != null;
        if (appointed) {
            counts[3]++;
            boolean arrived = "ARRIVED".equals(String.valueOf(task.get("appointment_status")))
                    || "COMPLETED".equals(status);
            if (arrived) {
                counts[4]++;
            }
        }
    }

    private Map<String, Object> careRow(String scope, Long storeId, long[] counts) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("scope", scope);
        row.put("storeId", storeId);
        row.put("dueCount", counts[0]);
        row.put("completedCount", counts[1]);
        row.put("overdueCount", counts[2]);
        row.put("appointedCount", counts[3]);
        row.put("appointedArrivedCount", counts[4]);
        row.put("fulfillmentRate", support.ratio(counts[1], counts[0]));
        row.put("overdueRate", support.ratio(counts[2], Math.max(0, counts[0] - counts[1])));
        row.put("appointmentArrivalRate", support.ratio(counts[4], counts[3]));
        return row;
    }

    private List<Map<String, Object>> buildRetention(TenantContext.CurrentUser current,
                                                     AnalyticsSupport.Scope scope) {
        SqlCondition scopeCondition = support.storeCondition(scope, "cv.sold_store_id");
        List<Map<String, Object>> vehicles = queries.retentionSummaryVehicles(current.tenantId(),
                scopeCondition);
        long selfRetained = 0;
        long crossStore = 0;
        long dormant = 0;
        for (Map<String, Object> vehicle : vehicles) {
            switch (classifyRetention(vehicle)) {
                case "CROSS_STORE" -> crossStore++;
                case "DORMANT" -> dormant++;
                default -> selfRetained++;
            }
        }
        long total = selfRetained + crossStore + dormant;
        List<Map<String, Object>> rows = new ArrayList<>();
        rows.add(retentionRow("SELF_RETAINED", "本店维保留存", selfRetained, total));
        rows.add(retentionRow("CROSS_STORE", "集团内跨店维保", crossStore, total));
        rows.add(retentionRow("DORMANT", "沉默/潜在流失", dormant, total));
        return rows;
    }

    private Map<String, Object> retentionRow(String category, String label, long count, long total) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("category", category);
        row.put("label", label);
        row.put("count", count);
        row.put("ratio", support.ratio(count, total));
        return row;
    }

    private List<Map<String, Object>> mapCustomerRows(List<Map<String, Object>> source) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> item : source) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("customerId", item.get("id"));
            row.put("customerNo", item.get("customer_no"));
            row.put("customerName", item.get("customer_name"));
            row.put("createdAt", item.get("created_at"));
            row.put("vehicleCount", support.toLong(item.get("vehicle_count")));
            rows.add(row);
        }
        return rows;
    }

    private void appendVehicleMargin(Map<String, Object> row, long tenantId,
                                     long vehicleUnitId, String deliveryPeriod,
                                     String marginCaliber) {
        Map<String, Object> cost = queries.vehicleMarginCost(deliveryPeriod, tenantId, vehicleUnitId);
        long revenue = support.toLong(row.get("revenueCents"));
        long snapshotCost = support.toLong(cost.get("snapshot_cost"));
        long dynamicCost = support.toLong(cost.get("dynamic_cost"));
        long snapshotMargin = revenue - snapshotCost;
        long dynamicMargin = revenue - dynamicCost;
        row.put("costVisible", true);
        row.put("snapshotCostCents", snapshotCost);
        row.put("snapshotGrossMarginCents", snapshotMargin);
        row.put("dynamicCostCents", dynamicCost);
        row.put("dynamicGrossMarginCents", dynamicMargin);
        row.put("grossMarginCents", "DYNAMIC".equals(marginCaliber) ? dynamicMargin : snapshotMargin);
        row.put("grossMarginRate", revenue == 0 ? null : round(
                ("DYNAMIC".equals(marginCaliber) ? dynamicMargin : snapshotMargin)
                        / (double) revenue, 6));
    }

    private Map<String, Object> stageRow(String status, long count, long total) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("status", status);
        row.put("count", count);
        row.put("ratio", support.ratio(count, total));
        return row;
    }

    private Map<String, Object> bucketRow(String bucket, long count, long total, String level) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("bucket", bucket);
        row.put("count", count);
        row.put("ratio", support.ratio(count, total));
        row.put("level", level);
        return row;
    }

    private double round(double value, int scale) {
        return BigDecimal.valueOf(value).setScale(scale, RoundingMode.HALF_UP).doubleValue();
    }
}
