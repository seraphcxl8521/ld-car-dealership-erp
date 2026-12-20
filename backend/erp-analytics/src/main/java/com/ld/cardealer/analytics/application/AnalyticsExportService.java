package com.ld.cardealer.analytics.application;

import com.ld.cardealer.analytics.api.AnalyticsModels;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.Money;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class AnalyticsExportService {

    public static final int MAX_EXPORT_ROWS = 50_000;

    private final AnalyticsSupport support;
    private final OperatingAnalyticsService operatingService;
    private final FinanceAnalyticsService financeService;
    private final AuditService auditService;

    public AnalyticsExportService(AnalyticsSupport support, OperatingAnalyticsService operatingService,
                                  FinanceAnalyticsService financeService, AuditService auditService) {
        this.support = support;
        this.operatingService = operatingService;
        this.financeService = financeService;
        this.auditService = auditService;
    }

    public byte[] export(String report, String drillType, AnalyticsModels.AnalyticsFilter filter) {
        TenantContext.CurrentUser current = support.requireAnalyticsViewer();
        support.requireExporter(current);
        String normalizedReport = report == null || report.isBlank() ? "OPERATING" : report.trim().toUpperCase();
        String normalizedDrill = drillType == null ? "" : drillType.trim().toUpperCase();
        List<Map<String, Object>> rows;
        List<String> headers;
        if (normalizedReport.startsWith("FINANCE") || normalizedReport.equals("NEGATIVE_MARGIN")
                || normalizedReport.equals("SPECIAL_DELIVERY") || normalizedReport.equals("RECONCILIATION")
                || normalizedReport.equals("RECEIVABLES")) {
            support.requireFinanceViewer(current);
            AnalyticsModels.AnalyticsFilter effectiveFilter = filter == null
                    ? new AnalyticsModels.AnalyticsFilter(null, null, null, null, null, null, null,
                    "DELIVERY", "SNAPSHOT", false, null)
                    : filter;
            rows = financeService.drilldown(normalizedDrill.isEmpty() ? "MARGIN_VEHICLES" : normalizedDrill,
                    effectiveFilter).rows();
            headers = List.of("deliveryId", "orderNo", "storeName", "vin", "brandName", "skuName",
                    "deliveredAt", "revenueCents", "snapshotGrossMarginCents", "dynamicGrossMarginCents",
                    "grossMarginCents", "grossMarginRate");
        } else if (normalizedReport.startsWith("AFTERSALES") || normalizedDrill.startsWith("AFTERSALES_")) {
            support.requireAftersalesViewer();
            String type = normalizedDrill.isEmpty() ? "AFTERSALES_WORK_ORDERS" : normalizedDrill;
            rows = operatingService.drilldown(type, filter).rows();
            if (type.equals("AFTERSALES_SLOW_PARTS") || type.equals("AFTERSALES_LOW_STOCK")) {
                headers = List.of("stockId", "storeId", "warehouseId", "warehouseName", "partSkuId",
                        "partCode", "partName", "onHandQty", "availableQty", "minSafetyQty",
                        "lastOutboundAt", "ageDays", "stockCostCents");
            } else {
                headers = support.costFlag(current).equals("COST")
                        ? List.of("workOrderId", "workOrderNo", "storeId", "origWorkOrderId", "vin",
                        "repairType", "status", "settledAt", "closedAt", "laborRevenueCents",
                        "partRevenueCents", "netRevenueCents", "fifoCostCents", "directMarginCents",
                        "reversalRefundCents", "reversalSupplementCents")
                        : List.of("workOrderId", "workOrderNo", "storeId", "origWorkOrderId", "vin",
                        "repairType", "status", "settledAt", "closedAt", "laborRevenueCents",
                        "partRevenueCents", "netRevenueCents", "reversalRefundCents",
                        "reversalSupplementCents");
            }
        } else if (normalizedReport.startsWith("CRM") || normalizedDrill.startsWith("CRM_")) {
            String type = normalizedDrill.isEmpty() ? "CRM_LEADS" : normalizedDrill;
            rows = operatingService.drilldown(type, filter).rows();
            if (type.equals("CRM_LEADS")) {
                headers = List.of("leadId", "storeId", "leadNo", "customerId", "customerName",
                        "ownerUserId", "channelId", "channelName", "parentChannelName", "campaignId",
                        "campaignName", "status", "intentionLevel", "convertedOrderId", "lostReason",
                        "createdAt", "updatedAt");
            } else if (type.equals("CRM_OVERDUE_CARE")) {
                headers = List.of("id", "storeId", "taskNo", "careType", "customerId",
                        "customerVehicleId", "vin", "dueDate", "assigneeUserId", "status",
                        "followResult", "appointmentId", "completedAt", "createdAt");
            } else {
                headers = List.of("vehicleId", "vin", "customerId", "brandName", "modelName",
                        "soldStoreId", "soldStoreName", "soldOrderId", "deliveredAt",
                        "lastServiceStoreId", "lastServiceStoreName", "lastServiceAt",
                        "lastServiceMileageKm", "retentionCategory");
            }
        } else {
            String type = normalizedDrill.isEmpty() ? "DELIVERY_ORDERS" : normalizedDrill;
            if (type.contains("INVENTORY") || type.contains("OVER_AGE") || type.contains("DAMAGE")
                    || type.contains("LOCK")) {
                support.requireInventoryViewer(current);
            }
            rows = operatingService.drilldown(type, filter).rows();
            headers = List.of("orderId", "orderNo", "vin", "storeId", "brandName", "spuName", "skuName",
                    "deliveredAt", "accountingPeriod", "revenueCents", "derivativeRevenueCents");
        }
        if (rows.size() > MAX_EXPORT_ROWS) {
            throw BizException.badRequest("Export exceeds " + MAX_EXPORT_ROWS + " rows; narrow the filters");
        }
        StringBuilder csv = new StringBuilder("\uFEFF");
        csv.append(String.join(",", headers)).append("\r\n");
        for (Map<String, Object> row : rows) {
            List<String> cells = new ArrayList<>();
            for (String header : headers) {
                cells.add(formatCell(header, row.get(header)));
            }
            csv.append(String.join(",", cells)).append("\r\n");
        }
        String scopeSummary = current.dataScope() + ":" + current.currentStoreId();
        String filterSummary = filter == null ? "default" : String.valueOf(filter);
        auditService.record("SENSITIVE_READ", "ANALYTICS_EXPORTED", "ANALYTICS_EXPORT", null,
                normalizedReport + (normalizedDrill.isEmpty() ? "" : ":" + normalizedDrill), null,
                "report=" + normalizedReport + "; scope=" + scopeSummary + "; filters=" + filterSummary
                        + "; rows=" + rows.size(), "SUCCESS");
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    private String formatCell(String header, Object value) {
        if (value == null) {
            return "";
        }
        if (header.endsWith("Cents") && value instanceof Number number) {
            return Money.yuan(number.longValue());
        }
        String text = String.valueOf(value);
        if (text.contains(",") || text.contains("\"") || text.contains("\n")) {
            return "\"" + text.replace("\"", "\"\"") + "\"";
        }
        return text;
    }
}
