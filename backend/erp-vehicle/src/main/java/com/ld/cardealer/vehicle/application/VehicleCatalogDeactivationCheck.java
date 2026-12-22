package com.ld.cardealer.vehicle.application;

import com.ld.cardealer.infra.port.VehicleCatalogReferenceQuery;
import com.ld.cardealer.vehicle.infrastructure.VehicleMapper;
import org.springframework.stereotype.Component;

@Component
public class VehicleCatalogDeactivationCheck implements VehicleCatalogReferenceQuery {

    private final VehicleMapper vehicleMapper;

    public VehicleCatalogDeactivationCheck(VehicleMapper vehicleMapper) {
        this.vehicleMapper = vehicleMapper;
    }

    @Override
    public long countActiveVehiclesBySku(long tenantId, long vehicleSkuId) {
        Long count = vehicleMapper.countActiveBySku(tenantId, vehicleSkuId);
        return count == null ? 0L : count;
    }
}
