package com.ld.cardealer.aftersales.infrastructure;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface AftersalesCatalogQueryMapper {

    @Select("""
            SELECT COUNT(*) FROM aft_part_stock
            WHERE tenant_id = #{tenantId} AND part_sku_id = #{partSkuId} AND on_hand_qty > 0
            """)
    Long countActivePartStock(@Param("tenantId") long tenantId,
                              @Param("partSkuId") long partSkuId);

    @Select("""
            SELECT COUNT(*)
            FROM aft_work_order_part p
            JOIN aft_work_order w ON w.id = p.wo_id AND w.tenant_id = p.tenant_id
            WHERE p.tenant_id = #{tenantId} AND p.part_sku_id = #{partSkuId}
              AND w.status NOT IN ('CLOSED', 'CANCELLED')
            """)
    Long countOpenWorkOrdersByPartSku(@Param("tenantId") long tenantId,
                                      @Param("partSkuId") long partSkuId);

}
