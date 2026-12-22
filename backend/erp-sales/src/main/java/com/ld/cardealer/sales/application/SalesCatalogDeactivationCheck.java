package com.ld.cardealer.sales.application;

import com.ld.cardealer.infra.port.SalesCatalogReferenceQuery;
import com.ld.cardealer.sales.infrastructure.SalesOrderMapper;
import org.springframework.stereotype.Component;

@Component
public class SalesCatalogDeactivationCheck implements SalesCatalogReferenceQuery {

    private final SalesOrderMapper salesOrderMapper;

    public SalesCatalogDeactivationCheck(SalesOrderMapper salesOrderMapper) {
        this.salesOrderMapper = salesOrderMapper;
    }

    @Override
    public long countOpenOrdersByVehicleSku(long tenantId, long vehicleSkuId) {
        Long count = salesOrderMapper.countOpenByVehicleSku(tenantId, vehicleSkuId);
        return count == null ? 0L : count;
    }
}
