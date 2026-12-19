package com.ld.cardealer.infra.event;

public record CertificateHandedOverEvent(long tenantId, long storeId, long vehicleUnitId, String vin) {
}
