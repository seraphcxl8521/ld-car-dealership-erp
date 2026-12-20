package com.ld.cardealer.analytics.application;

import com.ld.cardealer.analytics.api.AnalyticsModels;
import com.ld.cardealer.analytics.infrastructure.cache.AnalyticsCache;
import com.ld.cardealer.analytics.infrastructure.query.AnalyticsQueryExecutor;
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
    private final AnalyticsQueryExecutor query;
    private final AnalyticsCache cache;
    private final AnalyticsReadModelMapper readModelMapper;

    public OperatingAnalyticsService(AnalyticsSupport support, AnalyticsQueryExecutor query,
                                     AnalyticsCache cache, AnalyticsReadModelMapper readModelMapper) {
        this.support = support;
        this.query = query;
        this.cache = cache;
        this.readModelMapper = readModelMapper;
    }

    public InventoryThresholds inventoryThresholds(long tenantId) {
        return new InventoryThresholds(60, 90);
    }

    public AnalyticsModels.OperatingOrdersResponse orders(AnalyticsModels.AnalyticsFilter filter) {
        TenantContext.CurrentUser current = support.requireAnalyticsViewer();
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
            String storeIds = scope.storeIds().stream().map(String::valueOf).reduce((a, b) -> a + "," + b).orElse("-1");
            List<Map<String, Object>> dailyRows = readModelMapper.dailySalesByDate(
                    current.tenantId(), range.start().toString(), range.end().toString(), storeIds);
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
                funnel, brandRanking, storeRanking, orders);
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
        TenantContext.CurrentUser current = support.requireAnalyticsViewer();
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

    public AnalyticsModels.DrilldownResponse drilldown(String drillType, AnalyticsModels.AnalyticsFilter filter) {
        TenantContext.CurrentUser current = support.requireAnalyticsViewer();
        if (drillType == null || drillType.isBlank()) {
            throw BizException.badRequest("drillType is required");
        }
        String type = drillType.trim().toUpperCase();
        if (type.contains("INVENTORY") || type.contains("OVER_AGE") || type.contains("DAMAGE")
                || type.contains("LOCK")) {
            support.requireInventoryViewer(current);
        }
        AnalyticsSupport.Scope scope = support.resolveScope(current, filter, false);
        AnalyticsSupport.DateRange range = support.resolveDateRange(filter);
        String timeCaliber = support.normalizedTimeCaliber(filter == null ? null : filter.timeCaliber());
        String marginCaliber = support.normalizedMarginCaliber(filter == null ? null : filter.marginCaliber());
        List<Map<String, Object>> rows;
        if ("DELIVERY_ORDERS".equals(type) || "ORDER".equals(type)) {
            rows = deliveryDrillRows(current, scope, range, null, null, null);
        } else if ("NEW_ORDERS".equals(type)) {
            rows = orderDrillRows(current, scope, range, null, null, null);
        } else if (type.contains("INVENTORY") || type.contains("OVER_AGE")
                || type.contains("DAMAGE") || type.contains("LOCK")) {
            rows = inventoryVehicleRows(current, scope, range, filter, type);
        } else {
            rows = deliveryDrillRows(current, scope, range, null, null, null);
        }
        return new AnalyticsModels.DrilldownResponse(type, timeCaliber, marginCaliber, rows.size(), rows);
    }

    private List<Map<String, Object>> buildFunnel(AnalyticsSupport.Scope scope, AnalyticsSupport.DateRange range,
                                                   String brandId, String spuId, String skuId) {
        String scopeSql = scope.isSelf()
                ? " s.sales_consultant_id = " + scope.selfConsultantId()
                : support.storePredicate(scope, "s.store_id");
        String sql = """
                SELECT s.status AS status, COUNT(*) AS cnt,
                       COALESCE(SUM(s.vehicle_sale_price_cents), 0) AS amount_cents
                FROM sal_order s
                LEFT JOIN veh_vehicle_unit u ON u.id = s.vehicle_unit_id AND u.tenant_id = s.tenant_id
                LEFT JOIN mst_vehicle_sku sku ON sku.id = COALESCE(u.vehicle_sku_id, s.vehicle_sku_id) AND sku.tenant_id = s.tenant_id
                WHERE s.tenant_id = ? AND s.created_at >= ? AND s.created_at < ? AND""" + scopeSql + filterSql(brandId, spuId, skuId, "sku");
        sql += " GROUP BY s.status";
        Map<String, Long> counts = new LinkedHashMap<>();
        Map<String, Long> amounts = new LinkedHashMap<>();
        for (Map<String, Object> row : query.query(sql, baseArgs(scope, range, brandId, spuId, skuId))) {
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
        String scopeSql = scope.isSelf()
                ? " s.sales_consultant_id = " + scope.selfConsultantId()
                : support.storePredicate(scope, "s.store_id");
        String sql;
        if ("DELIVERY".equals(timeCaliber)) {
            sql = """
                    SELECT COALESCE(b.id, 0) AS brand_id, COALESCE(b.brand_name, '未分品牌') AS brand_name,
                           COUNT(*) AS cnt, COALESCE(SUM(s.vehicle_sale_price_cents), 0) AS revenue_cents
                    FROM sal_delivery_record d
                    JOIN sal_order s ON s.id = d.order_id AND s.tenant_id = d.tenant_id
                    LEFT JOIN veh_vehicle_unit u ON u.id = d.vehicle_unit_id AND u.tenant_id = d.tenant_id
                    LEFT JOIN mst_vehicle_sku sku ON sku.id = u.vehicle_sku_id AND sku.tenant_id = d.tenant_id
                    LEFT JOIN mst_vehicle_spu spu ON spu.id = sku.spu_id AND spu.tenant_id = d.tenant_id
                    LEFT JOIN mst_brand b ON b.id = spu.brand_id AND b.tenant_id = d.tenant_id
                    WHERE d.tenant_id = ? AND d.delivered_at >= ? AND d.delivered_at < ? AND""" + scopeSql;
            if (brandId != null) {
                sql += " AND COALESCE(b.id, 0) = " + Long.parseLong(brandId);
            }
            sql += " GROUP BY COALESCE(b.id, 0), COALESCE(b.brand_name, '未分品牌') ORDER BY cnt DESC, revenue_cents DESC";
            return query.query(sql, scope.isSelf() ? new Object[]{currentTenant(), range.startAt(), range.endExclusive()}
                    : scopeArgs(scope, range, brandId));
        }
        sql = """
                SELECT COALESCE(b.id, 0) AS brand_id, COALESCE(b.brand_name, '未分品牌') AS brand_name,
                       COUNT(*) AS cnt, COALESCE(SUM(s.vehicle_sale_price_cents), 0) AS revenue_cents
                FROM sal_order s
                LEFT JOIN veh_vehicle_unit u ON u.id = s.vehicle_unit_id AND u.tenant_id = s.tenant_id
                LEFT JOIN mst_vehicle_sku sku ON sku.id = COALESCE(u.vehicle_sku_id, s.vehicle_sku_id) AND sku.tenant_id = s.tenant_id
                LEFT JOIN mst_vehicle_spu spu ON spu.id = sku.spu_id AND spu.tenant_id = s.tenant_id
                LEFT JOIN mst_brand b ON b.id = spu.brand_id AND b.tenant_id = s.tenant_id
                WHERE s.tenant_id = ? AND s.created_at >= ? AND s.created_at < ? AND s.status <> 'DRAFT' AND""" + scopeSql;
        if (brandId != null) {
            sql += " AND COALESCE(b.id, 0) = " + Long.parseLong(brandId);
        }
        sql += " GROUP BY COALESCE(b.id, 0), COALESCE(b.brand_name, '未分品牌') ORDER BY cnt DESC, revenue_cents DESC";
        return query.query(sql, scope.isSelf() ? new Object[]{currentTenant(), range.startAt(), range.endExclusive()}
                : scopeArgs(scope, range, brandId));
    }

    private List<Map<String, Object>> buildOrderStoreRanking(TenantContext.CurrentUser current,
                                                              AnalyticsSupport.Scope scope,
                                                              AnalyticsSupport.DateRange range,
                                                              String timeCaliber) {
        if (scope.isSelf() || "STORE".equals(scope.type())) {
            return List.of();
        }
        String storeFilter = support.storePredicate(scope, "s.store_id");
        String timeColumn = "DELIVERY".equals(timeCaliber) ? "d.delivered_at" : "s.created_at";
        String sql = "DELIVERY".equals(timeCaliber)
                ? """
                  SELECT s.store_id, st.store_name, COUNT(*) AS cnt,
                         COALESCE(SUM(s.vehicle_sale_price_cents), 0) AS revenue_cents
                  FROM sal_delivery_record d
                  JOIN sal_order s ON s.id = d.order_id AND s.tenant_id = d.tenant_id
                  JOIN sys_store st ON st.id = s.store_id AND st.tenant_id = s.tenant_id
                  WHERE d.tenant_id = ? AND d.delivered_at >= ? AND d.delivered_at < ? AND""" + storeFilter + """
                  GROUP BY s.store_id, st.store_name ORDER BY revenue_cents DESC, cnt DESC
                  """
                : """
                  SELECT s.store_id, st.store_name, COUNT(*) AS cnt,
                         COALESCE(SUM(s.vehicle_sale_price_cents), 0) AS revenue_cents
                  FROM sal_order s
                  JOIN sys_store st ON st.id = s.store_id AND st.tenant_id = s.tenant_id
                  WHERE s.tenant_id = ? AND s.created_at >= ? AND s.created_at < ? AND s.status <> 'DRAFT' AND""" + storeFilter + """
                  GROUP BY s.store_id, st.store_name ORDER BY revenue_cents DESC, cnt DESC
                  """;
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : query.query(sql, current.tenantId(), range.startAt(), range.endExclusive())) {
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
        String scopeSql = scope.isSelf()
                ? " s.sales_consultant_id = " + scope.selfConsultantId()
                : support.storePredicate(scope, "d.store_id");
        String sql = """
                SELECT d.id, d.order_id, d.store_id, d.vehicle_unit_id, d.vin, d.delivered_at,
                       d.accounting_period, d.delivery_approval_id, d.certificate_handed_over,
                       s.order_no, s.vehicle_sale_price_cents, s.payment_method, s.order_mode,
                       s.order_no AS order_no_alias, s.created_at AS order_created_at,
                       s.customer_id, s.sales_consultant_id,
                       COALESCE(b.brand_name, '未分品牌') AS brand_name,
                       COALESCE(spu.spu_name, '未分车系') AS spu_name,
                       COALESCE(sku.sku_name, '未分配车型') AS sku_name,
                       (SELECT COALESCE(SUM(i.amount_cents), 0) FROM sal_order_item i
                         WHERE i.order_id = s.id AND i.is_gift = FALSE AND i.item_type <> 'VEHICLE') AS derivative_revenue_cents
                FROM sal_delivery_record d
                JOIN sal_order s ON s.id = d.order_id AND s.tenant_id = d.tenant_id
                LEFT JOIN veh_vehicle_unit u ON u.id = d.vehicle_unit_id AND u.tenant_id = d.tenant_id
                LEFT JOIN mst_vehicle_sku sku ON sku.id = u.vehicle_sku_id AND sku.tenant_id = d.tenant_id
                LEFT JOIN mst_vehicle_spu spu ON spu.id = sku.spu_id AND spu.tenant_id = d.tenant_id
                LEFT JOIN mst_brand b ON b.id = spu.brand_id AND b.tenant_id = d.tenant_id
                WHERE d.tenant_id = ? AND d.delivered_at >= ? AND d.delivered_at < ? AND""" + scopeSql
                + filterSql(brandId, spuId, skuId, "sku") + " ORDER BY d.delivered_at DESC, d.id DESC";
        return query.query(sql, baseArgs(scope, range, brandId, spuId, skuId));
    }

    private List<Map<String, Object>> orderFacts(AnalyticsSupport.Scope scope, AnalyticsSupport.DateRange range,
                                                  String brandId, String spuId, String skuId) {
        String scopeSql = scope.isSelf()
                ? " s.sales_consultant_id = " + scope.selfConsultantId()
                : support.storePredicate(scope, "s.store_id");
        String sql = """
                SELECT s.id, s.order_no, s.store_id, s.customer_id, s.sales_consultant_id,
                       s.vehicle_unit_id, s.vin, s.vehicle_sale_price_cents, s.status,
                       s.order_mode, s.payment_method, s.created_at, s.delivered_at,
                       COALESCE(b.brand_name, '未分品牌') AS brand_name,
                       COALESCE(spu.spu_name, '未分车系') AS spu_name,
                       COALESCE(sku.sku_name, '未分配车型') AS sku_name
                FROM sal_order s
                LEFT JOIN veh_vehicle_unit u ON u.id = s.vehicle_unit_id AND u.tenant_id = s.tenant_id
                LEFT JOIN mst_vehicle_sku sku ON sku.id = COALESCE(u.vehicle_sku_id, s.vehicle_sku_id) AND sku.tenant_id = s.tenant_id
                LEFT JOIN mst_vehicle_spu spu ON spu.id = sku.spu_id AND spu.tenant_id = s.tenant_id
                LEFT JOIN mst_brand b ON b.id = spu.brand_id AND b.tenant_id = s.tenant_id
                WHERE s.tenant_id = ? AND s.created_at >= ? AND s.created_at < ? AND s.status <> 'DRAFT' AND""" + scopeSql
                + filterSql(brandId, spuId, skuId, "sku") + " ORDER BY s.created_at DESC, s.id DESC";
        return query.query(sql, baseArgs(scope, range, brandId, spuId, skuId));
    }

    private String filterSql(String brandId, String spuId, String skuId, String skuAlias) {
        StringBuilder sql = new StringBuilder();
        if (brandId != null) {
            sql.append(" AND b.id = ").append(Long.parseLong(brandId));
        }
        if (spuId != null) {
            sql.append(" AND spu.id = ").append(Long.parseLong(spuId));
        }
        if (skuId != null) {
            sql.append(" AND ").append(skuAlias).append(".id = ").append(Long.parseLong(skuId));
        }
        return sql.toString();
    }

    private Object[] baseArgs(AnalyticsSupport.Scope scope, AnalyticsSupport.DateRange range,
                              String brandId, String spuId, String skuId) {
        List<Object> args = new ArrayList<>();
        args.add(currentTenant());
        args.add(range.startAt());
        args.add(range.endExclusive());
        return args.toArray();
    }

    private Object[] scopeArgs(AnalyticsSupport.Scope scope, AnalyticsSupport.DateRange range, String brandId) {
        return baseArgs(scope, range, brandId, null, null);
    }

    private long currentTenant() {
        return TenantContext.tenantId();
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
        String scopeSql = support.storePredicate(scope, "d.store_id");
        if (!scope.isSelf() && !scope.storeIds().isEmpty()) {
            Long deliveryValue = query.queryLong("""
                    SELECT COUNT(*) FROM sal_delivery_record d
                    WHERE d.tenant_id = ? AND d.delivered_at >= ? AND d.delivered_at < ? AND""" + scopeSql,
                    current.tenantId(), range.startAt(), range.endExclusive());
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
        String scopeSql = support.storePredicate(scope, "u.store_id");
        StringBuilder sql = new StringBuilder("""
                SELECT u.id, u.store_id, u.vin, u.vehicle_sku_id, u.purchase_price_cents, u.cert_status,
                       u.status, u.damage_status, u.pdi_status, u.locked_biz_type, u.locked_biz_id,
                       u.lock_expire_at, u.inbound_at,
                       COALESCE(b.brand_name, '未分品牌') AS brand_name,
                       COALESCE(spu.spu_name, '未分车系') AS spu_name,
                       COALESCE(sku.sku_name, '未分配车型') AS sku_name
                FROM veh_vehicle_unit u
                LEFT JOIN mst_vehicle_sku sku ON sku.id = u.vehicle_sku_id AND sku.tenant_id = u.tenant_id
                LEFT JOIN mst_vehicle_spu spu ON spu.id = sku.spu_id AND spu.tenant_id = u.tenant_id
                LEFT JOIN mst_brand b ON b.id = spu.brand_id AND b.tenant_id = u.tenant_id
                WHERE u.tenant_id = ? AND u.status <> 'DELIVERED' AND""" + scopeSql);
        List<Object> args = new ArrayList<>();
        args.add(current.tenantId());
        if (filter != null && filter.brandId() != null) {
            sql.append(" AND b.id = ?");
            args.add(filter.brandId());
        }
        if (filter != null && filter.spuId() != null) {
            sql.append(" AND spu.id = ?");
            args.add(filter.spuId());
        }
        if (filter != null && filter.skuId() != null) {
            sql.append(" AND sku.id = ?");
            args.add(filter.skuId());
        }
        sql.append(" ORDER BY u.inbound_at ASC, u.id ASC");
        List<Map<String, Object>> rows = new ArrayList<>();
        LocalDate today = LocalDate.now();
        for (Map<String, Object> source : query.query(sql.toString(), args.toArray())) {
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
        String storeFilter = support.storePredicate(scope, "u.store_id");
        String deliveryFilter = support.storePredicate(scope, "d.store_id");
        String sql = """
                SELECT COALESCE(stb.brand_id, 0) AS brand_id, COALESCE(b.brand_name, '未分品牌') AS brand_name,
                       (SELECT COUNT(*) FROM veh_vehicle_unit u
                         WHERE u.tenant_id = ? AND u.status <> 'DELIVERED'
                           AND COALESCE((SELECT spu.brand_id FROM mst_vehicle_sku sku
                                          JOIN mst_vehicle_spu spu ON spu.id = sku.spu_id
                                         WHERE sku.id = u.vehicle_sku_id), 0) = COALESCE(stb.brand_id, 0)
                           AND""" + storeFilter + """
                       ) AS stock_count,
                       (SELECT COUNT(*) FROM sal_delivery_record d
                          JOIN veh_vehicle_unit du ON du.id = d.vehicle_unit_id
                          LEFT JOIN mst_vehicle_sku dsku ON dsku.id = du.vehicle_sku_id
                          LEFT JOIN mst_vehicle_spu dspu ON dspu.id = dsku.spu_id
                         WHERE d.tenant_id = ? AND d.delivered_at >= ? AND d.delivered_at < ?
                           AND COALESCE(dspu.brand_id, 0) = COALESCE(stb.brand_id, 0)
                           AND""" + deliveryFilter + """
                       ) AS delivery_count
                FROM sys_store_brand stb
                JOIN mst_brand b ON b.id = stb.brand_id AND b.tenant_id = stb.tenant_id
                WHERE stb.tenant_id = ? AND stb.status = 'ACTIVE'
                  AND""" + support.storePredicate(scope, "stb.store_id") + """
                GROUP BY stb.brand_id, b.brand_name
                ORDER BY stock_count DESC
                """;
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : query.query(sql, current.tenantId(), current.tenantId(),
                range.startAt(), range.endExclusive(), current.tenantId())) {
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
            String storeFilter = support.storePredicate(scope, "cv.sold_store_id");
            Long totalVehicles = query.queryLong("""
                    SELECT COUNT(*) FROM mst_customer_vehicle cv
                    WHERE cv.tenant_id = ? AND""" + storeFilter, current.tenantId());
            List<Map<String, Object>> sourceRows = query.query("""
                    SELECT cv.source_type, COUNT(*) AS cnt FROM mst_customer_vehicle cv
                    WHERE cv.tenant_id = ? AND""" + storeFilter + " GROUP BY cv.source_type",
                    current.tenantId());
            for (Map<String, Object> row : sourceRows) {
                long cnt = support.toLong(row.get("cnt"));
                Map<String, Object> mapped = new LinkedHashMap<>();
                mapped.put("sourceType", row.get("source_type"));
                mapped.put("count", cnt);
                mapped.put("ratio", support.ratio(cnt, totalVehicles == null ? 0L : totalVehicles));
                sourceDistribution.add(mapped);
            }
            List<Map<String, Object>> brandRows = query.query("""
                    SELECT COALESCE(cv.brand_name, '未分品牌') AS brand_name, COUNT(*) AS cnt
                    FROM mst_customer_vehicle cv
                    WHERE cv.tenant_id = ? AND""" + storeFilter + " GROUP BY COALESCE(cv.brand_name, '未分品牌') ORDER BY cnt DESC",
                    current.tenantId());
            for (Map<String, Object> row : brandRows) {
                Map<String, Object> mapped = new LinkedHashMap<>();
                mapped.put("brandName", row.get("brand_name"));
                mapped.put("count", support.toLong(row.get("cnt")));
                brandDistribution.add(mapped);
            }
            multiVehicleCustomers = queryLong("""
                    SELECT COUNT(*) FROM (
                        SELECT cv.customer_id FROM mst_customer_vehicle cv
                        WHERE cv.tenant_id = ? AND""" + storeFilter + """
                        GROUP BY cv.customer_id HAVING COUNT(*) >= 2
                    ) multi
                    """, current.tenantId());
            repeatCustomers = queryLong("""
                    SELECT COUNT(DISTINCT s.customer_id) FROM sal_order s
                    WHERE s.tenant_id = ? AND s.status = 'DELIVERED' AND""" + support.storePredicate(scope, "s.store_id"),
                    current.tenantId());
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
            String sql = """
                    SELECT DISTINCT c.id, c.customer_no, c.customer_name, c.created_at,
                           (SELECT COUNT(*) FROM mst_customer_vehicle cv WHERE cv.tenant_id = c.tenant_id AND cv.customer_id = c.id) AS vehicle_count
                    FROM sal_order s
                    JOIN mst_customer c ON c.id = s.customer_id AND c.tenant_id = s.tenant_id
                    WHERE s.tenant_id = ? AND s.sales_consultant_id = ? AND s.status <> 'DRAFT'
                    ORDER BY c.id
                    """;
            return mapCustomerRows(query.query(sql, tenantId, scope.selfConsultantId()));
        }
        StringBuilder sql = new StringBuilder("""
                SELECT c.id, c.customer_no, c.customer_name, c.created_at,
                       (SELECT COUNT(*) FROM mst_customer_vehicle cv
                         WHERE cv.tenant_id = c.tenant_id AND cv.customer_id = c.id) AS vehicle_count
                FROM mst_customer c
                WHERE c.tenant_id = ? AND c.created_at >= ? AND c.created_at < ?
                """);
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(range.startAt());
        args.add(range.endExclusive());
        if (filter != null && filter.brandId() != null) {
            sql.append(" AND EXISTS (SELECT 1 FROM mst_customer_vehicle cv WHERE cv.tenant_id = c.tenant_id AND cv.customer_id = c.id AND cv.brand_name = (SELECT brand_name FROM mst_brand WHERE id = ?))");
            args.add(filter.brandId());
        }
        sql.append(" ORDER BY c.created_at DESC, c.id DESC");
        return mapCustomerRows(query.query(sql.toString(), args.toArray()));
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
        Map<String, Object> cost = query.queryForMap("""
                SELECT COALESCE(SUM(CASE WHEN direction = 'DEDUCT' THEN -amount_cents ELSE amount_cents END), 0) AS dynamic_cost,
                       COALESCE(SUM(CASE WHEN accounting_period <= ? AND direction = 'DEDUCT' THEN -amount_cents
                                         WHEN accounting_period <= ? THEN amount_cents ELSE 0 END), 0) AS snapshot_cost
                FROM fin_vehicle_cost_item WHERE tenant_id = ? AND vehicle_unit_id = ?
                """, deliveryPeriod, deliveryPeriod, tenantId, vehicleUnitId);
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

    private long queryLong(String sql, Object... args) {
        Long value = query.queryLong(sql, args);
        return value == null ? 0L : value;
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
