package com.ld.cardealer.analytics.application.summary;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.analytics.infrastructure.query.AnalyticsSummaryQueries;
import com.ld.cardealer.analytics.infrastructure.readmodel.AnalyticsReadModelMapper;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.audit.AuditFieldDiff;
import com.ld.cardealer.infra.event.AnalyticsRecalcRequestedEvent;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class AnalyticsSummaryService {

    private static final Logger log = LoggerFactory.getLogger(AnalyticsSummaryService.class);

    private final AnalyticsSummaryQueries queries;
    private final AnalyticsReadModelMapper readModelMapper;
    private final com.ld.cardealer.analytics.infrastructure.cache.AnalyticsCache analyticsCache;
    private final AuditService auditService;

    public AnalyticsSummaryService(AnalyticsSummaryQueries queries, AnalyticsReadModelMapper readModelMapper,
                                   com.ld.cardealer.analytics.infrastructure.cache.AnalyticsCache analyticsCache,
                                   AuditService auditService) {
        this.queries = queries;
        this.readModelMapper = readModelMapper;
        this.analyticsCache = analyticsCache;
        this.auditService = auditService;
    }

    @Scheduled(cron = "${erp.analytics.daily-cron:0 30 1 * * *}", zone = "Asia/Shanghai")
    @SchedulerLock(name = "erp:analytics:daily-refresh", lockAtMostFor = "PT30M", lockAtLeastFor = "PT10S")
    public void scheduledDailyRefresh() {
        if (isDisabledInTest()) {
            return;
        }
        List<Long> tenantIds = queries.activeTenantIds();
        LocalDate targetDate = LocalDate.now().minusDays(1);
        for (Long tenantId : tenantIds) {
            TenantContext.set(new TenantContext.CurrentUser(tenantId, 0L, "SYSTEM", 0L,
                    List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
            try {
                refreshAllStores(tenantId, targetDate, YearMonth.from(targetDate).toString());
            } catch (RuntimeException ex) {
                log.warn("Analytics daily refresh failed for tenant {}", tenantId, ex);
            } finally {
                TenantContext.clear();
            }
        }
    }

    public Map<String, Object> manualRecalc(String period, Long storeId, String statDate) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN")) {
            throw BizException.forbidden("Only GROUP_ADMIN can trigger analytics recalculation");
        }
        String accountingPeriod = normalizePeriod(period);
        LocalDate date = statDate == null || statDate.isBlank()
                ? LocalDate.now() : parseDate(statDate);
        long effectiveStoreId = resolveSingleStore(current, storeId);
        refreshDailySales(current.tenantId(), effectiveStoreId, date);
        refreshDailyInventory(current.tenantId(), effectiveStoreId, date);
        refreshDailyAftersales(current.tenantId(), effectiveStoreId, date);
        refreshDailyCrmFunnel(current.tenantId(), effectiveStoreId, date);
        refreshMonthlyFinance(current.tenantId(), effectiveStoreId, accountingPeriod);
        analyticsCache.evictTenant(current.tenantId());
        auditService.record("WRITE", "ANALYTICS_MANUAL_RECALC", "ANALYTICS_SUMMARY", null,
                accountingPeriod, null,
                "Manual analytics recalculation for store " + effectiveStoreId + " date " + date,
                "SUCCESS", "HIGH",
                List.of(AuditFieldDiff.of("storeId", "重算门店", effectiveStoreId, effectiveStoreId),
                        AuditFieldDiff.of("statDate", "统计日期", date, date),
                        AuditFieldDiff.of("accountingPeriod", "会计期间", accountingPeriod, accountingPeriod)));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("tenantId", current.tenantId());
        result.put("storeId", effectiveStoreId);
        result.put("accountingPeriod", accountingPeriod);
        result.put("statDate", date.toString());
        result.put("status", "RECALCULATED");
        return result;
    }

    public void refreshAllStores(long tenantId, LocalDate statDate, String accountingPeriod) {
        for (Long storeId : readModelMapper.listStoreIds(tenantId)) {
            refreshDailySales(tenantId, storeId, statDate);
            refreshDailyInventory(tenantId, storeId, statDate);
            refreshDailyAftersales(tenantId, storeId, statDate);
            refreshDailyCrmFunnel(tenantId, storeId, statDate);
            refreshMonthlyFinance(tenantId, storeId, accountingPeriod);
        }
    }

    @EventListener
    public void onRecalcRequested(AnalyticsRecalcRequestedEvent event) {
        TenantContext.CurrentUser previous = TenantContext.peek();
        TenantContext.set(new TenantContext.CurrentUser(
                event.tenantId(), 0L, "SYSTEM", event.storeId(),
                List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
        try {
            if (event.vehicleUnitId() != null) {
                refreshDeliveryPeriodDynamicMargin(event.tenantId(), event.vehicleUnitId());
            }
            if (event.accountingPeriod() != null && !event.accountingPeriod().isBlank()) {
                refreshMonthlyFinance(event.tenantId(), event.storeId(), event.accountingPeriod());
            }
            analyticsCache.evictTenant(event.tenantId());
        } catch (RuntimeException ex) {
            log.warn("Analytics event recalculation failed for tenant={} store={} period={}",
                    event.tenantId(), event.storeId(), event.accountingPeriod(), ex);
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }

    private void refreshDeliveryPeriodDynamicMargin(long tenantId, long vehicleUnitId) {
        List<Map<String, Object>> deliveries = queries.latestDeliveryForVehicle(tenantId, vehicleUnitId);
        if (deliveries.isEmpty()) {
            return;
        }
        Map<String, Object> delivery = deliveries.getFirst();
        long storeId = toLong(delivery.get("store_id"));
        String period = delivery.get("accounting_period") == null
                ? null : String.valueOf(delivery.get("accounting_period"));
        if ((period == null || period.isBlank()) && delivery.get("delivered_at") != null) {
            LocalDateTime deliveredAt = supportDateTime(delivery.get("delivered_at"));
            period = deliveredAt == null ? null : YearMonth.from(deliveredAt).toString();
        }
        if (storeId <= 0 || period == null || period.isBlank()) {
            return;
        }
        refreshMonthlyFinance(tenantId, storeId, period);
    }

    @Transactional
    public void refreshDailySales(long tenantId, long storeId, LocalDate statDate) {
        List<Map<String, Object>> existingKeys = readModelMapper.listDailySalesKeys(tenantId, storeId, statDate);
        LocalDateTime from = statDate.atStartOfDay();
        LocalDateTime to = statDate.plusDays(1).atStartOfDay();
        List<Map<String, Object>> rows = new ArrayList<>();
        rows.addAll(orderSalesRows(tenantId, storeId, from, to, "ORDER"));
        rows.add(signedContractRow(tenantId, storeId, from, to));
        rows.addAll(deliverySalesRows(tenantId, storeId, from, to));
        rows.add(refundOrderRow(tenantId, storeId, from, to));
        Map<String, Map<String, Object>> merged = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            String key = row.get("brandId") + ":" + row.get("spuId");
            Map<String, Object> target = merged.get(key);
            if (target == null) {
                target = blankSalesRow(tenantId, storeId, statDate, toLong(row.get("brandId")), toLong(row.get("spuId")));
                merged.put(key, target);
            }
            mergeSales(target, row);
        }
        for (Map<String, Object> row : merged.values()) {
            if (nonzeroSales(row)) {
                readModelMapper.insertDailySales(row);
            }
        }
        Set<String> newKeys = new HashSet<>();
        for (Map<String, Object> row : merged.values()) {
            if (nonzeroSales(row)) {
                newKeys.add(toLong(row.get("brandId")) + ":" + toLong(row.get("spuId")));
            }
        }
        for (Map<String, Object> key : existingKeys) {
            String oldKey = toLong(key.get("brand_id")) + ":" + toLong(key.get("spu_id"));
            if (!newKeys.contains(oldKey)) {
                readModelMapper.deleteDailySalesRow(tenantId, storeId, statDate,
                        toLong(key.get("brand_id")), toLong(key.get("spu_id")));
            }
        }
    }

    @Transactional
    public void refreshDailyInventory(long tenantId, long storeId, LocalDate snapshotDate) {
        List<Map<String, Object>> existingKeys = readModelMapper.listDailyInventoryKeys(tenantId, storeId, snapshotDate);
        Set<String> newKeys = new HashSet<>();
        List<Map<String, Object>> units = queries.inventoryUnits(tenantId, storeId, snapshotDate);
        Map<String, Map<String, Object>> merged = new LinkedHashMap<>();
        for (Map<String, Object> unit : units) {
            long brandId = unit.get("brand_id") == null ? 0L : ((Number) unit.get("brand_id")).longValue();
            long spuId = unit.get("spu_id") == null ? 0L : ((Number) unit.get("spu_id")).longValue();
            String key = brandId + ":" + spuId;
            Map<String, Object> row = merged.computeIfAbsent(key,
                    ignored -> blankInventoryRow(tenantId, storeId, snapshotDate, brandId, spuId));
            String status = String.valueOf(unit.get("status"));
            switch (status) {
                case "IN_TRANSIT" -> increment(row, "inTransitCount");
                case "IN_STOCK" -> increment(row, "inStockCount");
                case "SALES_LOCKED" -> increment(row, "salesLockedCount");
                case "TRANSFER_LOCKED" -> increment(row, "transferLockedCount");
                case "PDI_PASSED" -> increment(row, "pdiPassedCount");
                default -> {
                }
            }
            if ("DAMAGED_LOCKED".equals(String.valueOf(unit.get("damage_status")))) {
                increment(row, "damagedLockedCount");
            }
            if ("PLEDGED".equals(String.valueOf(unit.get("cert_status")))) {
                increment(row, "certPledgedCount");
            }
            long purchasePrice = unit.get("purchase_price_cents") == null
                    ? 0L : ((Number) unit.get("purchase_price_cents")).longValue();
            row.put("stockPurchaseCostCents", toLong(row.get("stockPurchaseCostCents")) + purchasePrice);
            Timestamp inbound = (Timestamp) unit.get("inbound_at");
            long ageDays = inbound == null ? 0L
                    : Math.max(0L, java.time.temporal.ChronoUnit.DAYS.between(
                            inbound.toLocalDateTime().toLocalDate(), snapshotDate));
            if (ageDays <= 30) {
                increment(row, "age030Count");
            } else if (ageDays <= 60) {
                increment(row, "age3160Count");
            } else if (ageDays <= 90) {
                increment(row, "age6190Count");
            } else {
                increment(row, "age90PlusCount");
            }
        }
        for (Map<String, Object> row : merged.values()) {
            readModelMapper.insertDailyInventory(row);
            newKeys.add(toLong(row.get("brandId")) + ":" + toLong(row.get("spuId")));
        }
        for (Map<String, Object> key : existingKeys) {
            String oldKey = toLong(key.get("brand_id")) + ":" + toLong(key.get("spu_id"));
            if (!newKeys.contains(oldKey)) {
                readModelMapper.deleteDailyInventoryRow(tenantId, storeId, snapshotDate,
                        toLong(key.get("brand_id")), toLong(key.get("spu_id")));
            }
        }
    }

    /**
     * Rebuilds one (tenant, store, period) slice from OLTP facts. Snapshot margin only includes cost items
     * booked in or before the delivery period; dynamic margin includes all booked cost items for delivered
     * vehicles, including rebates booked in later periods.
     */
    @Transactional
    public void refreshMonthlyFinance(long tenantId, long storeId, String accountingPeriod) {
        String period = normalizePeriod(accountingPeriod);
        List<Map<String, Object>> existingKeys = readModelMapper.listMonthlyFinanceKeys(tenantId, storeId, period);
        Set<String> newKeys = new HashSet<>();
        YearMonth ym = YearMonth.parse(period);
        List<Map<String, Object>> deliveries = queries.monthlyDeliveries(tenantId, storeId, period,
                ym.atDay(1).atStartOfDay(), ym.plusMonths(1).atDay(1).atStartOfDay());
        Map<Long, Map<String, Object>> byBrand = new LinkedHashMap<>();
        for (Map<String, Object> delivery : deliveries) {
            long brandId = delivery.get("brand_id") == null ? 0L : ((Number) delivery.get("brand_id")).longValue();
            Map<String, Object> row = byBrand.computeIfAbsent(brandId,
                    ignored -> blankMonthlyRow(tenantId, storeId, period, brandId, false));
            long revenue = toLong(delivery.get("vehicle_sale_price_cents"))
                    + toLong(delivery.get("derivative_cents"));
            long snapshotCost = toLong(delivery.get("snapshot_cost_cents"));
            long dynamicCost = toLong(delivery.get("dynamic_cost_cents"));
            row.put("deliveryCount", toLong(row.get("deliveryCount")) + 1);
            row.put("deliveryRevenueCents", toLong(row.get("deliveryRevenueCents")) + revenue);
            row.put("snapshotCostCents", toLong(row.get("snapshotCostCents")) + snapshotCost);
            row.put("dynamicCostCents", toLong(row.get("dynamicCostCents")) + dynamicCost);
            row.put("rebateDeductionCents", toLong(row.get("rebateDeductionCents"))
                    + toLong(delivery.get("rebate_cents")));
            long snapshotMargin = revenue - snapshotCost;
            if (snapshotMargin < 0) {
                row.put("negativeMarginCount", toLong(row.get("negativeMarginCount")) + 1);
            }
        }
        Map<String, Object> mirrorTransfer = blankMonthlyRow(tenantId, storeId, period, 0L, true);
        long transferAmount = 0L;
        long transferCount = 0L;
        for (Map<String, Object> row : byBrand.values()) {
            long revenue = toLong(row.get("deliveryRevenueCents"));
            long snapshotCost = toLong(row.get("snapshotCostCents"));
            long dynamicCost = toLong(row.get("dynamicCostCents"));
            row.put("snapshotGrossMarginCents", revenue - snapshotCost);
            row.put("dynamicGrossMarginCents", revenue - dynamicCost);
            attachCashAndInvoice(row, tenantId, storeId, period, false);
            readModelMapper.insertMonthlyFinance(row);
            newKeys.add(toLong(row.get("brandId")) + ":" + Boolean.TRUE.equals(row.get("isInternalTransfer")));
        }
        attachCashAndInvoice(mirrorTransfer, tenantId, storeId, period, true);
        Long transferReceiptsValue = queries.transferReceipts(tenantId, storeId, period);
        long transferReceipts = transferReceiptsValue == null ? 0L : transferReceiptsValue;
        // Internal transfer receivables posted during the period are offset in consolidated view.
        List<Map<String, Object>> transfers = queries.transferReceivables(tenantId, storeId, period,
                ym.atDay(1).atStartOfDay(), ym.plusMonths(1).atDay(1).atStartOfDay());
        for (Map<String, Object> transfer : transfers) {
            transferCount++;
            transferAmount += toLong(transfer.get("receivable_cents"));
        }
        mirrorTransfer.put("internalTransferCount", transferCount);
        mirrorTransfer.put("internalTransferAmountCents", transferAmount);
        if (transferReceipts > 0) {
            mirrorTransfer.put("receivedCents", transferAmount);
        }
        if (transferCount > 0) {
            readModelMapper.insertMonthlyFinance(mirrorTransfer);
            newKeys.add("0:true");
        }
        for (Map<String, Object> key : existingKeys) {
            String oldKey = toLong(key.get("brand_id")) + ":" + Boolean.TRUE.equals(key.get("is_internal_transfer"));
            if (!newKeys.contains(oldKey)) {
                readModelMapper.deleteMonthlyFinanceRow(tenantId, storeId, period,
                        toLong(key.get("brand_id")), Boolean.TRUE.equals(key.get("is_internal_transfer")));
            }
        }
    }

    @Transactional
    public void refreshDailyAftersales(long tenantId, long storeId, LocalDate statDate) {
        List<Map<String, Object>> existingKeys = readModelMapper.listDailyAftersalesKeys(tenantId, storeId, statDate);
        Set<String> newKeys = new HashSet<>();
        LocalDateTime from = statDate.atStartOfDay();
        LocalDateTime to = statDate.plusDays(1).atStartOfDay();
        List<Map<String, Object>> workOrders = queries.dailyWorkOrders(tenantId, storeId, from, to);
        Map<String, Map<String, Object>> merged = new LinkedHashMap<>();
        for (Map<String, Object> wo : workOrders) {
            String repairType = String.valueOf(wo.get("repair_type"));
            Map<String, Object> row = merged.computeIfAbsent(repairType,
                    ignored -> blankAftersalesRow(tenantId, storeId, statDate, repairType));
            long net = toLong(wo.get("receivable_total_cents"));
            long fifo = toLong(wo.get("fifo_cost_cents"));
            row.put("visitCount", toLong(row.get("visitCount")) + 1);
            row.put("netRevenueCents", toLong(row.get("netRevenueCents")) + net);
            row.put("laborRevenueCents", toLong(row.get("laborRevenueCents"))
                    + toLong(wo.get("labor_total_cents")));
            row.put("partRevenueCents", toLong(row.get("partRevenueCents"))
                    + toLong(wo.get("part_total_cents")));
            row.put("fifoCostCents", toLong(row.get("fifoCostCents")) + fifo);
            row.put("directMarginCents", toLong(row.get("directMarginCents")) + net - fifo);
            if (wo.get("orig_wo_id") != null) {
                row.put("reworkCount", toLong(row.get("reworkCount")) + 1);
            }
        }
        for (Map<String, Object> reversal : queries.dailyReversals(tenantId, storeId, from, to)) {
            String repairType = String.valueOf(reversal.get("repair_type"));
            Map<String, Object> row = merged.get(repairType);
            if (row != null) {
                row.put("reversalCount", toLong(row.get("reversalCount")) + 1);
                row.put("reversalRefundCents", toLong(row.get("reversalRefundCents"))
                        + toLong(reversal.get("refund_cents")));
                row.put("reversalSupplementCents", toLong(row.get("reversalSupplementCents"))
                        + toLong(reversal.get("supplement_cents")));
            }
        }
        Map<String, Long> outboundByRepairType = new LinkedHashMap<>();
        for (Map<String, Object> txn : queries.dailyOutboundByRepairType(tenantId, storeId, from, to)) {
            String repairType = txn.get("repair_type") == null ? "UNSPECIFIED" : String.valueOf(txn.get("repair_type"));
            outboundByRepairType.merge(repairType, toLong(txn.get("total_cost_cents")), Long::sum);
        }
        for (Map.Entry<String, Long> entry : outboundByRepairType.entrySet()) {
            Map<String, Object> row = merged.computeIfAbsent(entry.getKey(),
                    ignored -> blankAftersalesRow(tenantId, storeId, statDate, entry.getKey()));
            row.put("partOutboundCostCents", entry.getValue());
        }
        for (Map<String, Object> row : merged.values()) {
            if (nonzeroAftersales(row)) {
                readModelMapper.insertDailyAftersales(row);
                newKeys.add(String.valueOf(row.get("repairType")));
            }
        }
        for (Map<String, Object> key : existingKeys) {
            String oldKey = String.valueOf(key.get("repair_type"));
            if (!newKeys.contains(oldKey)) {
                readModelMapper.deleteDailyAftersalesRow(tenantId, storeId, statDate, oldKey);
            }
        }
    }

    @Transactional
    public void refreshDailyCrmFunnel(long tenantId, long storeId, LocalDate statDate) {
        List<Map<String, Object>> existingKeys = readModelMapper.listDailyCrmFunnelKeys(tenantId, storeId, statDate);
        Set<String> newKeys = new HashSet<>();
        LocalDateTime from = statDate.atStartOfDay();
        LocalDateTime to = statDate.plusDays(1).atStartOfDay();
        Map<String, Map<String, Object>> merged = new LinkedHashMap<>();
        for (Map<String, Object> lead : queries.dailyCrmLeads(tenantId, storeId, from, to)) {
            long channelId = toLong(lead.get("channel_id"));
            long campaignId = toLong(lead.get("campaign_id"));
            Map<String, Object> row = crmRow(merged, tenantId, storeId, statDate, channelId, campaignId);
            long count = toLong(lead.get("cnt"));
            String status = String.valueOf(lead.get("status"));
            row.put("newLeadCount", toLong(row.get("newLeadCount")) + count);
            switch (status) {
                case "FOLLOWING" -> row.put("followingLeadCount", toLong(row.get("followingLeadCount")) + count);
                case "TEST_DRIVEN" -> {
                    row.put("followingLeadCount", toLong(row.get("followingLeadCount")) + count);
                    row.put("visitedLeadCount", toLong(row.get("visitedLeadCount")) + count);
                }
                case "ORDERED" -> row.put("orderedLeadCount", toLong(row.get("orderedLeadCount")) + count);
                case "LOST" -> row.put("lostLeadCount", toLong(row.get("lostLeadCount")) + count);
                default -> {
                }
            }
        }
        for (Map<String, Object> campaign : queries.dailyCrmCampaigns(tenantId, to, from)) {
            long campaignStoreId = toLong(campaign.get("store_id"));
            if (campaignStoreId == 0L || campaignStoreId == storeId) {
                long channelId = toLong(campaign.get("channel_id"));
                long campaignId = toLong(campaign.get("campaign_id"));
                Map<String, Object> row = crmRow(merged, tenantId, storeId, statDate, channelId, campaignId);
                row.put("adSpendCents", toLong(row.get("adSpendCents"))
                        + toLong(campaign.get("actual_cost_cents")));
            }
        }
        for (Map<String, Object> deal : queries.dailyCrmDeals(tenantId, storeId, from, to)) {
            long channelId = toLong(deal.get("channel_id"));
            long campaignId = toLong(deal.get("campaign_id"));
            Map<String, Object> row = crmRow(merged, tenantId, storeId, statDate, channelId, campaignId);
            long revenue = toLong(deal.get("vehicle_sale_price_cents")) + toLong(deal.get("derivative_cents"));
            String period = deal.get("accounting_period") == null
                    ? YearMonth.from(statDate).toString() : String.valueOf(deal.get("accounting_period"));
            Long snapshotCost = queries.snapshotCost(tenantId, toLong(deal.get("vehicle_unit_id")), period);
            row.put("dealRevenueCents", toLong(row.get("dealRevenueCents")) + revenue);
            row.put("dealGrossMarginCents", toLong(row.get("dealGrossMarginCents"))
                    + revenue - (snapshotCost == null ? 0L : snapshotCost));
        }
        for (Map<String, Object> task : queries.dailyCrmCareTasks(tenantId, storeId, statDate)) {
            long channelId = toLong(task.get("channel_id"));
            long campaignId = toLong(task.get("campaign_id"));
            Map<String, Object> row = crmRow(merged, tenantId, storeId, statDate, channelId, campaignId);
            row.put("careDueCount", toLong(row.get("careDueCount")) + 1);
            String status = String.valueOf(task.get("status"));
            if (List.of("COMPLETED", "CLOSED").contains(status)) {
                row.put("careCompletedCount", toLong(row.get("careCompletedCount")) + 1);
            } else if (!"SKIPPED".equals(status) && statDate.isBefore(LocalDate.now())) {
                row.put("careOverdueCount", toLong(row.get("careOverdueCount")) + 1);
            }
            boolean appointed = List.of("APPOINTED", "COMPLETED").contains(status)
                    || task.get("appointment_id") != null;
            if (appointed) {
                row.put("careAppointedCount", toLong(row.get("careAppointedCount")) + 1);
                if ("ARRIVED".equals(String.valueOf(task.get("appointment_status")))
                        || "COMPLETED".equals(status)) {
                    row.put("careAppointedArrivedCount", toLong(row.get("careAppointedArrivedCount")) + 1);
                }
            }
        }
        for (Map<String, Object> row : merged.values()) {
            if (nonzeroCrm(row)) {
                readModelMapper.insertDailyCrmFunnel(row);
                newKeys.add(toLong(row.get("channelId")) + ":" + toLong(row.get("campaignId")));
            }
        }
        for (Map<String, Object> key : existingKeys) {
            String oldKey = toLong(key.get("channel_id")) + ":" + toLong(key.get("campaign_id"));
            if (!newKeys.contains(oldKey)) {
                readModelMapper.deleteDailyCrmFunnelRow(tenantId, storeId, statDate,
                        toLong(key.get("channel_id")), toLong(key.get("campaign_id")));
            }
        }
    }

    private Map<String, Object> crmRow(Map<String, Map<String, Object>> merged, long tenantId, long storeId,
                                       LocalDate statDate, long channelId, long campaignId) {
        String key = channelId + ":" + campaignId;
        return merged.computeIfAbsent(key, ignored -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", IdWorker.getId());
            row.put("tenantId", tenantId);
            row.put("storeId", storeId);
            row.put("statDate", statDate);
            row.put("channelId", channelId);
            row.put("campaignId", campaignId);
            row.put("newLeadCount", 0L);
            row.put("followingLeadCount", 0L);
            row.put("visitedLeadCount", 0L);
            row.put("orderedLeadCount", 0L);
            row.put("lostLeadCount", 0L);
            row.put("adSpendCents", 0L);
            row.put("dealRevenueCents", 0L);
            row.put("dealGrossMarginCents", 0L);
            row.put("careDueCount", 0L);
            row.put("careCompletedCount", 0L);
            row.put("careOverdueCount", 0L);
            row.put("careAppointedCount", 0L);
            row.put("careAppointedArrivedCount", 0L);
            return row;
        });
    }

    private boolean nonzeroCrm(Map<String, Object> row) {
        return List.of("newLeadCount", "followingLeadCount", "visitedLeadCount", "orderedLeadCount",
                        "lostLeadCount", "adSpendCents", "dealRevenueCents", "dealGrossMarginCents",
                        "careDueCount", "careCompletedCount", "careOverdueCount", "careAppointedCount",
                        "careAppointedArrivedCount")
                .stream().anyMatch(key -> toLong(row.get(key)) != 0);
    }

    private Map<String, Object> blankAftersalesRow(long tenantId, long storeId, LocalDate statDate,
                                                   String repairType) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", IdWorker.getId());
        row.put("tenantId", tenantId);
        row.put("storeId", storeId);
        row.put("statDate", statDate);
        row.put("repairType", repairType);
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
        row.put("partOutboundCostCents", 0L);
        return row;
    }

    private boolean nonzeroAftersales(Map<String, Object> row) {
        return List.of("visitCount", "netRevenueCents", "fifoCostCents", "reworkCount",
                        "reversalCount", "partOutboundCostCents")
                .stream().anyMatch(key -> toLong(row.get(key)) != 0);
    }

    private void attachCashAndInvoice(Map<String, Object> row, long tenantId, long storeId,
                                      String period, boolean mirror) {
        if (mirror) {
            return;
        }
        Map<String, Object> cash = queries.monthlyCash(tenantId, storeId, period);
        Map<String, Object> refund = queries.monthlyRefunds(tenantId, storeId, period);
        Map<String, Object> invoice = queries.monthlyInvoices(tenantId, storeId, period);
        row.put("receivedCents", toLong(cash.get("received_cents")));
        row.put("paidCents", toLong(cash.get("paid_cents")));
        row.put("refundCents", toLong(refund.get("refund_cents")));
        row.put("penaltyRetainedCents", toLong(refund.get("penalty_cents")));
        row.put("invoiceCount", toLong(invoice.get("invoice_count")));
        row.put("invoiceAmountCents", toLong(invoice.get("invoice_amount_cents")));
    }

    private List<Map<String, Object>> orderSalesRows(long tenantId, long storeId, LocalDateTime from,
                                                    LocalDateTime to, String caliber) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> source : queries.dailyOrderSales(tenantId, storeId, from, to)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("brandId", toLong(source.get("brand_id")));
            row.put("spuId", toLong(source.get("spu_id")));
            row.put("newOrderCount", toLong(source.get("order_count")));
            row.put("newOrderAmountCents", toLong(source.get("order_amount")));
            result.add(row);
        }
        return result;
    }

    private Map<String, Object> signedContractRow(long tenantId, long storeId, LocalDateTime from, LocalDateTime to) {
        Long count = queries.signedContracts(tenantId, storeId, from, to);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("brandId", 0L);
        row.put("spuId", 0L);
        row.put("signedContractCount", count == null ? 0L : count);
        return row;
    }

    private List<Map<String, Object>> deliverySalesRows(long tenantId, long storeId, LocalDateTime from,
                                                       LocalDateTime to) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> source : queries.dailyDeliverySales(tenantId, storeId, from, to)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("brandId", toLong(source.get("brand_id")));
            row.put("spuId", toLong(source.get("spu_id")));
            row.put("deliveryCount", toLong(source.get("delivery_count")));
            row.put("vehicleRevenueCents", toLong(source.get("vehicle_revenue_cents")));
            row.put("derivativeRevenueCents", toLong(source.get("derivative_revenue_cents")));
            row.put("financeCount", toLong(source.get("finance_count")));
            row.put("deliveryCycleDaysSum", toLong(source.get("cycle_days_sum")));
            row.put("deliveryCycleCount", toLong(source.get("delivery_count")));
            result.add(row);
        }
        return result;
    }

    private Map<String, Object> refundOrderRow(long tenantId, long storeId, LocalDateTime from, LocalDateTime to) {
        Long count = queries.refundedOrders(tenantId, storeId, from, to);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("brandId", 0L);
        row.put("spuId", 0L);
        row.put("refundOrderCount", count == null ? 0L : count);
        return row;
    }

    private Map<String, Object> blankSalesRow(long tenantId, long storeId, LocalDate date,
                                              long brandId, long spuId) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", IdWorker.getId());
        row.put("tenantId", tenantId);
        row.put("storeId", storeId);
        row.put("statDate", date);
        row.put("brandId", brandId);
        row.put("spuId", spuId);
        row.put("newOrderCount", 0L);
        row.put("newOrderAmountCents", 0L);
        row.put("signedContractCount", 0L);
        row.put("deliveryCount", 0L);
        row.put("deliveryRevenueCents", 0L);
        row.put("vehicleRevenueCents", 0L);
        row.put("derivativeRevenueCents", 0L);
        row.put("financeCount", 0L);
        row.put("deliveryCycleDaysSum", 0L);
        row.put("deliveryCycleCount", 0L);
        row.put("refundOrderCount", 0L);
        return row;
    }

    private Map<String, Object> blankInventoryRow(long tenantId, long storeId, LocalDate date,
                                                  long brandId, long spuId) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", IdWorker.getId());
        row.put("tenantId", tenantId);
        row.put("storeId", storeId);
        row.put("snapshotDate", date);
        row.put("brandId", brandId);
        row.put("spuId", spuId);
        row.put("inTransitCount", 0L);
        row.put("inStockCount", 0L);
        row.put("salesLockedCount", 0L);
        row.put("transferLockedCount", 0L);
        row.put("pdiPassedCount", 0L);
        row.put("damagedLockedCount", 0L);
        row.put("age030Count", 0L);
        row.put("age3160Count", 0L);
        row.put("age6190Count", 0L);
        row.put("age90PlusCount", 0L);
        row.put("certPledgedCount", 0L);
        row.put("stockPurchaseCostCents", 0L);
        return row;
    }

    private Map<String, Object> blankMonthlyRow(long tenantId, long storeId, String period,
                                                long brandId, boolean internalTransfer) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", IdWorker.getId());
        row.put("tenantId", tenantId);
        row.put("storeId", storeId);
        row.put("accountingPeriod", period);
        row.put("brandId", brandId);
        row.put("isInternalTransfer", internalTransfer);
        row.put("deliveryCount", 0L);
        row.put("deliveryRevenueCents", 0L);
        row.put("snapshotCostCents", 0L);
        row.put("snapshotGrossMarginCents", 0L);
        row.put("dynamicCostCents", 0L);
        row.put("dynamicGrossMarginCents", 0L);
        row.put("rebateDeductionCents", 0L);
        row.put("negativeMarginCount", 0L);
        row.put("internalTransferCount", 0L);
        row.put("internalTransferAmountCents", 0L);
        row.put("receivedCents", 0L);
        row.put("paidCents", 0L);
        row.put("refundCents", 0L);
        row.put("penaltyRetainedCents", 0L);
        row.put("invoiceCount", 0L);
        row.put("invoiceAmountCents", 0L);
        return row;
    }

    private void mergeSales(Map<String, Object> target, Map<String, Object> source) {
        for (String key : List.of("newOrderCount", "newOrderAmountCents", "signedContractCount",
                "deliveryCount", "deliveryRevenueCents", "vehicleRevenueCents", "derivativeRevenueCents",
                "financeCount", "deliveryCycleDaysSum", "deliveryCycleCount", "refundOrderCount")) {
            if (source.containsKey(key)) {
                long delta = toLong(source.get(key));
                if (delta != 0) {
                    target.put(key, toLong(target.get(key)) + delta);
                }
            }
        }
    }

    private boolean nonzeroSales(Map<String, Object> row) {
        return List.of("newOrderCount", "newOrderAmountCents", "signedContractCount",
                        "deliveryCount", "deliveryRevenueCents", "vehicleRevenueCents",
                        "derivativeRevenueCents", "financeCount", "deliveryCycleDaysSum",
                        "deliveryCycleCount", "refundOrderCount")
                .stream().anyMatch(key -> toLong(row.get(key)) != 0);
    }

    private void increment(Map<String, Object> row, String key) {
        row.put(key, toLong(row.get(key)) + 1);
    }

    private long toLong(Object value) {
        if (value == null) {
            return 0L;
        }
        if (value instanceof BigDecimal decimal) {
            return decimal.longValue();
        }
        return ((Number) value).longValue();
    }

    private LocalDateTime supportDateTime(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Timestamp timestamp) {
            return timestamp.toLocalDateTime();
        }
        if (value instanceof LocalDateTime dateTime) {
            return dateTime;
        }
        if (value instanceof java.sql.Date date) {
            return date.toLocalDate().atStartOfDay();
        }
        if (value instanceof LocalDate date) {
            return date.atStartOfDay();
        }
        return LocalDateTime.parse(value.toString().replace(' ', 'T'));
    }

    private String normalizePeriod(String period) {
        if (period == null || period.isBlank()) {
            return YearMonth.now().toString();
        }
        try {
            return YearMonth.parse(period.trim()).toString();
        } catch (Exception ex) {
            throw BizException.badRequest("accountingPeriod must use YYYY-MM");
        }
    }

    private LocalDate parseDate(String statDate) {
        try {
            return LocalDate.parse(statDate.trim());
        } catch (Exception ex) {
            throw BizException.badRequest("statDate must use YYYY-MM-DD");
        }
    }

    private long resolveSingleStore(TenantContext.CurrentUser current, Long requestedStoreId) {
        List<Long> stores = readModelMapper.listStoreIds(current.tenantId());
        if (requestedStoreId == null) {
            return current.currentStoreId() > 0 ? current.currentStoreId() : stores.getFirst();
        }
        if (!stores.contains(requestedStoreId)) {
            throw BizException.forbidden("Store is outside the current tenant");
        }
        return requestedStoreId;
    }

    private boolean isDisabledInTest() {
        return "false".equalsIgnoreCase(System.getProperty("erp.analytics.scheduler.enabled", "true"));
    }
}
