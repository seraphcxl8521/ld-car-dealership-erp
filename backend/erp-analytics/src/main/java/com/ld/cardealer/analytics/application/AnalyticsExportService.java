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
import java.util.Set;

@Service
public class AnalyticsExportService {

    public static final int MAX_EXPORT_ROWS = 50_000;

    private static final List<String> NEW_ORDER_HEADERS = List.of(
            "orderId", "orderNo", "vin", "storeId", "customerId", "salesConsultantId",
            "brandName", "spuName", "skuName", "status", "orderMode", "paymentMethod",
            "createdAt", "deliveredAt", "revenueCents");
    private static final List<String> DELIVERY_ORDER_HEADERS = List.of(
            "orderId", "orderNo", "vin", "storeId", "customerId", "salesConsultantId",
            "brandName", "spuName", "skuName", "paymentMethod", "orderMode", "deliveredAt",
            "accountingPeriod", "deliveryApprovalId", "certificateHandedOver",
            "vehicleRevenueCents", "derivativeRevenueCents", "revenueCents");
    private static final List<String> INVENTORY_HEADERS = List.of(
            "vehicleId", "storeId", "vin", "brandName", "spuName", "skuName", "status",
            "damageStatus", "certStatus", "pdiStatus", "lockedBizType", "lockedBizId",
            "lockExpireAt", "inboundAt", "ageDays", "ageWarning", "purchasePriceCents");
    private static final List<String> AFTERSALES_WORK_ORDER_HEADERS = List.of(
            "workOrderId", "workOrderNo", "storeId", "origWorkOrderId", "vin", "repairType",
            "status", "settledAt", "closedAt", "laborRevenueCents", "partRevenueCents",
            "netRevenueCents", "fifoCostCents", "directMarginCents", "reversalRefundCents",
            "reversalSupplementCents");
    private static final List<String> AFTERSALES_WORK_ORDER_HEADERS_NO_COST = List.of(
            "workOrderId", "workOrderNo", "storeId", "origWorkOrderId", "vin", "repairType",
            "status", "settledAt", "closedAt", "laborRevenueCents", "partRevenueCents",
            "netRevenueCents", "reversalRefundCents", "reversalSupplementCents");
    private static final List<String> AFTERSALES_PART_HEADERS = List.of(
            "stockId", "storeId", "warehouseId", "warehouseName", "partSkuId", "partCode",
            "partName", "onHandQty", "availableQty", "minSafetyQty", "lastOutboundAt",
            "ageDays", "stockCostCents");
    private static final List<String> CRM_LEAD_HEADERS = List.of(
            "leadId", "storeId", "leadNo", "customerId", "customerName", "ownerUserId",
            "channelId", "channelName", "parentChannelName", "campaignId", "campaignName",
            "status", "intentionLevel", "convertedOrderId", "lostReason", "createdAt", "updatedAt");
    private static final List<String> CRM_CARE_HEADERS = List.of(
            "id", "storeId", "taskNo", "careType", "customerId", "customerVehicleId", "vin",
            "dueDate", "assigneeUserId", "status", "followResult", "appointmentId",
            "completedAt", "createdAt");
    private static final List<String> CRM_RETENTION_HEADERS = List.of(
            "vehicleId", "vin", "customerId", "brandName", "modelName", "soldStoreId",
            "soldStoreName", "soldOrderId", "deliveredAt", "lastServiceStoreId",
            "lastServiceStoreName", "lastServiceAt", "lastServiceMileageKm", "retentionCategory");
    private static final List<String> FINANCE_MARGIN_HEADERS = List.of(
            "deliveryId", "orderNo", "storeName", "vin", "brandName", "skuName", "deliveredAt",
            "revenueCents", "snapshotGrossMarginCents", "dynamicGrossMarginCents",
            "grossMarginCents", "grossMarginRate");
    private static final List<String> FINANCE_RECONCILIATION_HEADERS = List.of(
            "id", "storeId", "batchId", "diffType", "payOrderNo", "extTradeNo",
            "channelAmountCents", "localAmountCents", "handleStatus", "handleAction",
            "handleRemark", "handledBy", "handledAt", "createdAt", "billDate", "batchNo");
    private static final List<String> FINANCE_RECEIVABLE_HEADERS = List.of(
            "receivableId", "storeId", "arNo", "bizType", "bizId", "payerName", "feeCategory",
            "receivableCents", "receivedCents", "outstandingCents", "status", "createdAt");
    private static final List<String> FINANCE_SPECIAL_DELIVERY_HEADERS = List.of(
            "deliveryId", "orderId", "orderNo", "storeId", "vin", "vehicleUnitId", "deliveredAt",
            "accountingPeriod", "deliveryApprovalId", "certificateHandedOver", "customerId",
            "outstandingCents", "loanOutstandingCents", "approvalInstanceId", "revenueCents");
    private static final Set<String> FINANCE_REPORTS = Set.of(
            "NEGATIVE_MARGIN", "LOW_MARGIN", "MARGIN_VEHICLES", "SPECIAL_DELIVERY",
            "SPECIAL_DELIVERY_EXPOSURE", "RECONCILIATION", "RECONCILIATION_DIFF",
            "RECONCILIATION_DIFFS", "RECEIVABLES", "AR_AGING");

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
        TenantContext.CurrentUser current = TenantContext.require();
        support.requireExporter(current);
        String normalizedReport = report == null || report.isBlank() ? "OPERATING" : report.trim().toUpperCase();
        String normalizedDrill = drillType == null ? "" : drillType.trim().toUpperCase();
        List<Map<String, Object>> rows;
        List<String> headers;
        if (normalizedReport.startsWith("FINANCE") || FINANCE_REPORTS.contains(normalizedReport)) {
            support.requireFinanceViewer(current);
            AnalyticsModels.AnalyticsFilter effectiveFilter = filter == null
                    ? new AnalyticsModels.AnalyticsFilter(null, null, null, null, null, null, null,
                    "DELIVERY", "SNAPSHOT", false, null)
                    : filter;
            String type = normalizedDrill.isEmpty() ? defaultFinanceDrill(normalizedReport) : normalizedDrill;
            rows = financeService.drilldown(type, effectiveFilter).rows();
            headers = financeHeaders(type);
        } else if (normalizedReport.startsWith("AFTERSALES") || normalizedDrill.startsWith("AFTERSALES_")) {
            support.requireAftersalesViewer();
            String type = normalizedDrill.isEmpty() ? "AFTERSALES_WORK_ORDERS" : normalizedDrill;
            rows = operatingService.drilldown(type, filter).rows();
            if ("AFTERSALES_SLOW_PARTS".equals(type) || "AFTERSALES_LOW_STOCK".equals(type)) {
                headers = support.canViewAftersalesCost(current)
                        ? AFTERSALES_PART_HEADERS
                        : AFTERSALES_PART_HEADERS.stream().filter(header -> !"stockCostCents".equals(header)).toList();
            } else {
                headers = support.canViewAftersalesCost(current)
                        ? AFTERSALES_WORK_ORDER_HEADERS : AFTERSALES_WORK_ORDER_HEADERS_NO_COST;
            }
        } else if (normalizedReport.startsWith("CRM") || normalizedDrill.startsWith("CRM_")) {
            support.requireCrmViewer();
            String type = normalizedDrill.isEmpty() ? "CRM_LEADS" : normalizedDrill;
            rows = operatingService.drilldown(type, filter).rows();
            headers = switch (type) {
                case "CRM_LEADS" -> CRM_LEAD_HEADERS;
                case "CRM_OVERDUE_CARE" -> CRM_CARE_HEADERS;
                default -> CRM_RETENTION_HEADERS;
            };
        } else {
            String type = normalizedDrill.isEmpty() ? "DELIVERY_ORDERS" : normalizedDrill;
            if (type.contains("INVENTORY") || type.contains("OVER_AGE") || type.contains("DAMAGE")
                    || type.contains("LOCK")) {
                support.requireInventoryViewer(current);
            } else {
                support.requireOrdersViewer();
            }
            rows = operatingService.drilldown(type, filter).rows();
            if (type.contains("INVENTORY") || type.contains("OVER_AGE") || type.contains("DAMAGE")
                    || type.contains("LOCK")) {
                headers = current.canViewVehicleCost()
                        ? INVENTORY_HEADERS
                        : INVENTORY_HEADERS.stream().filter(header -> !"purchasePriceCents".equals(header)).toList();
            } else if ("NEW_ORDERS".equals(type)) {
                headers = NEW_ORDER_HEADERS;
            } else {
                headers = DELIVERY_ORDER_HEADERS;
            }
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

    private String defaultFinanceDrill(String report) {
        return switch (report) {
            case "SPECIAL_DELIVERY", "SPECIAL_DELIVERY_EXPOSURE" -> "SPECIAL_DELIVERY";
            case "RECONCILIATION", "RECONCILIATION_DIFF", "RECONCILIATION_DIFFS" -> "RECONCILIATION_DIFF";
            case "RECEIVABLES", "AR_AGING" -> "RECEIVABLES";
            default -> "MARGIN_VEHICLES";
        };
    }

    private List<String> financeHeaders(String type) {
        return switch (type) {
            case "SPECIAL_DELIVERY", "SPECIAL_DELIVERY_EXPOSURE" -> FINANCE_SPECIAL_DELIVERY_HEADERS;
            case "RECONCILIATION_DIFF", "RECONCILIATION_DIFFS" -> FINANCE_RECONCILIATION_HEADERS;
            case "RECEIVABLES", "AR_AGING" -> FINANCE_RECEIVABLE_HEADERS;
            default -> FINANCE_MARGIN_HEADERS;
        };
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
