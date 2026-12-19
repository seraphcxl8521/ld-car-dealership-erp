package com.ld.cardealer.iam.api;

import com.ld.cardealer.infra.port.StoreStaffQuery;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class IamStoreStaffQuery implements StoreStaffQuery {

    private final JdbcTemplate jdbcTemplate;

    public IamStoreStaffQuery(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<Long> activeUserIdsByRole(long tenantId, long storeId, String roleCode) {
        return jdbcTemplate.queryForList("""
                SELECT DISTINCT u.id
                FROM sys_user u
                JOIN sys_user_role ur ON ur.user_id = u.id AND ur.tenant_id = u.tenant_id
                JOIN sys_role r ON r.id = ur.role_id AND r.tenant_id = ur.tenant_id
                WHERE u.tenant_id = ? AND u.status = 'ACTIVE'
                  AND r.role_code = ?
                  AND (ur.scope_store_id = ? OR ur.scope_store_id = 0)
                ORDER BY u.id
                """, Long.class, tenantId, roleCode, storeId);
    }

    @Override
    public boolean isActiveStaff(long tenantId, long storeId, long userId) {
        Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_user u
                JOIN sys_user_role ur ON ur.user_id = u.id AND ur.tenant_id = u.tenant_id
                WHERE u.tenant_id = ? AND u.id = ? AND u.status = 'ACTIVE'
                  AND (ur.scope_store_id = ? OR ur.scope_store_id = 0)
                """, Long.class, tenantId, userId, storeId);
        return count != null && count > 0;
    }

    @Override
    public List<Long> storeIds(long tenantId) {
        return jdbcTemplate.queryForList(
                "SELECT id FROM sys_store WHERE tenant_id = ? ORDER BY id", Long.class, tenantId);
    }
}
