package com.ld.cardealer.master.infrastructure;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

@Mapper
public interface MasterCatalogQueryMapper {

    @Select("""
            SELECT id, sku_code, sku_name, retail_price_cents, min_retail_price_cents,
                   max_retail_price_cents, ref_cost_cents, approval_status, status
            FROM mst_part_sku WHERE tenant_id = #{tenantId} ORDER BY id
            """)
    List<Map<String, Object>> listPartSkus(@Param("tenantId") long tenantId);

    @Select("""
            SELECT id, store_id, sku_type, sku_id, store_retail_price_cents, status,
                   updated_by, created_at, updated_at
            FROM mst_store_sku_price WHERE tenant_id = #{tenantId} ORDER BY store_id, sku_type, sku_id
            """)
    List<Map<String, Object>> listStorePrices(@Param("tenantId") long tenantId);

    @Select("""
            SELECT id, sku_code, status FROM mst_part_sku WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    Map<String, Object> findPartSku(@Param("tenantId") long tenantId, @Param("id") long id);

    @Update("""
            UPDATE mst_part_sku SET status = #{status}, updated_at = CURRENT_TIMESTAMP
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int updatePartSkuStatus(@Param("tenantId") long tenantId,
                            @Param("id") long id,
                            @Param("status") String status);

    @Select("""
            SELECT k.sku_code, k.min_retail_price_cents, k.max_retail_price_cents, s.brand_id
            FROM mst_part_sku k
            JOIN mst_part_spu s ON s.id = k.spu_id AND s.tenant_id = k.tenant_id
            WHERE k.tenant_id = #{tenantId} AND k.id = #{id}
            """)
    Map<String, Object> findPartSkuWithBrand(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("""
            SELECT b.id FROM mst_vehicle_spu s
            JOIN mst_brand b ON b.id = s.brand_id AND b.tenant_id = s.tenant_id
            WHERE s.tenant_id = #{tenantId} AND s.id = #{spuId}
            """)
    Long findVehicleBrandId(@Param("tenantId") long tenantId, @Param("spuId") long spuId);
}
