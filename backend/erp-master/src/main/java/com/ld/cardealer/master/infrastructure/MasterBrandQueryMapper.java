package com.ld.cardealer.master.infrastructure;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface MasterBrandQueryMapper {

    @Select("""
            SELECT COUNT(*) FROM mst_brand WHERE tenant_id = #{tenantId} AND id = #{brandId}
            """)
    Long countBrand(@Param("tenantId") long tenantId, @Param("brandId") long brandId);

    @Select("""
            SELECT b.id AS brand_id, b.brand_code, b.brand_name, b.brand_scope, b.status AS brand_status
            FROM mst_brand b
            WHERE b.tenant_id = #{tenantId}
            ORDER BY b.sort_order, b.id
            """)
    List<Map<String, Object>> storeBrandAuthorization(@Param("tenantId") long tenantId,
                                                      @Param("storeId") long storeId);
}
