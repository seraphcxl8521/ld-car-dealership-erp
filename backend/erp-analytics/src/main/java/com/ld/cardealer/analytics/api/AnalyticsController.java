package com.ld.cardealer.analytics.api;

import com.ld.cardealer.analytics.application.AnalyticsExportService;
import com.ld.cardealer.analytics.application.AnalyticsQueryService;
import com.ld.cardealer.analytics.application.FinanceAnalyticsService;
import com.ld.cardealer.analytics.application.OperatingAnalyticsService;
import com.ld.cardealer.analytics.application.summary.AnalyticsSummaryService;
import com.ld.cardealer.common.ApiResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/analytics")
public class AnalyticsController {

    private final OperatingAnalyticsService operatingService;
    private final FinanceAnalyticsService financeService;
    private final AnalyticsExportService exportService;
    private final AnalyticsQueryService queryService;
    private final AnalyticsSummaryService summaryService;

    public AnalyticsController(OperatingAnalyticsService operatingService,
                               FinanceAnalyticsService financeService,
                               AnalyticsExportService exportService,
                               AnalyticsQueryService queryService,
                               AnalyticsSummaryService summaryService) {
        this.operatingService = operatingService;
        this.financeService = financeService;
        this.exportService = exportService;
        this.queryService = queryService;
        this.summaryService = summaryService;
    }

