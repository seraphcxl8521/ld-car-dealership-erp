package com.ld.cardealer.infra.port;

public interface SalesCatalogReferenceQuery {

    long countOpenOrdersByVehicleSku(long tenantId, long vehicleSkuId);
}
