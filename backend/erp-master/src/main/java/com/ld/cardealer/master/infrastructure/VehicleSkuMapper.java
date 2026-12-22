package com.ld.cardealer.master.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.cardealer.master.domain.VehicleSku;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface VehicleSkuMapper extends BaseMapper<VehicleSku> {

    @Select("""
            SELECT spu.brand_id FROM mst_vehicle_sku sku
            JOIN mst_vehicle_spu spu ON spu.id = sku.spu_id AND spu.tenant_id = sku.tenant_id
            WHERE sku.tenant_id = #{tenantId} AND sku.id = #{skuId}
            """)
    Long findBrandId(@Param("tenantId") long tenantId, @Param("skuId") long skuId);
}
