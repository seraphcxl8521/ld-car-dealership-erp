package com.ld.cardealer.iam.application;

import com.ld.cardealer.common.BizException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class StoreAccessService {

    private final JdbcTemplate jdbcTemplate;

    public StoreAccessService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<Long> permittedStores(long tenantId, long userId, String dataScope) {
        if ("ALL_TENANT".equals(dataScope)) {
            return jdbcTemplate.queryForList(
                    "SELECT id FROM sys_store WHERE tenant_id = ? AND status = 'OPEN' ORDER BY id",
                    Long.class, tenantId);
        }
        return jdbcTemplate.queryForList("""
                        SELECT DISTINCT s.id
                        FROM sys_store s
                        JOIN sys_user_role ur ON ur.scope_store_id = s.id AND ur.tenant_id = s.tenant_id
                        WHERE s.tenant_id = ? AND ur.user_id = ?
                        ORDER BY s.id
                        """,
                Long.class, tenantId, userId);
    }

    public long requireStore(long tenantId, long userId, String dataScope, Long requestedStoreId) {
        List<Long> stores = permittedStores(tenantId, userId, dataScope);
        if (requestedStoreId == null) {
            if (stores.isEmpty()) {
                throw BizException.forbidden("No store is assigned to this user");
            }
            return stores.getFirst();
        }
        if (!stores.contains(requestedStoreId)) {
            throw BizException.forbidden("Store is outside the current user's data scope");
        }
        return requestedStoreId;
    }
}
