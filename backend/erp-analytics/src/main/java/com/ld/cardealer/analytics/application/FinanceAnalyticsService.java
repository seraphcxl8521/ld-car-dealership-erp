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
public class FinanceAnalyticsService {

    private final AnalyticsSupport support;
    private final AnalyticsQueryExecutor query;
    private final AnalyticsCache cache;
    private final AnalyticsReadModelMapper readModelMapper;

    public FinanceAnalyticsService(AnalyticsSupport support, AnalyticsQueryExecutor query,
                                   AnalyticsCache cache, AnalyticsReadModelMapper readModelMapper) {
        this.support = support;
        this.query = query;
        this.cache = cache;
        this.readModelMapper = readModelMapper;
    }

    public AnalyticsModels.FinanceProfitResponse profit(AnalyticsModels.AnalyticsFilter filter) {
        TenantContext.CurrentUser current = support.requireFinanceViewerWithReturn();
        AnalyticsSupport.Scope scope = support.resolveScope(current, filter, true);
        AnalyticsSupport.DateRange range = support.resolveDateRange(filter);
        String marginCaliber = support.normalizedMarginCaliber(filter == null ? null : filter.marginCaliber());
        boolean consolidated = filter != null && Boolean.TRUE.equals(filter.consolidated());
        Map<String, Object> fingerprint = new LinkedHashMap<>();
        fingerprint.put("range", range);
        fingerprint.put("marginCaliber", marginCaliber);
        fingerprint.put("consolidated", consolidated);
        fingerprint.put("scope", scope);
        fingerprint.put("brandId", filter == null ? null : filter.brandId());
        fingerprint.put("cost", support.costFlag(current));
        return cache.getOrCompute("FINANCE_PROFIT", fingerprint,
                AnalyticsModels.FinanceProfitResponse.class,
                () -> buildProfit(current, scope, range, marginCaliber, consolidated, filter));
    }

    public AnalyticsModels.FinanceCashflowResponse cashflow(AnalyticsModels.AnalyticsFilter filter) {
        TenantContext.CurrentUser current = support.requireFinanceViewerWithReturn();
        AnalyticsSupport.Scope scope = support.resolveScope(current, filter, true);
        AnalyticsSupport.DateRange range = support.resolveDateRange(filter);
        boolean consolidated = filter != null && Boolean.TRUE.equals(filter.consolidated());
        Map<String, Object> fingerprint = new LinkedHashMap<>();
        fingerprint.put("range", range);
        fingerprint.put("scope", scope);
        fingerprint.put("consolidated", consolidated);
        return cache.getOrCompute("FINANCE_CASHFLOW", fingerprint,
                AnalyticsModels.FinanceCashflowResponse.class,
                () -> buildCashflow(current, scope, range, consolidated));
    }

    public AnalyticsModels.FinanceRiskResponse risk(AnalyticsModels.AnalyticsFilter filter) {
        TenantContext.CurrentUser current = support.requireFinanceViewerWithReturn();
        AnalyticsSupport.Scope scope = support.resolveScope(current, filter, true);
        AnalyticsSupport.DateRange range = support.resolveDateRange(filter);
        boolean consolidated = filter != null && Boolean.TRUE.equals(filter.consolidated());
        Map<String, Object> fingerprint = new LinkedHashMap<>();
        fingerprint.put("range", range);
        fingerprint.put("scope", scope);
        fingerprint.put("consolidated", consolidated);
        return cache.getOrCompute("FINANCE_RISK", fingerprint,
                AnalyticsModels.FinanceRiskResponse.class,
                () -> buildRisk(current, scope, range, consolidated));
    }

    public AnalyticsModels.FinanceComplianceResponse compliance(AnalyticsModels.AnalyticsFilter filter) {
        TenantContext.CurrentUser current = support.requireFinanceViewerWithReturn();
        AnalyticsSupport.Scope scope = support.resolveScope(current, filter, true);
        AnalyticsSupport.DateRange range = support.resolveDateRange(filter);
        Map<String, Object> fingerprint = new LinkedHashMap<>();
        fingerprint.put("range", range);
        fingerprint.put("scope", scope);
        return cache.getOrCompute("FINANCE_COMPLIANCE", fingerprint,
                AnalyticsModels.FinanceComplianceResponse.class,
                () -> buildCompliance(current, scope, range));
    }

    public AnalyticsModels.DrilldownResponse drilldown(String drillType, AnalyticsModels.AnalyticsFilter filter) {
        TenantContext.CurrentUser current = support.requireFinanceViewerWithReturn();
        if (drillType == null || drillType.isBlank()) {
            throw BizException.badRequest("drillType is required");
        }
        String type = drillType.trim().toUpperCase();
        AnalyticsSupport.Scope scope = support.resolveScope(current, filter, true);
        AnalyticsSupport.DateRange range = support.resolveDateRange(filter);
        String marginCaliber = support.normalizedMarginCaliber(filter == null ? null : filter.marginCaliber());
        boolean consolidated = filter != null && Boolean.TRUE.equals(filter.consolidated());
        List<Map<String, Object>> rows = switch (type) {
            case "NEGATIVE_MARGIN", "LOW_MARGIN", "MARGIN_VEHICLES" ->
                    marginVehicles(current, scope, range, marginCaliber, consolidated, type);
            case "SPECIAL_DELIVERY", "SPECIAL_DELIVERY_EXPOSURE" ->
                    specialDeliveryRows(current, scope, range, consolidated);
            case "RECONCILIATION_DIFF", "RECONCILIATION_DIFFS" ->
                    reconciliationDiffRows(current, scope, range);
            case "RECEIVABLES", "AR_AGING" -> receivableRows(current, scope, range, consolidated);
            default -> throw BizException.badRequest("Unsupported finance drillType: " + drillType);
        };
        return new AnalyticsModels.DrilldownResponse(type, "DELIVERY", marginCaliber, rows.size(), rows);
    }

