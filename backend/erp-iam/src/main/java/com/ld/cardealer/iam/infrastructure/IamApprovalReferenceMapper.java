package com.ld.cardealer.iam.infrastructure;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;
import java.util.Map;

@Mapper
public interface IamApprovalReferenceMapper {

    @Select("""
            SELECT id, role_code, role_name
            FROM sys_role
            WHERE tenant_id = #{tenantId} AND id = #{roleId}
            """)
    Map<String, Object> role(@Param("tenantId") long tenantId, @Param("roleId") long roleId);

    @Select("""
            <script>
            SELECT id, role_code, role_name
            FROM sys_role
            WHERE tenant_id = #{tenantId} AND id IN
            <foreach collection="roleIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    List<Map<String, Object>> roles(@Param("tenantId") long tenantId,
                                    @Param("roleIds") Collection<Long> roleIds);

    @Select("""
            SELECT id FROM sys_role
            WHERE tenant_id = #{tenantId} AND role_code = #{roleCode}
            ORDER BY id LIMIT 1
            """)
    Long roleIdByCode(@Param("tenantId") long tenantId, @Param("roleCode") String roleCode);

    @Select("""
            SELECT COUNT(*) FROM sys_role
            WHERE tenant_id = #{tenantId} AND role_code = #{roleCode}
            """)
    Long countRoleByCode(@Param("tenantId") long tenantId, @Param("roleCode") String roleCode);

    @Select("""
            SELECT COUNT(*) FROM sys_user
            WHERE tenant_id = #{tenantId} AND id = #{userId}
            """)
    Long countUser(@Param("tenantId") long tenantId, @Param("userId") long userId);

    @Select("""
            SELECT COUNT(*) FROM sys_store
            WHERE tenant_id = #{tenantId} AND id = #{storeId}
            """)
    Long countStore(@Param("tenantId") long tenantId, @Param("storeId") long storeId);

    @Select("""
            SELECT ur.role_id, r.role_code, r.role_name, ur.scope_store_id
            FROM sys_user_role ur
            JOIN sys_role r ON r.id = ur.role_id AND r.tenant_id = ur.tenant_id
            WHERE ur.tenant_id = #{tenantId} AND ur.user_id = #{userId}
            """)
    List<Map<String, Object>> userRoles(@Param("tenantId") long tenantId,
                                        @Param("userId") long userId);
}
