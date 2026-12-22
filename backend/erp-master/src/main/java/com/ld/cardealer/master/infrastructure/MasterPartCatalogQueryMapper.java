package com.ld.cardealer.master.infrastructure;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;
import java.util.Map;

@Mapper
public interface MasterPartCatalogQueryMapper {

    @Select("""
            SELECT k.sku_code, k.sku_name, k.retail_price_cents, k.ref_cost_cents, k.status,
                   p.brand_id
            FROM mst_part_sku k
            JOIN mst_part_spu p ON p.id = k.spu_id AND p.tenant_id = k.tenant_id
            WHERE k.tenant_id = #{tenantId} AND k.id = #{partSkuId}
            """)
    Map<String, Object> partSku(@Param("tenantId") long tenantId, @Param("partSkuId") long partSkuId);

    @Select("""
            SELECT p.brand_id
            FROM mst_part_sku k
            JOIN mst_part_spu p ON p.id = k.spu_id AND p.tenant_id = k.tenant_id
            WHERE k.tenant_id = #{tenantId} AND k.id = #{partSkuId}
            """)
    Long findPartBrandId(@Param("tenantId") long tenantId, @Param("partSkuId") long partSkuId);

    @Select("""
            SELECT p.brand_id, k.status AS sku_status, p.status AS spu_status
            FROM mst_part_sku k
            JOIN mst_part_spu p ON p.id = k.spu_id AND p.tenant_id = k.tenant_id
            WHERE k.tenant_id = #{tenantId} AND k.id = #{partSkuId}
            """)
    Map<String, Object> findPartSkuStatusAndBrand(@Param("tenantId") long tenantId,
                                                  @Param("partSkuId") long partSkuId);

    @Select("""
            SELECT COUNT(*) FROM mst_warehouse
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND id = #{warehouseId}
              AND status = 'ACTIVE' AND warehouse_type = 'PART'
            """)
    Long countPartWarehouse(@Param("tenantId") long tenantId,
                            @Param("storeId") long storeId,
                            @Param("warehouseId") long warehouseId);

    @Select("""
            SELECT COUNT(*) FROM mst_warehouse
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND id = #{warehouseId}
              AND status = 'ACTIVE'
            """)
    Long countWarehouse(@Param("tenantId") long tenantId,
                        @Param("storeId") long storeId,
                        @Param("warehouseId") long warehouseId);

    @Select("""
            <script>
            SELECT id, supplier_name FROM mst_supplier
            WHERE tenant_id = #{tenantId} AND id IN
            <foreach collection="supplierIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    List<Map<String, Object>> supplierNames(@Param("tenantId") long tenantId,
                                            @Param("supplierIds") Collection<Long> supplierIds);

    @Select("""
            <script>
            SELECT sku_name FROM mst_part_sku
            WHERE tenant_id = #{tenantId} AND id IN
            <foreach collection="partSkuIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    List<String> partSkuLabels(@Param("tenantId") long tenantId,
                               @Param("partSkuIds") Collection<Long> partSkuIds);
}
