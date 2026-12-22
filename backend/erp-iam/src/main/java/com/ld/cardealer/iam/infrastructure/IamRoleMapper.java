package com.ld.cardealer.iam.infrastructure;

import org.apache.ibatis.annotations.Delete;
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
public interface IamRoleMapper {

    @Insert("""
            INSERT INTO sys_role (id, tenant_id, role_code, role_name, data_scope, created_at)
            VALUES (#{id}, #{tenantId}, #{roleCode}, #{roleName}, #{dataScope}, #{now})
            """)
    int insert(@Param("id") long id,
               @Param("tenantId") long tenantId,
               @Param("roleCode") String roleCode,
               @Param("roleName") String roleName,
               @Param("dataScope") String dataScope,
               @Param("now") LocalDateTime now);

    @Select("""
            SELECT DISTINCT u.id
            FROM sys_user u
            JOIN sys_user_role ur ON ur.user_id = u.id AND ur.tenant_id = u.tenant_id
            JOIN sys_role r ON r.id = ur.role_id AND r.tenant_id = ur.tenant_id
            WHERE u.tenant_id = #{tenantId} AND u.status = 'ACTIVE'
              AND r.role_code = #{roleCode}
              AND (ur.scope_store_id = #{storeId} OR ur.scope_store_id = 0)
            ORDER BY u.id
            """)
    List<Long> activeUserIdsByRole(@Param("tenantId") long tenantId,
                                   @Param("roleCode") String roleCode,
                                   @Param("storeId") long storeId);

    @Select("""
            SELECT COUNT(*) FROM sys_user u
            JOIN sys_user_role ur ON ur.user_id = u.id AND ur.tenant_id = u.tenant_id
            WHERE u.tenant_id = #{tenantId} AND u.id = #{userId} AND u.status = 'ACTIVE'
              AND (ur.scope_store_id = #{storeId} OR ur.scope_store_id = 0)
            """)
    Long countActiveStaff(@Param("tenantId") long tenantId,
                          @Param("userId") long userId,
                          @Param("storeId") long storeId);

    @Select("""
            SELECT r.id AS role_id, r.role_code, r.role_name, r.data_scope, ur.scope_store_id
            FROM sys_user_role ur
            JOIN sys_role r ON r.id = ur.role_id AND r.tenant_id = ur.tenant_id
            WHERE ur.tenant_id = #{tenantId} AND ur.user_id = #{userId}
            ORDER BY r.role_code, ur.scope_store_id
            """)
    List<Map<String, Object>> userRoles(@Param("tenantId") long tenantId,
                                        @Param("userId") long userId);

    @Select("""
            SELECT id, role_code, role_name, data_scope
            FROM sys_role WHERE tenant_id = #{tenantId} ORDER BY id
            """)
    List<Map<String, Object>> listRoles(@Param("tenantId") long tenantId);

    @Select("""
            SELECT id FROM sys_role WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    Long roleExists(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("""
            <script>
            SELECT COUNT(*) FROM sys_role
            WHERE tenant_id = #{tenantId} AND role_code = 'GROUP_ADMIN'
              AND id IN
              <foreach collection="roleIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    Long countGroupAdminByIds(@Param("tenantId") long tenantId,
                              @Param("roleIds") Collection<Long> roleIds);

    @Select("""
            SELECT ur.role_id FROM sys_user_role ur
            WHERE ur.tenant_id = #{tenantId} AND ur.user_id = #{userId}
              AND ur.scope_store_id <> #{scope}
            """)
    List<Long> otherStoreRoleIds(@Param("tenantId") long tenantId,
                                 @Param("userId") long userId,
                                 @Param("scope") long scope);

    @Select("""
            SELECT r.role_code FROM sys_user_role ur
            JOIN sys_role r ON r.id = ur.role_id AND r.tenant_id = ur.tenant_id
            WHERE ur.tenant_id = #{tenantId} AND ur.user_id = #{userId}
            ORDER BY r.role_code
            """)
    List<String> roleCodes(@Param("tenantId") long tenantId, @Param("userId") long userId);

    @Delete("""
            DELETE FROM sys_user_role
            WHERE tenant_id = #{tenantId} AND user_id = #{userId} AND scope_store_id = #{scope}
            """)
    int deleteUserRolesAtScope(@Param("tenantId") long tenantId,
                               @Param("userId") long userId,
                               @Param("scope") long scope);

