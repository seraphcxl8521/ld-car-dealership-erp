package com.ld.cardealer.analytics.api;

import java.util.List;
import java.util.Map;

public final class AnalyticsModels {

    private AnalyticsModels() {
    }

    public record AnalyticsFilter(String period, String startDate, String endDate, Long storeId,
                                  Long brandId, Long spuId, Long skuId, String timeCaliber,
                                  String marginCaliber, Boolean consolidated, Long salesConsultantId) {
        public AnalyticsFilter {
            if (timeCaliber == null || timeCaliber.isBlank()) {
                timeCaliber = "DELIVERY";
            }
            if (marginCaliber == null || marginCaliber.isBlank()) {
                marginCaliber = "SNAPSHOT";
            }
        }
    }

    public record MetricValue(String code, String label, String unit, Long cents, Double ratio,
                              Long count, String caliber) {
    }

    public record TimeSeriesPoint(String period, long count, long revenueCents, long vehicleRevenueCents,
                                  long derivativeRevenueCents, Long grossMarginCents, Double grossMarginRate) {
        public TimeSeriesPoint(String period, long count, long revenueCents, long vehicleRevenueCents,
                               long derivativeRevenueCents) {
            this(period, count, revenueCents, vehicleRevenueCents, derivativeRevenueCents, null, null);
        }
    }

    public record TrendPoint(String period, long orderCount, long orderAmountCents,
                             long deliveryCount, long deliveryRevenueCents,
                             long financeCount, long newCustomerCount, Long grossMarginCents,
                             Double grossMarginRate) {
    }

    public record OperatingOrdersResponse(String timeCaliber, String scopeType,
                                         List<MetricValue> metrics, List<TimeSeriesPoint> trend,
                                         List<Map<String, Object>> funnel,
                                         List<Map<String, Object>> brandRanking,
                                         List<Map<String, Object>> storeRanking,
                                         List<Map<String, Object>> orders,
                                         List<String> allowedTabs) {
        public OperatingOrdersResponse(String timeCaliber, String scopeType,
                                       List<MetricValue> metrics, List<TimeSeriesPoint> trend,
                                       List<Map<String, Object>> funnel,
                                       List<Map<String, Object>> brandRanking,
                                       List<Map<String, Object>> storeRanking,
                                       List<Map<String, Object>> orders) {
            this(timeCaliber, scopeType, metrics, trend, funnel, brandRanking, storeRanking, orders,
                    List.of());
        }
    }

    public record OperatingInventoryResponse(boolean costVisible, List<MetricValue> metrics,
                                             List<Map<String, Object>> structure,
                                             List<Map<String, Object>> ageBuckets,
                                             List<Map<String, Object>> certDistribution,
                                             List<Map<String, Object>> brandSellThrough,
                                             List<Map<String, Object>> timeoutLocks,
                                             List<Map<String, Object>> vehicles) {
    }

    public record OperatingCustomersResponse(List<MetricValue> metrics,
                                             List<Map<String, Object>> sourceDistribution,
                                             List<Map<String, Object>> brandDistribution,
                                             List<Map<String, Object>> customers) {
    }

    public record OperatingAftersalesResponse(String timeCaliber, boolean costVisible,
                                              Long fifoCostCents, Long partStockCostCents,
                                              Long slowMovingCostCents, Long directMarginCents,
                                              Double partMarginRate, Double partDioDays,
                                              List<MetricValue> metrics,
                                              List<Map<String, Object>> repairTypes,
                                              List<Map<String, Object>> trend,
                                              List<Map<String, Object>> workOrders,
                                              List<Map<String, Object>> slowMovingParts,
                                              List<Map<String, Object>> lowStockParts) {
    }

    public record OperatingCrmResponse(boolean selfOnly, boolean costVisible, List<MetricValue> metrics,
                                       List<Map<String, Object>> funnel,
                                       List<Map<String, Object>> channelRanking,
                                       List<Map<String, Object>> careStats,
                                       List<Map<String, Object>> retention,
                                       List<Map<String, Object>> leads) {
    }

    public record DrilldownResponse(String drillType, String timeCaliber, String marginCaliber,
                                    int total, List<Map<String, Object>> rows) {
    }

    public record FinanceProfitResponse(String marginCaliber, boolean consolidated,
                                        List<MetricValue> metrics, List<TrendPoint> trend,
                                        List<Map<String, Object>> brandRanking,
                                        List<Map<String, Object>> storeRanking,
                                        List<Map<String, Object>> costStructure,
                                        List<Map<String, Object>> alerts,
                                        List<Map<String, Object>> vehicles) {
    }

    public record FinanceCashflowResponse(List<MetricValue> metrics,
                                          List<Map<String, Object>> channelDistribution,
                                          List<Map<String, Object>> pendingReviews,
                                          List<Map<String, Object>> refunds) {
    }

    public record FinanceRiskResponse(List<MetricValue> metrics,
                                      List<Map<String, Object>> agingBuckets,
                                      List<Map<String, Object>> receivables,
                                      List<Map<String, Object>> specialDeliveryExposures) {
    }

    public record FinanceComplianceResponse(List<Map<String, Object>> periodMatrix,
                                            List<Map<String, Object>> invoiceStats,
                                            List<Map<String, Object>> reconciliationSummary,
                                            List<Map<String, Object>> payableSummary) {
    }
}
