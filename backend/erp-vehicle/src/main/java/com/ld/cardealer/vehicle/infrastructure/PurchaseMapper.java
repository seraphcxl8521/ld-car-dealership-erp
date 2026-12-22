package com.ld.cardealer.vehicle.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.cardealer.vehicle.domain.PurchaseOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface PurchaseMapper extends BaseMapper<PurchaseOrder> {

    @Select("""
            SELECT store_id FROM veh_purchase_order
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    Long findStoreId(@Param("tenantId") long tenantId, @Param("id") long id);
}
