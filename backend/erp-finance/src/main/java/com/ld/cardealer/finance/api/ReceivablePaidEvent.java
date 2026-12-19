package com.ld.cardealer.finance.api;

public record ReceivablePaidEvent(long tenantId, long storeId, String bizType, long bizId) {

    public ReceivablePaidEvent(long tenantId, long storeId, long bizId) {
        this(tenantId, storeId, "VEHICLE_SALES", bizId);
    }
}
