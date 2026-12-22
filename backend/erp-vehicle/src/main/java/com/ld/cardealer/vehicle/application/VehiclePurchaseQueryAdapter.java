package com.ld.cardealer.vehicle.application;

import com.ld.cardealer.infra.port.VehiclePurchaseQuery;
import com.ld.cardealer.vehicle.infrastructure.PurchaseMapper;
import org.springframework.stereotype.Component;

@Component
public class VehiclePurchaseQueryAdapter implements VehiclePurchaseQuery {

    private final PurchaseMapper purchaseMapper;

    public VehiclePurchaseQueryAdapter(PurchaseMapper purchaseMapper) {
        this.purchaseMapper = purchaseMapper;
    }

    @Override
    public Long findStoreId(long tenantId, long purchaseOrderId) {
        return purchaseMapper.findStoreId(tenantId, purchaseOrderId);
    }
}
