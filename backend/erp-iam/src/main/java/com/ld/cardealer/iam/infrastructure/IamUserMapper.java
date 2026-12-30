package com.ld.cardealer.iam.infrastructure;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;

@Mapper
public interface IamUserMapper {

    @Select("""
            SELECT id, tenant_id, password_hash, real_name, primary_store_id, status, token_version
            FROM sys_user WHERE tenant_id = #{tenantId} AND username = #{username}
            """)
    List<Map<String, Object>> findByUsername(@Param("tenantId") long tenantId,
                                             @Param("username") String username);

    @Select("""
            SELECT id, tenant_id, password_hash, real_name, primary_store_id, status, token_version
            FROM sys_user WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    List<Map<String, Object>> findAuthUser(@Param("tenantId") long tenantId,
                                           @Param("id") long id);

    @Select("""
            SELECT id, tenant_id, username, real_name, primary_store_id, status, token_version
            FROM sys_user WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    Map<String, Object> findUser(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("""
            SELECT u.id, u.tenant_id, u.username, u.real_name, u.primary_store_id, u.status,
                   u.token_version, u.created_at, s.store_name
            FROM sys_user u
            LEFT JOIN sys_store s ON s.id = u.primary_store_id AND s.tenant_id = u.tenant_id
            WHERE u.tenant_id = #{tenantId}
            ORDER BY u.id
            """)
    List<Map<String, Object>> listUsers(@Param("tenantId") long tenantId);

    @Select("""
            <script>
            SELECT id, tenant_id, username, real_name, primary_store_id, status, token_version
            FROM sys_user WHERE tenant_id = #{tenantId}
            <if test="storeId != null"> AND primary_store_id = #{storeId}</if>
            ORDER BY id
            </script>
            """)
    List<Map<String, Object>> listUsersByStore(@Param("tenantId") long tenantId,
                                               @Param("storeId") Long storeId);

    @Select("""
            SELECT COUNT(*) FROM sys_user
            WHERE tenant_id = #{tenantId} AND username = #{username}
            """)
    Long countByUsername(@Param("tenantId") long tenantId, @Param("username") String username);

    @Insert("""
            INSERT INTO sys_user
            (id, tenant_id, username, password_hash, real_name, primary_store_id, status, created_at, updated_at)
            VALUES (#{id}, #{tenantId}, #{username}, #{passwordHash}, #{realName}, #{primaryStoreId},
                    'ACTIVE', #{now}, #{now})
            """)
    int insert(@Param("id") long id,
               @Param("tenantId") long tenantId,
               @Param("username") String username,
               @Param("passwordHash") String passwordHash,
               @Param("realName") String realName,
               @Param("primaryStoreId") long primaryStoreId,
               @Param("now") LocalDateTime now);

    @Insert("""
            INSERT INTO sys_user
            (id, tenant_id, username, password_hash, real_name, primary_store_id, status, created_at)
            VALUES (#{id}, #{tenantId}, #{username}, #{passwordHash}, #{realName}, #{primaryStoreId},
                    'ACTIVE', #{now})
            """)
    int insertProvisionedAdmin(@Param("id") long id,
                               @Param("tenantId") long tenantId,
                               @Param("username") String username,
                               @Param("passwordHash") String passwordHash,
                               @Param("realName") String realName,
                               @Param("primaryStoreId") long primaryStoreId,
                               @Param("now") LocalDateTime now);

    @Update("""
            UPDATE sys_user SET status = #{status} WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int updateStatus(@Param("tenantId") long tenantId,
                     @Param("id") long id,
                     @Param("status") String status);

    @Update("""
            UPDATE sys_user SET primary_store_id = #{primaryStoreId}, updated_at = #{now}
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int updatePrimaryStore(@Param("tenantId") long tenantId,
                           @Param("id") long id,
                           @Param("primaryStoreId") long primaryStoreId,
                           @Param("now") LocalDateTime now);

    @Update("""
            UPDATE sys_user SET token_version = token_version + 1
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int incrementTokenVersion(@Param("tenantId") long tenantId, @Param("id") long id);

    @Update("""
            UPDATE sys_user SET password_hash = #{passwordHash}, updated_at = #{now}
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int updatePassword(@Param("tenantId") long tenantId, @Param("id") long id,
                       @Param("passwordHash") String passwordHash, @Param("now") LocalDateTime now);

    @Select("""
            SELECT token_version FROM sys_user WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    Long tokenVersion(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("""
            SELECT COUNT(*) FROM sys_user WHERE tenant_id = #{tenantId}
            """)
    Long countUsers(@Param("tenantId") long tenantId);

    @Update("""
            UPDATE sys_user SET status = #{status} WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int updateStatusRaw(@Param("tenantId") long tenantId,
                        @Param("id") long id,
                        @Param("status") String status);
}
