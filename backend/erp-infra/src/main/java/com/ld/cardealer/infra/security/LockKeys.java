package com.ld.cardealer.infra.security;

public final class LockKeys {

    private LockKeys() {
    }

    public static String vehicle(long tenantId, String vin) {
        return "lock:vin:" + tenantId + ":" + vin;
    }

    public static String partStockBySku(long tenantId, long storeId, long partSkuId) {
        return "lock:part:" + tenantId + ":" + storeId + ":*:" + partSkuId;
    }

    public static String stocktakeWarehouse(long tenantId, long storeId, long warehouseId) {
        return "lock:stocktake:" + tenantId + ":" + storeId + ":" + warehouseId;
    }
}