    @GetMapping("/operating/orders")
    public ApiResponse<AnalyticsModels.OperatingOrdersResponse> operatingOrders(
            @RequestParam(required = false) String period,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) Long brandId,
            @RequestParam(required = false) Long spuId,
            @RequestParam(required = false) Long skuId,
            @RequestParam(required = false) String timeCaliber,
            @RequestParam(required = false) Long salesConsultantId) {
        return ApiResponse.ok(operatingService.orders(new AnalyticsModels.AnalyticsFilter(
                period, startDate, endDate, storeId, brandId, spuId, skuId,
                timeCaliber, "SNAPSHOT", false, salesConsultantId)));
    }

    @GetMapping("/operating/inventory")
    public ApiResponse<AnalyticsModels.OperatingInventoryResponse> operatingInventory(
            @RequestParam(required = false) String period,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) Long brandId,
            @RequestParam(required = false) Long spuId,
            @RequestParam(required = false) Long skuId) {
        return ApiResponse.ok(operatingService.inventory(new AnalyticsModels.AnalyticsFilter(
                period, startDate, endDate, storeId, brandId, spuId, skuId,
                "DELIVERY", "SNAPSHOT", false, null)));
    }

    @GetMapping("/operating/customers")
    public ApiResponse<AnalyticsModels.OperatingCustomersResponse> operatingCustomers(
            @RequestParam(required = false) String period,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) Long brandId,
            @RequestParam(required = false) Long spuId,
            @RequestParam(required = false) Long skuId,
            @RequestParam(required = false) Long salesConsultantId) {
        return ApiResponse.ok(operatingService.customers(new AnalyticsModels.AnalyticsFilter(
                period, startDate, endDate, storeId, brandId, spuId, skuId,
                "DELIVERY", "SNAPSHOT", false, salesConsultantId)));
    }

    @GetMapping("/operating/aftersales")
    public ApiResponse<AnalyticsModels.OperatingAftersalesResponse> operatingAftersales(
            @RequestParam(required = false) String period,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) Long brandId,
            @RequestParam(required = false) Long spuId,
            @RequestParam(required = false) Long skuId) {
        return ApiResponse.ok(operatingService.aftersales(new AnalyticsModels.AnalyticsFilter(
                period, startDate, endDate, storeId, brandId, spuId, skuId,
                "SETTLEMENT", "SNAPSHOT", false, null)));
    }

    @GetMapping("/operating/crm")
    public ApiResponse<AnalyticsModels.OperatingCrmResponse> operatingCrm(
            @RequestParam(required = false) String period,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) Long brandId,
            @RequestParam(required = false) Long spuId,
            @RequestParam(required = false) Long skuId,
            @RequestParam(required = false) Long salesConsultantId) {
        return ApiResponse.ok(operatingService.crm(new AnalyticsModels.AnalyticsFilter(
                period, startDate, endDate, storeId, brandId, spuId, skuId,
                "DELIVERY", "SNAPSHOT", false, salesConsultantId)));
    }

    @GetMapping("/operating/drilldown")
    public ApiResponse<AnalyticsModels.DrilldownResponse> operatingDrilldown(
            @RequestParam String drillType,
            @RequestParam(required = false) String period,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) Long brandId,
            @RequestParam(required = false) Long spuId,
            @RequestParam(required = false) Long skuId,
            @RequestParam(required = false) String timeCaliber,
            @RequestParam(required = false) Long salesConsultantId) {
        return ApiResponse.ok(operatingService.drilldown(drillType,
                new AnalyticsModels.AnalyticsFilter(period, startDate, endDate, storeId, brandId,
                        spuId, skuId, timeCaliber, "SNAPSHOT", false, salesConsultantId)));
    }

    @GetMapping("/finance/profit")
    public ApiResponse<AnalyticsModels.FinanceProfitResponse> financeProfit(
            @RequestParam(required = false) String period,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) Long brandId,
            @RequestParam(required = false) String marginCaliber,
            @RequestParam(required = false) Boolean consolidated) {
        return ApiResponse.ok(financeService.profit(new AnalyticsModels.AnalyticsFilter(
                period, startDate, endDate, storeId, brandId, null, null,
                "DELIVERY", marginCaliber, consolidated, null)));
    }

    @GetMapping("/finance/cashflow")
    public ApiResponse<AnalyticsModels.FinanceCashflowResponse> financeCashflow(
            @RequestParam(required = false) String period,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) Long brandId,
            @RequestParam(required = false) Boolean consolidated) {
        return ApiResponse.ok(financeService.cashflow(new AnalyticsModels.AnalyticsFilter(
                period, startDate, endDate, storeId, brandId, null, null,
                "DELIVERY", "SNAPSHOT", consolidated, null)));
    }

    @GetMapping("/finance/risk")
    public ApiResponse<AnalyticsModels.FinanceRiskResponse> financeRisk(
            @RequestParam(required = false) String period,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) Long brandId,
            @RequestParam(required = false) Boolean consolidated) {
        return ApiResponse.ok(financeService.risk(new AnalyticsModels.AnalyticsFilter(
                period, startDate, endDate, storeId, brandId, null, null,
                "DELIVERY", "SNAPSHOT", consolidated, null)));
    }

    @GetMapping("/finance/compliance")
    public ApiResponse<AnalyticsModels.FinanceComplianceResponse> financeCompliance(
            @RequestParam(required = false) String period,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) Long brandId) {
        return ApiResponse.ok(financeService.compliance(new AnalyticsModels.AnalyticsFilter(
                period, startDate, endDate, storeId, brandId, null, null,
                "DELIVERY", "SNAPSHOT", false, null)));
    }

    @GetMapping("/finance/drilldown")
    public ApiResponse<AnalyticsModels.DrilldownResponse> financeDrilldown(
            @RequestParam String drillType,
            @RequestParam(required = false) String period,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) Long brandId,
            @RequestParam(required = false) String marginCaliber,
            @RequestParam(required = false) Boolean consolidated) {
        return ApiResponse.ok(financeService.drilldown(drillType,
                new AnalyticsModels.AnalyticsFilter(period, startDate, endDate, storeId, brandId,
                        null, null, "DELIVERY", marginCaliber, consolidated, null)));
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(
            @RequestParam(required = false) String report,
            @RequestParam(required = false) String drillType,
            @RequestParam(required = false) String period,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) Long brandId,
            @RequestParam(required = false) String timeCaliber,
            @RequestParam(required = false) String marginCaliber,
            @RequestParam(required = false) Boolean consolidated) {
        byte[] body = exportService.export(report, drillType, new AnalyticsModels.AnalyticsFilter(
                period, startDate, endDate, storeId, brandId, null, null,
                timeCaliber, marginCaliber, consolidated, null));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"analytics-" + (report == null ? "operating" : report) + ".csv\"")
                .contentType(new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
                .body(body);
    }

    @PostMapping("/query")
    public ApiResponse<AnalyticsQueryService.AnalyticsQueryResult> query(
            @RequestBody AnalyticsQueryService.AnalyticsQuerySpec spec) {
        return ApiResponse.ok(queryService.query(spec));
    }

    @PostMapping("/recalc")
    public ApiResponse<Map<String, Object>> recalc(
            @RequestBody(required = false) Map<String, Object> body) {
        String period = body == null ? null : stringValue(body.get("accountingPeriod"));
        Long storeId = body == null ? null : longValue(body.get("storeId"));
        String statDate = body == null ? null : stringValue(body.get("statDate"));
        return ApiResponse.ok(summaryService.manualRecalc(period, storeId, statDate));
    }

    private String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private Long longValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        return Long.parseLong(String.valueOf(value).trim());
    }
}