    @Insert("""
            INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, scope_store_id)
            VALUES (#{id}, #{tenantId}, #{userId}, #{roleId}, #{scope})
            """)
    int insertUserRole(@Param("id") long id,
                       @Param("tenantId") long tenantId,
                       @Param("userId") long userId,
                       @Param("roleId") long roleId,
                       @Param("scope") long scope);

    @Insert("""
            INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, scope_store_id, created_at, updated_at)
            VALUES (#{id}, #{tenantId}, #{userId}, #{roleId}, #{scope}, #{now}, #{now})
            """)
    int insertUserRoleWithTimestamps(@Param("id") long id,
                                     @Param("tenantId") long tenantId,
                                     @Param("userId") long userId,
                                     @Param("roleId") long roleId,
                                     @Param("scope") long scope,
                                     @Param("now") LocalDateTime now);

    @Select("""
            SELECT id FROM sys_role WHERE tenant_id = #{tenantId} AND role_code = #{roleCode}
            """)
    List<Long> roleIdsByCode(@Param("tenantId") long tenantId, @Param("roleCode") String roleCode);

    @Select("""
            SELECT COUNT(*) FROM sys_user_role
            WHERE tenant_id = #{tenantId} AND user_id = #{userId} AND role_id = #{roleId}
              AND scope_store_id = #{scope}
            """)
    Long countUserRole(@Param("tenantId") long tenantId,
                       @Param("userId") long userId,
                       @Param("roleId") long roleId,
                       @Param("scope") long scope);

    @Select("""
            SELECT COUNT(*) FROM sys_user u
            JOIN sys_user_role ur ON ur.user_id = u.id AND ur.tenant_id = u.tenant_id
            JOIN sys_role r ON r.id = ur.role_id AND r.tenant_id = ur.tenant_id
            WHERE u.tenant_id = #{tenantId} AND u.id = #{userId}
              AND u.status = 'ACTIVE' AND r.role_code = 'GROUP_ADMIN'
            """)
    Long countActiveGroupAdmin(@Param("tenantId") long tenantId, @Param("userId") long userId);

    @Select("""
            SELECT COUNT(DISTINCT u.id)
            FROM sys_user u
            JOIN sys_user_role ur ON ur.user_id = u.id AND ur.tenant_id = u.tenant_id
            JOIN sys_role r ON r.id = ur.role_id AND r.tenant_id = ur.tenant_id
            WHERE u.tenant_id = #{tenantId} AND u.id <> #{userId}
              AND u.status = 'ACTIVE' AND r.role_code = 'GROUP_ADMIN'
            """)
    Long countOtherActiveGroupAdmins(@Param("tenantId") long tenantId, @Param("userId") long userId);

    @Select("""
            SELECT DISTINCT s.id
            FROM sys_store s
            JOIN sys_user_role ur ON ur.scope_store_id = s.id AND ur.tenant_id = s.tenant_id
            WHERE s.tenant_id = #{tenantId} AND ur.user_id = #{userId}
            ORDER BY s.id
            """)
    List<Long> permittedStoreIds(@Param("tenantId") long tenantId, @Param("userId") long userId);

    @Select("""
            SELECT r.data_scope
            FROM sys_user_role ur
            JOIN sys_role r ON r.id = ur.role_id AND r.tenant_id = ur.tenant_id
            WHERE ur.tenant_id = #{tenantId} AND ur.user_id = #{userId}
              AND (ur.scope_store_id = 0 OR ur.scope_store_id = COALESCE(#{currentStoreId}, ur.scope_store_id))
            ORDER BY CASE r.data_scope
                WHEN 'ALL_TENANT' THEN 4
                WHEN 'REGION' THEN 3
                WHEN 'STORE' THEN 2
                WHEN 'SELF' THEN 1
                ELSE 0 END DESC
            LIMIT 1
            """)
    List<String> dataScopes(@Param("tenantId") long tenantId,
                            @Param("userId") long userId,
                            @Param("currentStoreId") Long currentStoreId);

    @Select("""
            SELECT r.role_code
            FROM sys_user_role ur
            JOIN sys_role r ON r.id = ur.role_id AND r.tenant_id = ur.tenant_id
            WHERE ur.tenant_id = #{tenantId} AND ur.user_id = #{userId}
              AND (ur.scope_store_id = 0 OR ur.scope_store_id = #{currentStoreId})
            ORDER BY r.role_code
            """)
    List<String> roleCodesAtStore(@Param("tenantId") long tenantId,
                                  @Param("userId") long userId,
                                  @Param("currentStoreId") long currentStoreId);
}
