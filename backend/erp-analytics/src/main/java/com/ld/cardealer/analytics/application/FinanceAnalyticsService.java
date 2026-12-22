package com.ld.cardealer.analytics.application;

import com.ld.cardealer.analytics.api.AnalyticsModels;
import com.ld.cardealer.analytics.infrastructure.cache.AnalyticsCache;
import com.ld.cardealer.analytics.infrastructure.query.FinanceAnalyticsQueries;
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
public class FinanceAnalyticsService {

    private final AnalyticsSupport support;
    private final FinanceAnalyticsQueries queries;
    private final AnalyticsCache cache;
    private final AnalyticsReadModelMapper readModelMapper;

    public FinanceAnalyticsService(AnalyticsSupport support, FinanceAnalyticsQueries queries,
                                   AnalyticsCache cache, AnalyticsReadModelMapper readModelMapper) {
        this.support = support;
        this.queries = queries;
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
            for (Map<String, Object> cost : queries.costItems(current.tenantId(), support.toLong(vehicle.get("vehicleId")))) {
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
            List<Map<String, Object>> monthlyRows = readModelMapper.monthlyFinanceByPeriod(
                    current.tenantId(), YearMonth.from(range.start()).toString(),
                    YearMonth.from(range.end()).toString(), scope.storeIds());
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
        SqlCondition storeFilter = scope.storeIds().isEmpty()
                ? new SqlCondition(" AND 1 = 0", List.of())
                : support.storeCondition(scope, "d.store_id");
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> source : queries.marginVehicles(current.tenantId(), range.startAt(),
                range.endExclusive(), storeFilter)) {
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
            row.put("costItems", queries.costItems(current.tenantId(), support.toLong(source.get("vehicle_unit_id"))));
            result.add(row);
        }
        return result;
    }

    private AnalyticsModels.FinanceCashflowResponse buildCashflow(TenantContext.CurrentUser current,
                                                                   AnalyticsSupport.Scope scope,
                                                                   AnalyticsSupport.DateRange range,
                                                                   boolean consolidated) {
        SqlCondition storeFilter = support.storeCondition(scope, "t.store_id");
        long received = 0;
        long paid = 0;
        Map<String, Long> channelTotals = new LinkedHashMap<>();
        Map<String, Long> channelCounts = new LinkedHashMap<>();
        for (Map<String, Object> row : queries.paymentTxns(current.tenantId(), range.startAt(),
                range.endExclusive(), storeFilter)) {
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
        SqlCondition pendingFilter = support.storeCondition(scope, "po.store_id");
        Map<String, Object> pendingSummary = queries.pendingPaymentSummary(current.tenantId(),
                range.startAt(), range.endExclusive(), pendingFilter);
        List<Map<String, Object>> pendingReviews = new ArrayList<>();
        for (Map<String, Object> source : queries.pendingPaymentReviews(current.tenantId(),
                range.startAt(), range.endExclusive(), pendingFilter)) {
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
        SqlCondition refundFilter = support.storeCondition(scope, "r.store_id");
        Map<String, Object> refundSummary = queries.refundSummary(current.tenantId(), range.startAt(),
                range.endExclusive(), refundFilter);
        List<Map<String, Object>> refunds = new ArrayList<>();
        for (Map<String, Object> source : queries.refunds(current.tenantId(), range.startAt(),
                range.endExclusive(), refundFilter)) {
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
        SqlCondition storeFilter = support.storeCondition(scope, "r.store_id");
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> source : queries.receivables(current.tenantId(), range.startAt(),
                range.endExclusive(), storeFilter, consolidated)) {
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
        SqlCondition storeFilter = support.storeCondition(scope, "d.store_id");
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> source : queries.specialDeliveries(current.tenantId(), range.startAt(),
                range.endExclusive(), storeFilter)) {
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
        SqlCondition storeFilter = support.storeCondition(scope, "p.store_id");
        List<Map<String, Object>> periodMatrix = queries.accountingPeriods(current.tenantId(),
                periodFrom, periodTo, storeFilter);
        SqlCondition deliveryFilter = support.storeCondition(scope, "d.store_id");
        Long deliveryCountValue = queries.deliveryCount(current.tenantId(), range.startAt(),
                range.endExclusive(), deliveryFilter);
        Long invoicedCountValue = queries.invoicedDeliveryCount(current.tenantId(), range.startAt(),
                range.endExclusive(), deliveryFilter);
        SqlCondition invoiceFilter = support.storeCondition(scope, "f.store_id");
        Map<String, Object> invoiceTotals = queries.invoiceTotals(current.tenantId(), range.startAt(),
                range.endExclusive(), invoiceFilter);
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
        SqlCondition storeFilter = support.storeCondition(scope, "b.store_id");
        for (Map<String, Object> source : queries.reconciliationBatches(current.tenantId(),
                range.start(), range.end(), storeFilter)) {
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
        SqlCondition storeFilter = support.storeCondition(scope, "d.store_id");
        for (Map<String, Object> source : queries.reconciliationDiffs(current.tenantId(),
                range.start(), range.end(), storeFilter)) {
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
        SqlCondition storeFilter = support.storeCondition(scope, "p.store_id");
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> source : queries.payableSummary(current.tenantId(),
                range.startAt(), range.endExclusive(), storeFilter)) {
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
