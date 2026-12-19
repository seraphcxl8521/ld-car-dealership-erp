package com.ld.cardealer.infra.port;

public interface CrmReferenceQuery {

    String fuelType(long tenantId, long vehicleSkuId);

    Long brandId(long tenantId, long vehicleSkuId);
}
