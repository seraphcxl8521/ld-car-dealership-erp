package com.ld.cardealer.infra.event;

public record VehicleLockExpiredEvent(
        long tenantId,
        long storeId,
        long vehicleUnitId,
        Long salesOrderId,
        String vin
) {
}
