package com.ld.cardealer.infra.port;

public interface AftersalesCatalogReferenceQuery {

    long countActivePartStock(long tenantId, long partSkuId);

    long countOpenWorkOrdersByPartSku(long tenantId, long partSkuId);
}
