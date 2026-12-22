package com.ld.cardealer.master.application;

import com.ld.cardealer.infra.port.PartCatalogQuery;
import com.ld.cardealer.infra.port.IamRoleLookupQuery;
import com.ld.cardealer.master.infrastructure.MasterPartCatalogQueryMapper;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class MasterPartCatalogQueryAdapter implements PartCatalogQuery {

    private final MasterPartCatalogQueryMapper mapper;
    private final IamRoleLookupQuery iamRoleLookupQuery;

    public MasterPartCatalogQueryAdapter(MasterPartCatalogQueryMapper mapper,
                                         IamRoleLookupQuery iamRoleLookupQuery) {
        this.mapper = mapper;
        this.iamRoleLookupQuery = iamRoleLookupQuery;
    }

    @Override
    public PartSkuInfo partSku(long tenantId, long partSkuId) {
        Map<String, Object> row = mapper.partSku(tenantId, partSkuId);
        if (row == null) {
            return null;
        }
        return new PartSkuInfo(
                String.valueOf(row.get("sku_code")),
                String.valueOf(row.get("sku_name")),
                ((Number) row.get("retail_price_cents")).longValue(),
                ((Number) row.get("brand_id")).longValue(),
                row.get("ref_cost_cents") == null ? 0L : ((Number) row.get("ref_cost_cents")).longValue(),
                String.valueOf(row.get("status")));
    }

    @Override
    public boolean isStoreAuthorizedForPart(long tenantId, long storeId, long partSkuId) {
        Long brandId = mapper.findPartBrandId(tenantId, partSkuId);
        return brandId != null && iamRoleLookupQuery.isStoreAuthorizedForBrand(
                tenantId, storeId, brandId);
    }

    @Override
    public boolean isActivePartSkuAuthorizedForStore(long tenantId, long storeId, long partSkuId) {
        Map<String, Object> row = mapper.findPartSkuStatusAndBrand(tenantId, partSkuId);
        if (row == null || !"ACTIVE".equals(row.get("sku_status"))
                || !"ACTIVE".equals(row.get("spu_status"))) {
            return false;
        }
        return iamRoleLookupQuery.isStoreAuthorizedForBrand(
                tenantId, storeId, ((Number) row.get("brand_id")).longValue());
    }

    @Override
    public boolean isStoreAuthorizedForBrand(long tenantId, long storeId, long brandId) {
        return iamRoleLookupQuery.isStoreAuthorizedForBrand(tenantId, storeId, brandId);
    }

    @Override
    public boolean partWarehouseExists(long tenantId, long storeId, long warehouseId) {
        Long count = mapper.countPartWarehouse(tenantId, storeId, warehouseId);
        return count != null && count > 0;
    }

    @Override
    public boolean warehouseExists(long tenantId, long storeId, long warehouseId) {
        Long count = mapper.countWarehouse(tenantId, storeId, warehouseId);
        return count != null && count > 0;
    }

    @Override
    public Map<Long, String> supplierNames(long tenantId, Collection<Long> supplierIds) {
        Map<Long, String> result = new LinkedHashMap<>();
        if (supplierIds == null || supplierIds.isEmpty()) {
            return result;
        }
        for (Map<String, Object> row : mapper.supplierNames(tenantId, supplierIds)) {
            result.put(((Number) row.get("id")).longValue(), String.valueOf(row.get("supplier_name")));
        }
        return result;
    }

    @Override
    public List<String> partSkuLabels(long tenantId, Collection<Long> partSkuIds) {
        if (partSkuIds == null || partSkuIds.isEmpty()) {
            return List.of();
        }
        return mapper.partSkuLabels(tenantId, partSkuIds);
    }
}
