package com.ld.cardealer.infra.port;

public interface VehicleCatalogReferenceQuery {

    long countActiveVehiclesBySku(long tenantId, long vehicleSkuId);
}