    private AnalyticsModels.FinanceProfitResponse buildProfit(TenantContext.CurrentUser current,
                                                               AnalyticsSupport.Scope scope,
                                                               AnalyticsSupport.DateRange range,
                                                               String marginCaliber,
                                                               boolean consolidated,
                                                               AnalyticsModels.AnalyticsFilter filter) {
        List<Map<String, Object>> vehicles = marginVehicles(current, scope, range, marginCaliber,
                consolidated, "ALL");
        long totalRevenue = 0;
        long totalSnapshotCost = 0;
        long totalDynamicCost = 0;
        long rebate = 0;
        long negativeCount = 0;
        long lowMarginCount = 0;
        Map<String, Long> costByType = new LinkedHashMap<>();
        Map<String, Map<String, Object>> brandAgg = new LinkedHashMap<>();
        Map<String, Map<String, Object>> storeAgg = new LinkedHashMap<>();
        for (Map<String, Object> vehicle : vehicles) {
            long revenue = support.toLong(vehicle.get("revenueCents"));
            long snapshotCost = support.toLong(vehicle.get("snapshotCostCents"));
            long dynamicCost = support.toLong(vehicle.get("dynamicCostCents"));
            long margin = "DYNAMIC".equals(marginCaliber)
                    ? support.toLong(vehicle.get("dynamicGrossMarginCents"))
                    : support.toLong(vehicle.get("snapshotGrossMarginCents"));
            totalRevenue += revenue;
            totalSnapshotCost += snapshotCost;
            totalDynamicCost += dynamicCost;
            rebate += support.toLong(vehicle.get("rebateDeductionCents"));
            if (margin < 0) {
                negativeCount++;
            } else if (revenue > 0 && margin * 100L < revenue * 2L) {
                lowMarginCount++;
            }
            String brandName = String.valueOf(vehicle.get("brandName"));
            Map<String, Object> brand = brandAgg.computeIfAbsent(brandName, key -> {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("brandName", key);
                row.put("count", 0L);
                row.put("revenueCents", 0L);
                row.put("grossMarginCents", 0L);
                return row;
            });
            brand.put("count", support.toLong(brand.get("count")) + 1);
            brand.put("revenueCents", support.toLong(brand.get("revenueCents")) + revenue);
            brand.put("grossMarginCents", support.toLong(brand.get("grossMarginCents")) + margin);
            String storeName = String.valueOf(vehicle.get("storeName"));
            Map<String, Object> store = storeAgg.computeIfAbsent(storeName, key -> {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("storeName", key);
                row.put("count", 0L);
                row.put("revenueCents", 0L);
                row.put("grossMarginCents", 0L);
                return row;
            });
            store.put("count", support.toLong(store.get("count")) + 1);
            store.put("revenueCents", support.toLong(store.get("revenueCents")) + revenue);
            store.put("grossMarginCents", support.toLong(store.get("grossMarginCents")) + margin);
            for (Map<String, Object> cost : costItems(current.tenantId(), support.toLong(vehicle.get("vehicleId")))) {
                String type = String.valueOf(cost.get("cost_type"));
                long signed = "DEDUCT".equals(cost.get("direction"))
                        ? -support.toLong(cost.get("amount_cents"))
                        : support.toLong(cost.get("amount_cents"));
                costByType.merge(type, signed, Long::sum);
            }
        }
        long snapshotMargin = totalRevenue - totalSnapshotCost;
        long dynamicMargin = totalRevenue - totalDynamicCost;
        long activeMargin = "DYNAMIC".equals(marginCaliber) ? dynamicMargin : snapshotMargin;
        long activeCost = "DYNAMIC".equals(marginCaliber) ? totalDynamicCost : totalSnapshotCost;
        List<AnalyticsModels.MetricValue> metrics = new ArrayList<>();
        metrics.add(metric("DELIVERY_REVENUE", "交车收入", "元", totalRevenue, null, null, marginCaliber));
        metrics.add(metric("GROSS_MARGIN_CENTS", "总毛利", "元", activeMargin, null, null, marginCaliber));
        metrics.add(metric("GROSS_MARGIN_RATE", "综合毛利率", "%", null,
                support.ratio(activeMargin, totalRevenue), null, marginCaliber));
        metrics.add(metric("SNAPSHOT_GROSS_MARGIN", "快照毛利", "元", snapshotMargin, null, null, "SNAPSHOT"));
        metrics.add(metric("DYNAMIC_GROSS_MARGIN", "动态累计毛利", "元", dynamicMargin, null, null, "DYNAMIC"));
        metrics.add(metric("REBATE_CONTRIBUTION", "返利贡献额", "元", rebate, null, null, "DYNAMIC"));
        metrics.add(metric("AVG_UNIT_MARGIN", "单车平均毛利", "元", null,
                vehicles.isEmpty() ? null : round(activeMargin / 100.0 / vehicles.size(), 2),
                (long) vehicles.size(), marginCaliber));
        metrics.add(metric("NEGATIVE_MARGIN_COUNT", "负毛利台数", "台", null, null, negativeCount, marginCaliber));
        metrics.add(metric("LOW_MARGIN_COUNT", "低毛利预警（<2%）", "台", null, null, lowMarginCount, marginCaliber));

        List<AnalyticsModels.TrendPoint> trend = new ArrayList<>();
        boolean trendFromSummary = false;
        if (!scope.storeIds().isEmpty() && !consolidated && filter != null
                && filter.brandId() == null && range.isFullMonth()) {
            String storeIds = scope.storeIds().stream().map(String::valueOf).reduce((a, b) -> a + "," + b).orElse("-1");
            List<Map<String, Object>> monthlyRows = readModelMapper.monthlyFinanceByPeriod(
                    current.tenantId(), YearMonth.from(range.start()).toString(),
                    YearMonth.from(range.end()).toString(), storeIds);
            if (!monthlyRows.isEmpty()) {
                trendFromSummary = true;
                for (Map<String, Object> row : monthlyRows) {
                    String period = String.valueOf(row.get("accounting_period"));
                    long revenue = support.toLong(row.get("delivery_revenue_cents"));
                    long margin = "DYNAMIC".equals(marginCaliber)
                            ? support.toLong(row.get("dynamic_gross_margin_cents"))
                            : support.toLong(row.get("snapshot_gross_margin_cents"));
                    trend.add(new AnalyticsModels.TrendPoint(period, 0, 0,
                            support.toLong(row.get("delivery_count")), revenue, 0, 0, margin,
                            support.ratio(margin, revenue)));
                }
            }
        }
        if (!trendFromSummary) {
            Map<String, List<Map<String, Object>>> byPeriod = new LinkedHashMap<>();
            for (Map<String, Object> vehicle : vehicles) {
                LocalDateTime deliveredAt = support.toDateTime(vehicle.get("deliveredAt"));
                String key = deliveredAt == null ? range.month() : YearMonth.from(deliveredAt).toString();
                byPeriod.computeIfAbsent(key, ignored -> new ArrayList<>()).add(vehicle);
            }
            for (YearMonth month = YearMonth.from(range.start()); !month.isAfter(YearMonth.from(range.end()));
                 month = month.plusMonths(1)) {
                List<Map<String, Object>> periodRows = byPeriod.getOrDefault(month.toString(), List.of());
                long revenue = 0;
                long margin = 0;
                for (Map<String, Object> row : periodRows) {
                    revenue += support.toLong(row.get("revenueCents"));
                    margin += "DYNAMIC".equals(marginCaliber)
                            ? support.toLong(row.get("dynamicGrossMarginCents"))
                            : support.toLong(row.get("snapshotGrossMarginCents"));
                }
                trend.add(new AnalyticsModels.TrendPoint(month.toString(), 0, 0, periodRows.size(), revenue,
                        0, 0, margin, support.ratio(margin, revenue)));
            }
        }
        List<Map<String, Object>> brandRanking = new ArrayList<>(brandAgg.values());
        brandRanking.forEach(row -> row.put("grossMarginRate",
                support.ratio(support.toLong(row.get("grossMarginCents")), support.toLong(row.get("revenueCents")))));
        brandRanking.sort((a, b) -> Long.compare(support.toLong(b.get("grossMarginCents")),
                support.toLong(a.get("grossMarginCents"))));
        List<Map<String, Object>> storeRanking = new ArrayList<>(storeAgg.values());
        storeRanking.forEach(row -> row.put("grossMarginRate",
                support.ratio(support.toLong(row.get("grossMarginCents")), support.toLong(row.get("revenueCents")))));
        storeRanking.sort((a, b) -> Long.compare(support.toLong(b.get("grossMarginCents")),
                support.toLong(a.get("grossMarginCents"))));
        if (consolidated && storeRanking.size() > 1) {
            storeRanking = List.of(storeRanking.getFirst());
        }
        List<Map<String, Object>> costStructure = new ArrayList<>();
        for (Map.Entry<String, Long> entry : costByType.entrySet()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("costType", entry.getKey());
            row.put("amountCents", entry.getValue());
            row.put("ratio", activeCost == 0 ? null : round(entry.getValue() / (double) activeCost, 6));
            costStructure.add(row);
        }
        List<Map<String, Object>> alerts = vehicles.stream().filter(row -> {
            long margin = "DYNAMIC".equals(marginCaliber)
                    ? support.toLong(row.get("dynamicGrossMarginCents"))
                    : support.toLong(row.get("snapshotGrossMarginCents"));
            long revenue = support.toLong(row.get("revenueCents"));
            return margin < 0 || (revenue > 0 && margin * 100L < revenue * 2L);
        }).toList();
        return new AnalyticsModels.FinanceProfitResponse(marginCaliber, consolidated, metrics, trend,
                brandRanking, storeRanking, costStructure, alerts, vehicles);
    }

