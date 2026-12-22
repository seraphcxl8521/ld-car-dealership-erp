package com.ld.cardealer.iam.infrastructure;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;

@Mapper
public interface IamPermissionMapper {

    @Insert("""
            INSERT INTO sys_permission (id, tenant_id, perm_code, perm_name, created_at, updated_at)
            VALUES (#{id}, #{tenantId}, #{permCode}, #{permName}, #{now}, #{now})
            """)
    int insert(@Param("id") long id,
               @Param("tenantId") long tenantId,
               @Param("permCode") String permCode,
               @Param("permName") String permName,
               @Param("now") LocalDateTime now);
}
