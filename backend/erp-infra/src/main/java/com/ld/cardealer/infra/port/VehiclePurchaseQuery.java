package com.ld.cardealer.infra.port;

public interface VehiclePurchaseQuery {

    Long findStoreId(long tenantId, long purchaseOrderId);
}
