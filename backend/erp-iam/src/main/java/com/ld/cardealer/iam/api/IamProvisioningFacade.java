package com.ld.cardealer.iam.api;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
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

    private static final List<String[]> ROLE_TEMPLATES = List.of(
            new String[]{"GROUP_ADMIN", "集团管理员", "ALL_TENANT"},
            new String[]{"GROUP_FINANCE", "集团财务主管", "ALL_TENANT"},
            new String[]{"REGION_MANAGER", "大区/品牌经理", "REGION"},
            new String[]{"STORE_GM", "门店总经理", "STORE"},
            new String[]{"SALES_MANAGER", "展厅经理", "STORE"},
            new String[]{"SALES_CONSULTANT", "销售顾问", "SELF"},
            new String[]{"SERVICE_ADVISOR", "服务顾问", "STORE"},
            new String[]{"WAREHOUSE_KEEPER", "整车/配件库管", "STORE"},
            new String[]{"STORE_FINANCE", "门店财务/出纳", "STORE"}
    );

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
        for (String[] template : ROLE_TEMPLATES) {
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
