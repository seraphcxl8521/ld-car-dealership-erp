package com.ld.cardealer.iam.infrastructure;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface IamStoreMapper {

    @Select("""
            SELECT id, store_code, store_name, status FROM sys_store
            WHERE tenant_id = #{tenantId} ORDER BY id
            """)
    List<Map<String, Object>> listStores(@Param("tenantId") long tenantId);

    @Select("""
            SELECT id, store_code, store_name, status FROM sys_store
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    Map<String, Object> findStore(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("""
            SELECT id FROM sys_store WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    Long findStoreId(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("""
            SELECT id FROM sys_store WHERE tenant_id = #{tenantId} ORDER BY id
            """)
    List<Long> allStoreIds(@Param("tenantId") long tenantId);

    @Select("""
            SELECT id FROM sys_store WHERE tenant_id = #{tenantId} AND status = 'OPEN' ORDER BY id
            """)
    List<Long> openStoreIds(@Param("tenantId") long tenantId);

    @Select("""
            SELECT id FROM sys_store WHERE tenant_id = #{tenantId} AND status = 'OPEN' ORDER BY id LIMIT 1
            """)
    Long firstOpenStoreId(@Param("tenantId") long tenantId);

    @Select("""
            SELECT store_name FROM sys_store WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    String storeName(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("""
            SELECT COUNT(*) FROM sys_store
            WHERE tenant_id = #{tenantId} AND id = #{id} AND status = 'OPEN'
            """)
    Long countOpenStore(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("""
            SELECT COUNT(*) FROM sys_store WHERE tenant_id = #{tenantId}
            """)
    Long countStores(@Param("tenantId") long tenantId);

    @Insert("""
            INSERT INTO sys_store (id, tenant_id, store_code, store_name, status, created_at)
            VALUES (#{id}, #{tenantId}, #{storeCode}, #{storeName}, 'OPEN', #{now})
            """)
    int insertStore(@Param("id") long id,
                    @Param("tenantId") long tenantId,
                    @Param("storeCode") String storeCode,
                    @Param("storeName") String storeName,
                    @Param("now") LocalDateTime now);

    @Select("""
            SELECT id FROM sys_store WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    Long storeExists(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("""
            SELECT COUNT(*) FROM sys_store WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    Long countStore(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("""
            SELECT id FROM sys_store_brand
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND brand_id = #{brandId}
            """)
    List<Long> findStoreBrandIds(@Param("tenantId") long tenantId,
                                 @Param("storeId") long storeId,
                                 @Param("brandId") long brandId);

    @Insert("""
            INSERT INTO sys_store_brand (id, tenant_id, store_id, brand_id, status, created_at)
            VALUES (#{id}, #{tenantId}, #{storeId}, #{brandId}, #{status}, #{now})
            """)
    int insertStoreBrand(@Param("id") long id,
                         @Param("tenantId") long tenantId,
                         @Param("storeId") long storeId,
                         @Param("brandId") long brandId,
                         @Param("status") String status,
                         @Param("now") LocalDateTime now);

    @Update("""
            UPDATE sys_store_brand SET status = #{status} WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int updateStoreBrandStatus(@Param("tenantId") long tenantId,
                               @Param("id") long id,
                               @Param("status") String status);

    @Select("""
            SELECT COUNT(*) FROM sys_store_brand
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
              AND brand_id = #{brandId} AND status = 'ACTIVE'
            """)
    Long countStoreBrandActive(@Param("tenantId") long tenantId,
                               @Param("storeId") long storeId,
                               @Param("brandId") long brandId);
}