    private List<Map<String, Object>> marginVehicles(TenantContext.CurrentUser current,
                                                     AnalyticsSupport.Scope scope,
                                                     AnalyticsSupport.DateRange range,
                                                     String marginCaliber, boolean consolidated,
                                                     String drillType) {
        String storeFilter = scope.storeIds().isEmpty() ? "1 = 0" : support.storePredicate(scope, "d.store_id");
        String sql = """
                SELECT d.id AS delivery_id, d.order_id, d.store_id, st.store_name, d.vehicle_unit_id,
                       d.vin, d.delivered_at, d.accounting_period, d.delivery_approval_id,
                       d.certificate_handed_over, s.order_no, s.vehicle_sale_price_cents,
                       s.customer_id, s.sales_consultant_id,
                       COALESCE(b.brand_name, '未分品牌') AS brand_name,
                       COALESCE(spu.spu_name, '未分车系') AS spu_name,
                       COALESCE(sku.sku_name, '未分配车型') AS sku_name,
                       (SELECT COALESCE(SUM(i.amount_cents), 0) FROM sal_order_item i
                         WHERE i.order_id = s.id AND i.is_gift = FALSE AND i.item_type <> 'VEHICLE') AS derivative_cents,
                       (SELECT COALESCE(SUM(CASE WHEN c.direction = 'DEDUCT' THEN -c.amount_cents ELSE c.amount_cents END), 0)
                          FROM fin_vehicle_cost_item c
                         WHERE c.tenant_id = d.tenant_id AND c.vehicle_unit_id = d.vehicle_unit_id
                           AND c.accounting_period <= d.accounting_period) AS snapshot_cost_cents,
                       (SELECT COALESCE(SUM(CASE WHEN c.direction = 'DEDUCT' THEN -c.amount_cents ELSE c.amount_cents END), 0)
                          FROM fin_vehicle_cost_item c
                         WHERE c.tenant_id = d.tenant_id AND c.vehicle_unit_id = d.vehicle_unit_id) AS dynamic_cost_cents,
                       (SELECT COALESCE(SUM(c.amount_cents), 0) FROM fin_vehicle_cost_item c
                         WHERE c.tenant_id = d.tenant_id AND c.vehicle_unit_id = d.vehicle_unit_id
                           AND c.cost_type = 'OEM_REBATE' AND c.direction = 'DEDUCT') AS rebate_cents
                FROM sal_delivery_record d
                JOIN sal_order s ON s.id = d.order_id AND s.tenant_id = d.tenant_id
                JOIN sys_store st ON st.id = d.store_id AND st.tenant_id = d.tenant_id
                LEFT JOIN veh_vehicle_unit u ON u.id = d.vehicle_unit_id AND u.tenant_id = d.tenant_id
                LEFT JOIN mst_vehicle_sku sku ON sku.id = u.vehicle_sku_id AND sku.tenant_id = d.tenant_id
                LEFT JOIN mst_vehicle_spu spu ON spu.id = sku.spu_id AND spu.tenant_id = d.tenant_id
                LEFT JOIN mst_brand b ON b.id = spu.brand_id AND b.tenant_id = d.tenant_id
                WHERE d.tenant_id = ? AND d.delivered_at >= ? AND d.delivered_at < ? AND""" + storeFilter + """
                ORDER BY d.delivered_at DESC, d.id DESC
                """;
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> source : query.query(sql, current.tenantId(),
                range.startAt(), range.endExclusive())) {
            long revenue = support.toLong(source.get("vehicle_sale_price_cents"))
                    + support.toLong(source.get("derivative_cents"));
            long snapshotCost = support.toLong(source.get("snapshot_cost_cents"));
            long dynamicCost = support.toLong(source.get("dynamic_cost_cents"));
            long snapshotMargin = revenue - snapshotCost;
            long dynamicMargin = revenue - dynamicCost;
            long activeMargin = "DYNAMIC".equals(marginCaliber) ? dynamicMargin : snapshotMargin;
            if ("NEGATIVE_MARGIN".equals(drillType) && activeMargin >= 0) {
                continue;
            }
            if ("LOW_MARGIN".equals(drillType)
                    && !(activeMargin >= 0 && revenue > 0 && activeMargin * 100L < revenue * 2L)) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("deliveryId", source.get("delivery_id"));
            row.put("orderId", source.get("order_id"));
            row.put("orderNo", source.get("order_no"));
            row.put("storeId", source.get("store_id"));
            row.put("storeName", source.get("store_name"));
            row.put("vehicleId", source.get("vehicle_unit_id"));
            row.put("vin", source.get("vin"));
            row.put("deliveredAt", source.get("delivered_at"));
            row.put("accountingPeriod", source.get("accounting_period"));
            row.put("deliveryApprovalId", source.get("delivery_approval_id"));
            row.put("certificateHandedOver", source.get("certificate_handed_over"));
            row.put("brandName", source.get("brand_name"));
            row.put("spuName", source.get("spu_name"));
            row.put("skuName", source.get("sku_name"));
            row.put("revenueCents", revenue);
            row.put("snapshotCostCents", snapshotCost);
            row.put("snapshotGrossMarginCents", snapshotMargin);
            row.put("dynamicCostCents", dynamicCost);
            row.put("dynamicGrossMarginCents", dynamicMargin);
            row.put("rebateDeductionCents", support.toLong(source.get("rebate_cents")));
            row.put("grossMarginCents", activeMargin);
            row.put("grossMarginRate", support.ratio(activeMargin, revenue));
            row.put("marginCaliber", marginCaliber);
            row.put("negativeMargin", activeMargin < 0);
            row.put("lowMargin", activeMargin >= 0 && revenue > 0 && activeMargin * 100L < revenue * 2L);
            row.put("costVisible", current.canViewVehicleCost());
            row.put("costItems", costItems(current.tenantId(), support.toLong(source.get("vehicle_unit_id"))));
            result.add(row);
        }
        return result;
    }

    private List<Map<String, Object>> costItems(long tenantId, long vehicleUnitId) {
        return query.query("""
                SELECT id, cost_type, direction, amount_cents, accounting_period, biz_type, biz_id, remark, biz_occurred_at
                FROM fin_vehicle_cost_item
                WHERE tenant_id = ? AND vehicle_unit_id = ?
                ORDER BY accounting_period, id
                """, tenantId, vehicleUnitId);
    }

    private AnalyticsModels.FinanceCashflowResponse buildCashflow(TenantContext.CurrentUser current,
                                                                   AnalyticsSupport.Scope scope,
                                                                   AnalyticsSupport.DateRange range,
                                                                   boolean consolidated) {
        String storeFilter = support.storePredicate(scope, "t.store_id");
        String sql = """
                SELECT t.direction, t.pay_channel, COALESCE(SUM(t.amount_cents), 0) AS amount_cents, COUNT(*) AS cnt
                FROM fin_payment_txn t
                WHERE t.tenant_id = ? AND t.occurred_at >= ? AND t.occurred_at < ? AND""" + storeFilter + """
                GROUP BY t.direction, t.pay_channel
                """;
        long received = 0;
        long paid = 0;
        Map<String, Long> channelTotals = new LinkedHashMap<>();
        Map<String, Long> channelCounts = new LinkedHashMap<>();
        for (Map<String, Object> row : query.query(sql, current.tenantId(),
                range.startAt(), range.endExclusive())) {
            long amount = support.toLong(row.get("amount_cents"));
            if ("IN".equals(row.get("direction"))) {
                received += amount;
                String channel = String.valueOf(row.get("pay_channel"));
                channelTotals.merge(channel, amount, Long::sum);
                channelCounts.merge(channel, support.toLong(row.get("cnt")), Long::sum);
            } else {
                paid += amount;
            }
        }
        List<Map<String, Object>> channelDistribution = new ArrayList<>();
        for (Map.Entry<String, Long> entry : channelTotals.entrySet()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("payChannel", entry.getKey());
            row.put("amountCents", entry.getValue());
            row.put("count", channelCounts.getOrDefault(entry.getKey(), 0L));
            row.put("ratio", support.ratio(entry.getValue().longValue(), received));
            channelDistribution.add(row);
        }
        Map<String, Object> pendingSummary = query.queryForMap("""
                SELECT COUNT(*) AS cnt, COALESCE(SUM(po.amount_cents), 0) AS amount_cents
                FROM fin_payment_order po
                WHERE po.tenant_id = ? AND po.status = 'PENDING_CASHIER_CONFIRM'
                  AND po.created_at >= ? AND po.created_at < ? AND""" + support.storePredicate(scope, "po.store_id"),
                current.tenantId(), range.startAt(), range.endExclusive());
        List<Map<String, Object>> pendingReviews = new ArrayList<>();
        for (Map<String, Object> source : query.query("""
                SELECT po.id, po.pay_order_no, po.store_id, po.ar_id, po.biz_type, po.biz_id,
                       po.pay_channel, po.amount_cents, po.status, po.voucher_note, po.created_at
                FROM fin_payment_order po
                WHERE po.tenant_id = ? AND po.status = 'PENDING_CASHIER_CONFIRM'
                  AND po.created_at >= ? AND po.created_at < ? AND""" + support.storePredicate(scope, "po.store_id")
                + " ORDER BY po.created_at ASC",
                current.tenantId(), range.startAt(), range.endExclusive())) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("paymentOrderId", source.get("id"));
            row.put("payOrderNo", source.get("pay_order_no"));
            row.put("storeId", source.get("store_id"));
            row.put("arId", source.get("ar_id"));
            row.put("bizType", source.get("biz_type"));
            row.put("bizId", source.get("biz_id"));
            row.put("payChannel", source.get("pay_channel"));
            row.put("amountCents", support.toLong(source.get("amount_cents")));
            row.put("createdAt", source.get("created_at"));
            LocalDateTime createdAt = support.toDateTime(source.get("created_at"));
            Long hours = createdAt == null ? 0L : Math.max(0L, ChronoUnit.HOURS.between(createdAt, LocalDateTime.now()));
            row.put("pendingHours", hours);
            row.put("overdue24h", hours > 24);
            pendingReviews.add(row);
        }
        long overdueCount = pendingReviews.stream().filter(row -> Boolean.TRUE.equals(row.get("overdue24h"))).count();
        long overdueAmount = pendingReviews.stream().filter(row -> Boolean.TRUE.equals(row.get("overdue24h")))
                .mapToLong(row -> support.toLong(row.get("amountCents"))).sum();
        Map<String, Object> refundSummary = query.queryForMap("""
                SELECT COUNT(*) AS cnt, COALESCE(SUM(r.refund_cents), 0) AS refund_cents,
                       COALESCE(SUM(r.penalty_cents), 0) AS penalty_cents
                FROM fin_refund_order r
                WHERE r.tenant_id = ? AND r.status = 'SUCCESS'
                  AND COALESCE(r.refunded_at, r.created_at) >= ? AND COALESCE(r.refunded_at, r.created_at) < ?
                  AND""" + support.storePredicate(scope, "r.store_id"),
                current.tenantId(), range.startAt(), range.endExclusive());
        List<Map<String, Object>> refunds = new ArrayList<>();
        for (Map<String, Object> source : query.query("""
                SELECT r.id, r.refund_no, r.store_id, r.biz_type, r.biz_id, r.refund_cents,
                       r.penalty_cents, r.penalty_cents > 0 AS has_penalty, r.status, r.refunded_at,
                       r.created_at, r.accounting_period
                FROM fin_refund_order r
                WHERE r.tenant_id = ? AND r.status = 'SUCCESS'
                  AND COALESCE(r.refunded_at, r.created_at) >= ? AND COALESCE(r.refunded_at, r.created_at) < ?
                  AND""" + support.storePredicate(scope, "r.store_id") + " ORDER BY r.created_at DESC",
                current.tenantId(), range.startAt(), range.endExclusive())) {
            Map<String, Object> row = new LinkedHashMap<>(source);
            row.put("refundCents", support.toLong(source.get("refund_cents")));
            row.put("penaltyCents", support.toLong(source.get("penalty_cents")));
            refunds.add(row);
        }
        long refundTotal = support.toLong(refundSummary.get("refund_cents"));
        long penaltyTotal = support.toLong(refundSummary.get("penalty_cents"));
        List<AnalyticsModels.MetricValue> metrics = new ArrayList<>();
        metrics.add(metric("RECEIVED_CENTS", "实收总额", "元", received, null, null, "PERIOD"));
        metrics.add(metric("PAID_CENTS", "实付总额", "元", paid, null, null, "PERIOD"));
        metrics.add(metric("NET_CASHFLOW_CENTS", "净现金流", "元", received - paid, null, null, "PERIOD"));
        metrics.add(metric("PENDING_REVIEW_COUNT", "待出纳复核", "笔", null, null,
                support.toLong(pendingSummary.get("cnt")), "CURRENT"));
        metrics.add(metric("PENDING_REVIEW_CENTS", "待复核在途金额", "元",
                support.toLong(pendingSummary.get("amount_cents")), null, null, "CURRENT"));
        metrics.add(metric("PENDING_OVERDUE_24H_COUNT", "超24h未复核", "笔", null, null, overdueCount, "CURRENT"));
        metrics.add(metric("PENDING_OVERDUE_24H_CENTS", "超24h在途金额", "元", overdueAmount, null, null, "CURRENT"));
        metrics.add(metric("REFUND_CENTS", "退款总额", "元", refundTotal, null, null, "PERIOD"));
        metrics.add(metric("REFUND_RATE", "退款率", "%", null, support.ratio(refundTotal, received), null, "PERIOD"));
        metrics.add(metric("PENALTY_RETAINED_CENTS", "违约金留存", "元", penaltyTotal, null, null, "PERIOD"));
        return new AnalyticsModels.FinanceCashflowResponse(metrics, channelDistribution, pendingReviews, refunds);
    }

    private AnalyticsModels.FinanceRiskResponse buildRisk(TenantContext.CurrentUser current,
                                                           AnalyticsSupport.Scope scope,
                                                           AnalyticsSupport.DateRange range,
                                                           boolean consolidated) {
        List<Map<String, Object>> receivables = receivableRows(current, scope, range, consolidated);
        long unpaid = 0;
        long[] buckets = new long[5];
        LocalDate today = LocalDate.now();
        for (Map<String, Object> row : receivables) {
            long outstanding = support.toLong(row.get("outstandingCents"));
            unpaid += outstanding;
            LocalDate created = support.toDate(row.get("createdAt"));
            long days = created == null ? 0L : Math.max(0L, ChronoUnit.DAYS.between(created, today));
            if (days <= 30) {
                buckets[0] += outstanding;
            } else if (days <= 60) {
                buckets[1] += outstanding;
            } else if (days <= 90) {
                buckets[2] += outstanding;
            } else if (days <= 180) {
                buckets[3] += outstanding;
            } else {
                buckets[4] += outstanding;
            }
        }
        List<Map<String, Object>> agingBuckets = new ArrayList<>();
        String[] labels = {"0-30", "31-60", "61-90", "91-180", "180+"};
        for (int i = 0; i < labels.length; i++) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("bucket", labels[i]);
            row.put("amountCents", buckets[i]);
            row.put("ratio", support.ratio(buckets[i], unpaid));
            agingBuckets.add(row);
        }
        List<Map<String, Object>> exposureRows = specialDeliveryRows(current, scope, range, consolidated);
        long specialCount = 0;
        long specialOutstanding = 0;
        long loanOutstanding = 0;
        long certDeferredCount = 0;
        long maxCertDelayDays = 0;
        for (Map<String, Object> row : exposureRows) {
            boolean hasApproval = row.get("deliveryApprovalId") != null;
            if (hasApproval) {
                specialCount++;
                specialOutstanding += support.toLong(row.get("outstandingCents"));
                loanOutstanding += support.toLong(row.get("loanOutstandingCents"));
            }
            if (Boolean.FALSE.equals(row.get("certificateHandedOver"))) {
                certDeferredCount++;
                LocalDateTime deliveredAt = support.toDateTime(row.get("deliveredAt"));
                if (deliveredAt != null) {
                    maxCertDelayDays = Math.max(maxCertDelayDays, ChronoUnit.DAYS.between(deliveredAt, LocalDateTime.now()));
                }
            }
        }
        List<AnalyticsModels.MetricValue> metrics = new ArrayList<>();
        metrics.add(metric("RECEIVABLE_OUTSTANDING", "应收未收总额", "元", unpaid, null, null, "CURRENT"));
        metrics.add(metric("SPECIAL_DELIVERY_COUNT", "特批尾款未结台数", "台", null, null, specialCount, "CURRENT"));
        metrics.add(metric("SPECIAL_DELIVERY_OUTSTANDING", "特批尾款未结敞口", "元", specialOutstanding, null, null, "CURRENT"));
        metrics.add(metric("SPECIAL_DELIVERY_LOAN_OUTSTANDING", "按揭尾款未结敞口", "元", loanOutstanding, null, null, "CURRENT"));
        metrics.add(metric("CERT_DEFERRED_COUNT", "合格证延期未交台数", "台", null, null, certDeferredCount, "CURRENT"));
        metrics.add(metric("CERT_DEFERRED_MAX_DAYS", "合格证最长延期天数", "天", null, null, maxCertDelayDays, "CURRENT"));
        return new AnalyticsModels.FinanceRiskResponse(metrics, agingBuckets, receivables, exposureRows);
    }

    private List<Map<String, Object>> receivableRows(TenantContext.CurrentUser current,
                                                     AnalyticsSupport.Scope scope,
                                                     AnalyticsSupport.DateRange range,
                                                     boolean consolidated) {
        String sql = """
                SELECT r.id, r.store_id, r.ar_no, r.biz_type, r.biz_id, r.payer_name,
                       r.fee_category, r.receivable_cents, r.received_cents, r.status, r.created_at,
                       (r.receivable_cents - r.received_cents) AS outstanding_cents
                FROM fin_receivable r
                WHERE r.tenant_id = ? AND r.status IN ('UNPAID', 'PARTIAL_PAID')
                  AND r.created_at >= ? AND r.created_at < ? AND""" + support.storePredicate(scope, "r.store_id")
                + (consolidated ? " AND r.biz_type <> 'TRANSFER'" : "")
                + " ORDER BY r.created_at ASC, r.id ASC";
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> source : query.query(sql, current.tenantId(),
                range.startAt(), range.endExclusive())) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("receivableId", source.get("id"));
            row.put("storeId", source.get("store_id"));
            row.put("arNo", source.get("ar_no"));
            row.put("bizType", source.get("biz_type"));
            row.put("bizId", source.get("biz_id"));
            row.put("payerName", source.get("payer_name"));
            row.put("feeCategory", source.get("fee_category"));
            row.put("receivableCents", support.toLong(source.get("receivable_cents")));
            row.put("receivedCents", support.toLong(source.get("received_cents")));
            row.put("outstandingCents", support.toLong(source.get("outstanding_cents")));
            row.put("status", source.get("status"));
            row.put("createdAt", source.get("created_at"));
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> specialDeliveryRows(TenantContext.CurrentUser current,
                                                          AnalyticsSupport.Scope scope,
                                                          AnalyticsSupport.DateRange range,
                                                          boolean consolidated) {
        String sql = """
                SELECT d.id AS delivery_id, d.order_id, d.store_id, d.vin, d.vehicle_unit_id,
                       d.delivered_at, d.accounting_period, d.delivery_approval_id,
                       d.certificate_handed_over, s.order_no, s.customer_id,
                       s.sales_consultant_id, s.vehicle_sale_price_cents,
                       (SELECT COALESCE(SUM(CASE WHEN r.status IN ('UNPAID','PARTIAL_PAID')
                                                 THEN r.receivable_cents - r.received_cents ELSE 0 END), 0)
                          FROM fin_receivable r
                         WHERE r.tenant_id = d.tenant_id AND r.biz_type = 'VEHICLE_SALES' AND r.biz_id = d.order_id) AS outstanding_cents,
                       (SELECT COALESCE(SUM(CASE WHEN r.status IN ('UNPAID','PARTIAL_PAID')
                                                 THEN r.receivable_cents - r.received_cents ELSE 0 END), 0)
                          FROM fin_receivable r
                         WHERE r.tenant_id = d.tenant_id AND r.biz_type = 'VEHICLE_SALES' AND r.biz_id = d.order_id
                           AND r.fee_category = 'LOAN_BALANCE') AS loan_outstanding_cents
                FROM sal_delivery_record d
                JOIN sal_order s ON s.id = d.order_id AND s.tenant_id = d.tenant_id
                WHERE d.tenant_id = ? AND d.delivered_at >= ? AND d.delivered_at < ?
                  AND (d.delivery_approval_id IS NOT NULL OR d.certificate_handed_over = FALSE)
                  AND""" + support.storePredicate(scope, "d.store_id")
                + " ORDER BY d.delivered_at ASC, d.id ASC";
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> source : query.query(sql, current.tenantId(),
                range.startAt(), range.endExclusive())) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("deliveryId", source.get("delivery_id"));
            row.put("orderId", source.get("order_id"));
            row.put("orderNo", source.get("order_no"));
            row.put("storeId", source.get("store_id"));
            row.put("vin", source.get("vin"));
            row.put("vehicleUnitId", source.get("vehicle_unit_id"));
            row.put("deliveredAt", source.get("delivered_at"));
            row.put("accountingPeriod", source.get("accounting_period"));
            row.put("deliveryApprovalId", source.get("delivery_approval_id"));
            row.put("certificateHandedOver", source.get("certificate_handed_over"));
            row.put("customerId", source.get("customer_id"));
            row.put("outstandingCents", support.toLong(source.get("outstanding_cents")));
            row.put("loanOutstandingCents", support.toLong(source.get("loan_outstanding_cents")));
            row.put("approvalInstanceId", source.get("delivery_approval_id"));
            row.put("revenueCents", support.toLong(source.get("vehicle_sale_price_cents")));
            rows.add(row);
        }
        return rows;
    }

    private AnalyticsModels.FinanceComplianceResponse buildCompliance(TenantContext.CurrentUser current,
                                                                       AnalyticsSupport.Scope scope,
                                                                       AnalyticsSupport.DateRange range) {
        String periodFrom = YearMonth.from(range.start()).toString();
        String periodTo = YearMonth.from(range.end()).toString();
        String storeFilter = support.storePredicate(scope, "p.store_id");
        List<Map<String, Object>> periodMatrix = new ArrayList<>();
        for (Map<String, Object> source : query.query("""
                SELECT p.store_id, st.store_name, p.period_month, p.status, p.closed_by, p.closed_at,
                       p.reopen_approval_id, p.reopen_reason,
                       (SELECT COUNT(*) FROM apr_instance a
                         WHERE a.tenant_id = p.tenant_id AND a.store_id = p.store_id
                           AND a.biz_type = 'PERIOD_REOPEN') AS reopen_count
                FROM fin_accounting_period p
                JOIN sys_store st ON st.id = p.store_id AND st.tenant_id = p.tenant_id
                WHERE p.tenant_id = ? AND p.period_month >= ? AND p.period_month <= ? AND""" + storeFilter
                + " ORDER BY p.period_month DESC, p.store_id ASC",
                current.tenantId(), periodFrom, periodTo)) {
            periodMatrix.add(source);
        }
        String deliveryFilter = support.storePredicate(scope, "d.store_id");
        Long deliveryCountValue = query.queryLong("""
                SELECT COUNT(*) FROM sal_delivery_record d
                WHERE d.tenant_id = ? AND d.delivered_at >= ? AND d.delivered_at < ?
                  AND""" + deliveryFilter,
                current.tenantId(), range.startAt(), range.endExclusive());
        Long invoicedCountValue = query.queryLong("""
                SELECT COUNT(DISTINCT d.order_id) FROM sal_delivery_record d
                JOIN fin_invoice_record f ON f.tenant_id = d.tenant_id AND f.biz_type = 'VEHICLE_SALES'
                 AND f.biz_id = d.order_id AND f.status = 'ISSUED'
                 AND f.invoice_type = 'MOTOR_VEHICLE_UNIFIED'
                WHERE d.tenant_id = ? AND d.delivered_at >= ? AND d.delivered_at < ?
                  AND""" + deliveryFilter,
                current.tenantId(), range.startAt(), range.endExclusive());
        Map<String, Object> invoiceTotals = query.queryForMap("""
                SELECT COALESCE(SUM(f.amount_cents), 0) AS invoice_amount_cents,
                       COALESCE(SUM(f.tax_cents), 0) AS invoice_tax_cents
                FROM fin_invoice_record f
                WHERE f.tenant_id = ? AND f.status = 'ISSUED'
                  AND f.invoice_type = 'MOTOR_VEHICLE_UNIFIED'
                  AND f.issued_at >= ? AND f.issued_at < ?
                  AND""" + support.storePredicate(scope, "f.store_id"),
                current.tenantId(), range.startAt(), range.endExclusive());
        long deliveryCount = deliveryCountValue == null ? 0L : deliveryCountValue;
        long invoicedCount = invoicedCountValue == null ? 0L : invoicedCountValue;
        Map<String, Object> invoiceRow = new LinkedHashMap<>();
        invoiceRow.put("deliveryCount", deliveryCount);
        invoiceRow.put("invoicedCount", invoicedCount);
        invoiceRow.put("deliveryInvoiceRate", support.ratio(invoicedCount, deliveryCount));
        invoiceRow.put("invoiceAmountCents", support.toLong(invoiceTotals.get("invoice_amount_cents")));
        invoiceRow.put("invoiceTaxCents", support.toLong(invoiceTotals.get("invoice_tax_cents")));
        List<Map<String, Object>> reconciliation = reconciliationSummary(current, scope, range);
        List<Map<String, Object>> payables = payableSummary(current, scope, range);
        return new AnalyticsModels.FinanceComplianceResponse(periodMatrix, List.of(invoiceRow),
                reconciliation, payables);
    }

    private List<Map<String, Object>> reconciliationSummary(TenantContext.CurrentUser current,
                                                             AnalyticsSupport.Scope scope,
                                                             AnalyticsSupport.DateRange range) {
        List<Map<String, Object>> rows = new ArrayList<>();
        String sql = """
                SELECT b.id, b.batch_no, b.store_id, b.pay_channel, b.bill_date, b.channel_count,
                       b.channel_amount_cents, b.local_count, b.local_amount_cents, b.diff_count, b.status,
                       (b.channel_amount_cents - b.local_amount_cents) AS diff_cents,
                       (SELECT COUNT(*) FROM fin_reconciliation_diff d
                         WHERE d.batch_id = b.id AND d.handle_status = 'OPEN') AS open_diff_count
                FROM fin_reconciliation_batch b
                WHERE b.tenant_id = ? AND b.bill_date >= ? AND b.bill_date <= ?
                  AND""" + support.storePredicate(scope, "b.store_id")
                + " ORDER BY b.bill_date DESC, b.id DESC";
        for (Map<String, Object> source : query.query(sql, current.tenantId(),
                range.start().toString(), range.end().toString())) {
            Map<String, Object> row = new LinkedHashMap<>(source);
            row.put("diffCents", support.toLong(source.get("diff_cents")));
            row.put("openDiffCount", support.toLong(source.get("open_diff_count")));
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> reconciliationDiffRows(TenantContext.CurrentUser current,
                                                              AnalyticsSupport.Scope scope,
                                                              AnalyticsSupport.DateRange range) {
        List<Map<String, Object>> rows = new ArrayList<>();
        String sql = """
                SELECT d.id, d.store_id, d.batch_id, d.diff_type, d.pay_order_no, d.ext_trade_no,
                       d.channel_amount_cents, d.local_amount_cents, d.handle_status, d.handle_action,
                       d.handle_remark, d.handled_by, d.handled_at, d.created_at, b.bill_date, b.batch_no
                FROM fin_reconciliation_diff d
                JOIN fin_reconciliation_batch b ON b.id = d.batch_id AND b.tenant_id = d.tenant_id
                WHERE d.tenant_id = ? AND b.bill_date >= ? AND b.bill_date <= ?
                  AND""" + support.storePredicate(scope, "d.store_id")
                + " ORDER BY d.created_at DESC, d.id DESC";
        for (Map<String, Object> source : query.query(sql, current.tenantId(),
                range.start().toString(), range.end().toString())) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", source.get("id"));
            row.put("storeId", source.get("store_id"));
            row.put("batchId", source.get("batch_id"));
            row.put("diffType", source.get("diff_type"));
            row.put("payOrderNo", source.get("pay_order_no"));
            row.put("extTradeNo", source.get("ext_trade_no"));
            row.put("channelAmountCents", support.toLong(source.get("channel_amount_cents")));
            row.put("localAmountCents", support.toLong(source.get("local_amount_cents")));
            row.put("handleStatus", source.get("handle_status"));
            row.put("handleAction", source.get("handle_action"));
            row.put("handleRemark", source.get("handle_remark"));
            row.put("handledBy", source.get("handled_by"));
            row.put("handledAt", source.get("handled_at"));
            row.put("createdAt", source.get("created_at"));
            row.put("billDate", source.get("bill_date"));
            row.put("batchNo", source.get("batch_no"));
            row.put("diffCents", support.toLong(source.get("channel_amount_cents"))
                    - support.toLong(source.get("local_amount_cents")));
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> payableSummary(TenantContext.CurrentUser current,
                                                      AnalyticsSupport.Scope scope,
                                                      AnalyticsSupport.DateRange range) {
        String sql = """
                SELECT p.status, COUNT(*) AS cnt, COALESCE(SUM(p.adjusted_amount_cents), 0) AS total_cents,
                       COALESCE(SUM(p.paid_amount_cents), 0) AS paid_cents,
                       COALESCE(SUM(p.adjusted_amount_cents - p.paid_amount_cents), 0) AS outstanding_cents
                FROM fin_payable p
                WHERE p.tenant_id = ? AND p.created_at >= ? AND p.created_at < ?
                  AND""" + support.storePredicate(scope, "p.store_id") + " GROUP BY p.status";
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> source : query.query(sql, current.tenantId(),
                range.startAt(), range.endExclusive())) {
            Map<String, Object> row = new LinkedHashMap<>(source);
            row.put("count", support.toLong(source.get("cnt")));
            row.put("totalCents", support.toLong(source.get("total_cents")));
            row.put("paidCents", support.toLong(source.get("paid_cents")));
            row.put("outstandingCents", support.toLong(source.get("outstanding_cents")));
            rows.add(row);
        }
        return rows;
    }

    private Object[] repeatArgs(int repeats, Object... triple) {
        List<Object> args = new ArrayList<>();
        for (int i = 0; i < repeats; i++) {
            for (Object value : triple) {
                args.add(value);
            }
        }
        return args.toArray();
    }

    private AnalyticsModels.MetricValue metric(String code, String label, String unit, Long cents,
                                               Double ratio, Long count, String caliber) {
        return new AnalyticsModels.MetricValue(code, label, unit, cents, ratio, count, caliber);
    }

    private double round(double value, int scale) {
        return BigDecimal.valueOf(value).setScale(scale, RoundingMode.HALF_UP).doubleValue();
    }
}
