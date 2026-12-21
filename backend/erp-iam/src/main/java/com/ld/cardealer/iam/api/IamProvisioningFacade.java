package com.ld.cardealer.iam.api;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.iam.application.DefaultRoleTemplates;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Tenant provisioning SPI owned by erp-iam. Other modules (erp-platform) call this
 * instead of writing sys_store / sys_role / sys_user directly.
 */
@Service
public class IamProvisioningFacade {

    public record ProvisionRequest(long tenantId, String firstStoreCode, String firstStoreName,
                                   String adminUsername, String adminPassword, String adminRealName) {
    }

    public record ProvisionResult(long storeId, long adminUserId) {
    }

    public record TenantUsage(long stores, long users) {
    }

    private final JdbcTemplate jdbcTemplate;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public IamProvisioningFacade(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public ProvisionResult provision(ProvisionRequest request) {
        if (request.firstStoreCode() == null || request.firstStoreCode().isBlank()
                || request.firstStoreName() == null || request.firstStoreName().isBlank()) {
            throw BizException.badRequest("first store code and name are required");
        }
        if (request.adminUsername() == null || request.adminUsername().isBlank()
                || request.adminPassword() == null || request.adminPassword().length() < 6) {
            throw BizException.badRequest("admin username and a password of at least 6 chars are required");
        }
        LocalDateTime now = LocalDateTime.now();
        long storeId = IdWorker.getId();
        jdbcTemplate.update("""
                        INSERT INTO sys_store (id, tenant_id, store_code, store_name, status, created_at)
                        VALUES (?, ?, ?, ?, 'OPEN', ?)
                        """,
                storeId, request.tenantId(), request.firstStoreCode().trim(),
                request.firstStoreName().trim(), now);

        long groupAdminRoleId = 0L;
        for (String[] template : DefaultRoleTemplates.ROLES) {
            long roleId = IdWorker.getId();
            jdbcTemplate.update("""
                            INSERT INTO sys_role (id, tenant_id, role_code, role_name, data_scope, created_at)
                            VALUES (?, ?, ?, ?, ?, ?)
                            """,
                    roleId, request.tenantId(), template[0], template[1], template[2], now);
            if ("GROUP_ADMIN".equals(template[0])) {
                groupAdminRoleId = roleId;
            }
        }
        for (String[] permission : DefaultRoleTemplates.PERMISSIONS) {
            jdbcTemplate.update("""
                            INSERT INTO sys_permission (id, tenant_id, perm_code, perm_name, created_at, updated_at)
                            VALUES (?, ?, ?, ?, ?, ?)
                            """,
                    IdWorker.getId(), request.tenantId(), permission[0], permission[1], now, now);
        }

        long adminUserId = IdWorker.getId();
        String realName = request.adminRealName() == null || request.adminRealName().isBlank()
                ? request.adminUsername().trim() : request.adminRealName().trim();
        jdbcTemplate.update("""
                        INSERT INTO sys_user
                        (id, tenant_id, username, password_hash, real_name, primary_store_id, status, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, 'ACTIVE', ?)
                        """,
                adminUserId, request.tenantId(), request.adminUsername().trim(),
                encoder.encode(request.adminPassword()), realName, storeId, now);
        jdbcTemplate.update("""
                        INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, scope_store_id)
                        VALUES (?, ?, ?, ?, 0)
                        """,
                IdWorker.getId(), request.tenantId(), adminUserId, groupAdminRoleId);
        return new ProvisionResult(storeId, adminUserId);
    }

    public TenantUsage usage(long tenantId) {
        Long stores = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_store WHERE tenant_id = ?", Long.class, tenantId);
        Long users = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE tenant_id = ?", Long.class, tenantId);
        return new TenantUsage(stores == null ? 0 : stores, users == null ? 0 : users);
    }
}
