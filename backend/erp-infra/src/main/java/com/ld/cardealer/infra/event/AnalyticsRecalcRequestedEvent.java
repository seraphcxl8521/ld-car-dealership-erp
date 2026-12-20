package com.ld.cardealer.infra.event;

public record AnalyticsRecalcRequestedEvent(long tenantId, long storeId, String accountingPeriod,
                                            Long vehicleUnitId) {
}
