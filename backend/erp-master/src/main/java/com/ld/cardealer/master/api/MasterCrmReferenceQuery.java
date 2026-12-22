package com.ld.cardealer.master.api;

import com.ld.cardealer.infra.port.CrmReferenceQuery;
import com.ld.cardealer.master.infrastructure.VehicleSkuMapper;
import org.springframework.stereotype.Component;

@Component
public class MasterCrmReferenceQuery implements CrmReferenceQuery {

    private final VehicleSkuMapper vehicleSkuMapper;

    public MasterCrmReferenceQuery(VehicleSkuMapper vehicleSkuMapper) {
        this.vehicleSkuMapper = vehicleSkuMapper;
    }

    @Override
    public String fuelType(long tenantId, long vehicleSkuId) {
        var sku = vehicleSkuMapper.selectById(vehicleSkuId);
        if (sku == null || !sku.getTenantId().equals(tenantId)) {
            return null;
        }
        return sku.getFuelType();
    }

    @Override
    public Long brandId(long tenantId, long vehicleSkuId) {
        var sku = vehicleSkuMapper.selectById(vehicleSkuId);
        if (sku == null || !sku.getTenantId().equals(tenantId)) {
            return null;
        }
        return vehicleSkuMapper.findBrandId(tenantId, vehicleSkuId);
    }
}
