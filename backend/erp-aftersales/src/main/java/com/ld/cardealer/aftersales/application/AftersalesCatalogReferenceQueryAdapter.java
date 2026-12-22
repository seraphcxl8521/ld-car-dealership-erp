package com.ld.cardealer.aftersales.application;

import com.ld.cardealer.aftersales.infrastructure.AftersalesCatalogQueryMapper;
import com.ld.cardealer.infra.port.AftersalesCatalogReferenceQuery;
import org.springframework.stereotype.Component;

@Component
public class AftersalesCatalogReferenceQueryAdapter implements AftersalesCatalogReferenceQuery {

    private final AftersalesCatalogQueryMapper mapper;

    public AftersalesCatalogReferenceQueryAdapter(AftersalesCatalogQueryMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public long countActivePartStock(long tenantId, long partSkuId) {
        Long count = mapper.countActivePartStock(tenantId, partSkuId);
        return count == null ? 0L : count;
    }

    @Override
    public long countOpenWorkOrdersByPartSku(long tenantId, long partSkuId) {
        Long count = mapper.countOpenWorkOrdersByPartSku(tenantId, partSkuId);
        return count == null ? 0L : count;
    }
}
