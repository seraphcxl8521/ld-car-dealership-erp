package com.ld.cardealer.infra.port;

import java.util.Collection;
import java.util.List;
import java.util.Map;

public interface PartCatalogQuery {

    record PartSkuInfo(String skuCode, String skuName, long retailPriceCents, long brandId,
                       long refCostCents, String status) {
    }

    PartSkuInfo partSku(long tenantId, long partSkuId);

    boolean isStoreAuthorizedForPart(long tenantId, long storeId, long partSkuId);

    boolean isActivePartSkuAuthorizedForStore(long tenantId, long storeId, long partSkuId);

    boolean isStoreAuthorizedForBrand(long tenantId, long storeId, long brandId);

    boolean partWarehouseExists(long tenantId, long storeId, long warehouseId);

    boolean warehouseExists(long tenantId, long storeId, long warehouseId);

    Map<Long, String> supplierNames(long tenantId, Collection<Long> supplierIds);

    List<String> partSkuLabels(long tenantId, Collection<Long> partSkuIds);
}
