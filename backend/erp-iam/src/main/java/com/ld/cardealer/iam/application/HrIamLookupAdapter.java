package com.ld.cardealer.iam.application;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.port.HrIamLookup;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class HrIamLookupAdapter implements HrIamLookup {

    private final JdbcTemplate jdbcTemplate;
    private final AuthService authService;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public HrIamLookupAdapter(JdbcTemplate jdbcTemplate, AuthService authService) {
        this.jdbcTemplate = jdbcTemplate;
        this.authService = authService;
    }

    @Override
    public List<StoreInfo> stores(long tenantId) {
        return jdbcTemplate.query("""
                SELECT id, store_code, store_name, status FROM sys_store
                WHERE tenant_id = ? ORDER BY id
                """, (rs, rowNum) -> new StoreInfo(rs.getLong("id"), rs.getString("store_code"),
                rs.getString("store_name"), rs.getString("status")), tenantId);
    }

    @Override
    public StoreInfo store(long tenantId, long storeId) {
        List<StoreInfo> rows = jdbcTemplate.query("""
                SELECT id, store_code, store_name, status FROM sys_store
                WHERE tenant_id = ? AND id = ?
                """, (rs, rowNum) -> new StoreInfo(rs.getLong("id"), rs.getString("store_code"),
                rs.getString("store_name"), rs.getString("status")), tenantId, storeId);
        if (rows.isEmpty()) {
            throw BizException.notFound("Store not found");
        }
        return rows.getFirst();
    }

    @Override
    public List<UserInfo> users(long tenantId, Long storeId) {
        String sql = """
                SELECT id, tenant_id, username, real_name, primary_store_id, status, token_version
                FROM sys_user WHERE tenant_id = ?
                """ + (storeId == null ? "" : " AND primary_store_id = ?") + " ORDER BY id";
        Object[] args = storeId == null ? new Object[]{tenantId} : new Object[]{tenantId, storeId};
        return jdbcTemplate.query(sql, (rs, rowNum) -> new UserInfo(
                rs.getLong("id"), rs.getLong("tenant_id"), rs.getString("username"),
                rs.getString("real_name"), rs.getObject("primary_store_id", Long.class),
                rs.getString("status"), rs.getInt("token_version")), args);
    }

    @Override
    public UserInfo user(long tenantId, long userId) {
        List<UserInfo> rows = jdbcTemplate.query("""
                SELECT id, tenant_id, username, real_name, primary_store_id, status, token_version
                FROM sys_user WHERE tenant_id = ? AND id = ?
                """, (rs, rowNum) -> new UserInfo(
                rs.getLong("id"), rs.getLong("tenant_id"), rs.getString("username"),
                rs.getString("real_name"), rs.getObject("primary_store_id", Long.class),
                rs.getString("status"), rs.getInt("token_version")), tenantId, userId);
        if (rows.isEmpty()) {
            throw BizException.notFound("User not found");
        }
        return rows.getFirst();
    }

    @Override
    @Transactional
    public UserInfo createUser(long tenantId, String username, String initialPassword,
                               String realName, long primaryStoreId, String roleCode,
                               long scopeStoreId) {
        Long exists = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_user WHERE tenant_id = ? AND username = ?
                """, Long.class, tenantId, username);
        if (exists != null && exists > 0) {
            throw BizException.conflict("Username already exists: " + username);
        }
        long userId = IdWorker.getId();
        LocalDateTime now = LocalDateTime.now();
        jdbcTemplate.update("""
                INSERT INTO sys_user
                (id, tenant_id, username, password_hash, real_name, primary_store_id, status, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, 'ACTIVE', ?, ?)
                """, userId, tenantId, username, encoder.encode(initialPassword), realName,
                primaryStoreId, now, now);
        assignRole(tenantId, userId, roleCode == null || roleCode.isBlank() ? "SALES_CONSULTANT" : roleCode,
                scopeStoreId > 0 ? scopeStoreId : primaryStoreId);
        return user(tenantId, userId);
    }

    @Override
    @Transactional
    public void bindUser(long tenantId, long userId, long primaryStoreId, String roleCode,
                         long scopeStoreId) {
        UserInfo existing = user(tenantId, userId);
        jdbcTemplate.update("""
                UPDATE sys_user SET primary_store_id = ?, updated_at = ?
                WHERE tenant_id = ? AND id = ?
                """, primaryStoreId, LocalDateTime.now(), tenantId, userId);
        if (roleCode != null && !roleCode.isBlank()) {
            assignRole(tenantId, existing.id(), roleCode, scopeStoreId > 0 ? scopeStoreId : primaryStoreId);
        }
    }

    @Override
    public void revokeSessions(long tenantId, long userId) {
        authService.revokeUserTokens(tenantId, userId);
    }

    private void assignRole(long tenantId, long userId, String roleCode, long scopeStoreId) {
        List<Long> roles = jdbcTemplate.queryForList("""
                SELECT id FROM sys_role WHERE tenant_id = ? AND role_code = ?
                """, Long.class, tenantId, roleCode);
        if (roles.isEmpty()) {
            throw BizException.conflict("Role not found: " + roleCode);
        }
        Long existing = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_user_role
                WHERE tenant_id = ? AND user_id = ? AND role_id = ? AND scope_store_id = ?
                """, Long.class, tenantId, userId, roles.getFirst(), scopeStoreId);
        if (existing != null && existing > 0) {
            return;
        }
        jdbcTemplate.update("""
                INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, scope_store_id, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, IdWorker.getId(), tenantId, userId, roles.getFirst(), scopeStoreId,
                LocalDateTime.now(), LocalDateTime.now());
    }
}
