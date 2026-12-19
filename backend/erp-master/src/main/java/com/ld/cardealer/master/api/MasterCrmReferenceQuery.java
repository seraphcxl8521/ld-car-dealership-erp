package com.ld.cardealer.master.api;

import com.ld.cardealer.infra.port.CrmReferenceQuery;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class MasterCrmReferenceQuery implements CrmReferenceQuery {

    private final JdbcTemplate jdbcTemplate;

    public MasterCrmReferenceQuery(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public String fuelType(long tenantId, long vehicleSkuId) {
        List<String> values = jdbcTemplate.queryForList("""
                SELECT fuel_type FROM mst_vehicle_sku WHERE tenant_id = ? AND id = ?
                """, String.class, tenantId, vehicleSkuId);
        return values.isEmpty() ? null : values.getFirst();
    }

    @Override
    public Long brandId(long tenantId, long vehicleSkuId) {
        List<Long> ids = jdbcTemplate.queryForList("""
                SELECT spu.brand_id FROM mst_vehicle_sku sku
                JOIN mst_vehicle_spu spu ON spu.id = sku.spu_id AND spu.tenant_id = sku.tenant_id
                WHERE sku.tenant_id = ? AND sku.id = ?
                """, Long.class, tenantId, vehicleSkuId);
        return ids.isEmpty() ? null : ids.getFirst();
    }
}
