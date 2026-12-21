package com.ld.cardealer.iam.application;

import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.audit.AuditFieldDiff;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class IamManagementService {

    private final JdbcTemplate jdbcTemplate;
    private final AuditService auditService;
    private final AuthService authService;

    public IamManagementService(JdbcTemplate jdbcTemplate, AuditService auditService,
                                AuthService authService) {
        this.jdbcTemplate = jdbcTemplate;
        this.auditService = auditService;
        this.authService = authService;
    }

    public List<Map<String, Object>> listUsers() {
        TenantContext.CurrentUser current = TenantContext.require();
        requireAdmin(current);
        List<Map<String, Object>> users = jdbcTemplate.queryForList("""
                SELECT u.id, u.tenant_id, u.username, u.real_name, u.primary_store_id, u.status,
                       u.token_version, u.created_at, s.store_name
                FROM sys_user u
                LEFT JOIN sys_store s ON s.id = u.primary_store_id AND s.tenant_id = u.tenant_id
                WHERE u.tenant_id = ?
                ORDER BY u.id
                """, current.tenantId());
        for (Map<String, Object> user : users) {
            long userId = ((Number) user.get("id")).longValue();
            List<Map<String, Object>> roles = jdbcTemplate.queryForList("""
                    SELECT r.id AS role_id, r.role_code, r.role_name, r.data_scope, ur.scope_store_id
                    FROM sys_user_role ur
                    JOIN sys_role r ON r.id = ur.role_id AND r.tenant_id = ur.tenant_id
                    WHERE ur.tenant_id = ? AND ur.user_id = ?
                    ORDER BY r.role_code, ur.scope_store_id
                    """, current.tenantId(), userId);
            user.put("roles", roles);
        }
        return users;
    }

    public List<Map<String, Object>> listRoles() {
        TenantContext.CurrentUser current = TenantContext.require();
        requireAdmin(current);
        return jdbcTemplate.queryForList("""
                SELECT id, role_code, role_name, data_scope
                FROM sys_role WHERE tenant_id = ? ORDER BY id
                """, current.tenantId());
    }

    public List<Map<String, Object>> listStores() {
        TenantContext.CurrentUser current = TenantContext.require();
        requireAdmin(current);
        return jdbcTemplate.queryForList("""
                SELECT id, store_code, store_name, status
                FROM sys_store WHERE tenant_id = ? ORDER BY id
                """, current.tenantId());
    }

    @Transactional
    public Map<String, Object> updateStatus(long userId, String status) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireAdmin(current);
        if (!List.of("ACTIVE", "DISABLED").contains(status)) {
            throw BizException.badRequest("status must be ACTIVE or DISABLED");
        }
        Map<String, Object> user = requireUser(current, userId);
        if ("DISABLED".equals(status) && isLastActiveGroupAdmin(current.tenantId(), userId)) {
            throw BizException.conflict("Cannot disable the last active GROUP_ADMIN");
        }
        if (userId == current.userId() && "DISABLED".equals(status)) {
            throw BizException.conflict("Cannot disable the current user");
        }
        String beforeStatus = String.valueOf(user.get("status"));
        jdbcTemplate.update("""
                UPDATE sys_user SET status = ? WHERE tenant_id = ? AND id = ?
                """, status, current.tenantId(), userId);
        if ("DISABLED".equals(status)) {
            authService.revokeUserTokens(current.tenantId(), userId);
        }
        auditService.record("WRITE", "IAM_USER_STATUS_" + status, "USER", userId,
                String.valueOf(user.get("username")), null, "User status changed to " + status,
                "SUCCESS", "HIGH",
                List.of(AuditFieldDiff.of("status", "账号状态", beforeStatus, status)));
        return requireUser(current, userId);
    }

    @Transactional
    public Map<String, Object> assignRoles(long userId, List<Long> roleIds, Long scopeStoreId) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireAdmin(current);
        Map<String, Object> beforeUser = requireUser(current, userId);
        if (roleIds == null || roleIds.isEmpty()) {
            throw BizException.badRequest("At least one role is required");
        }
        long scope = scopeStoreId == null ? 0L : scopeStoreId;
        if (scope != 0L) {
            Long storeCount = jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM sys_store WHERE tenant_id = ? AND id = ?
                    """, Long.class, current.tenantId(), scope);
            if (storeCount == null || storeCount == 0) {
                throw BizException.badRequest("scopeStoreId is not in the current tenant");
            }
        }
        List<Long> otherStoreRoleIds = jdbcTemplate.queryForList("""
                SELECT ur.role_id FROM sys_user_role ur
                WHERE ur.tenant_id = ? AND ur.user_id = ? AND ur.scope_store_id <> ?
                """, Long.class, current.tenantId(), userId, scope);
        List<Long> effectiveRoleIds = new ArrayList<>(otherStoreRoleIds);
        for (Long roleId : roleIds) {
            if (!effectiveRoleIds.contains(roleId)) {
                effectiveRoleIds.add(roleId);
            }
        }
        boolean wouldRemainGroupAdmin = isLastActiveGroupAdmin(current.tenantId(), userId)
                && !containsGroupAdmin(current.tenantId(), effectiveRoleIds);
        if (wouldRemainGroupAdmin) {
            throw BizException.conflict("Cannot remove GROUP_ADMIN from the last active GROUP_ADMIN");
        }
        for (Long roleId : roleIds) {
            Long roleCount = jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM sys_role WHERE tenant_id = ? AND id = ?
                    """, Long.class, current.tenantId(), roleId);
            if (roleCount == null || roleCount == 0) {
                throw BizException.badRequest("Role not found: " + roleId);
            }
        }
        List<String> beforeRoles = jdbcTemplate.queryForList("""
                SELECT r.role_code FROM sys_user_role ur
                JOIN sys_role r ON r.id = ur.role_id AND r.tenant_id = ur.tenant_id
                WHERE ur.tenant_id = ? AND ur.user_id = ? ORDER BY r.role_code
                """, String.class, current.tenantId(), userId);
        jdbcTemplate.update("""
                DELETE FROM sys_user_role
                WHERE tenant_id = ? AND user_id = ? AND scope_store_id = ?
                """, current.tenantId(), userId, scope);
        for (Long roleId : roleIds) {
            jdbcTemplate.update("""
                    INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, scope_store_id)
                    VALUES (?, ?, ?, ?, ?)
                    """, com.baomidou.mybatisplus.core.toolkit.IdWorker.getId(),
                    current.tenantId(), userId, roleId, scope);
        }
        long tokenVersion = authService.revokeUserTokens(current.tenantId(), userId);
        List<String> afterRoles = jdbcTemplate.queryForList("""
                SELECT r.role_code FROM sys_user_role ur
                JOIN sys_role r ON r.id = ur.role_id AND r.tenant_id = ur.tenant_id
                WHERE ur.tenant_id = ? AND ur.user_id = ? ORDER BY r.role_code
                """, String.class, current.tenantId(), userId);
        auditService.record("WRITE", "IAM_USER_ROLES_UPDATED", "USER", userId,
                String.valueOf(beforeUser.get("username")), null,
                "User roles updated; token_version " + tokenVersion, "SUCCESS", "HIGH",
                List.of(AuditFieldDiff.of("roles", "角色集合", beforeRoles, afterRoles),
                        AuditFieldDiff.of("scopeStoreId", "角色生效门店", scope, scope)));
        return Map.of("userId", userId, "tokenVersion", tokenVersion);
    }

    @Transactional
    public Map<String, Object> kickOut(long userId) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireAdmin(current);
        Map<String, Object> beforeUser = requireUser(current, userId);
        long tokenVersion = authService.revokeUserTokens(current.tenantId(), userId);
        auditService.record("WRITE", "IAM_USER_KICKED_OUT", "USER", userId,
                String.valueOf(beforeUser.get("username")), null,
                "User sessions revoked; token_version " + tokenVersion, "SUCCESS", "HIGH", null);
        return Map.of("userId", userId, "tokenVersion", tokenVersion);
    }

    public Map<String, Object> storeBrandAuthorization(long storeId) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireAdmin(current);
        requireStore(current, storeId);
        List<Map<String, Object>> brands = jdbcTemplate.queryForList("""
                SELECT b.id AS brand_id, b.brand_code, b.brand_name, b.brand_scope, b.status AS brand_status,
                       COALESCE(sb.status, 'INACTIVE') AS status
                FROM mst_brand b
                LEFT JOIN sys_store_brand sb
                  ON sb.brand_id = b.id AND sb.tenant_id = b.tenant_id AND sb.store_id = ?
                WHERE b.tenant_id = ?
                ORDER BY b.sort_order, b.id
                """, storeId, current.tenantId());
        return Map.of("storeId", storeId, "brands", brands);
    }

    @Transactional
    public Map<String, Object> configureStoreBrands(long storeId, List<StoreBrandGrant> grants) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireAdmin(current);
        requireStore(current, storeId);
        if (grants == null) {
            throw BizException.badRequest("grants is required");
        }
        LocalDateTime now = LocalDateTime.now();
        for (StoreBrandGrant grant : grants) {
            if (!List.of("ACTIVE", "INACTIVE").contains(grant.status())) {
                throw BizException.badRequest("Brand authorization status must be ACTIVE or INACTIVE");
            }
            Long brandCount = jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM mst_brand WHERE tenant_id = ? AND id = ?
                    """, Long.class, current.tenantId(), grant.brandId());
            if (brandCount == null || brandCount == 0) {
                throw BizException.notFound("Brand not found: " + grant.brandId());
            }
            List<Long> existing = jdbcTemplate.queryForList("""
                    SELECT id FROM sys_store_brand
                    WHERE tenant_id = ? AND store_id = ? AND brand_id = ?
                    """, Long.class, current.tenantId(), storeId, grant.brandId());
            if (existing.isEmpty()) {
                jdbcTemplate.update("""
                        INSERT INTO sys_store_brand (id, tenant_id, store_id, brand_id, status, created_at)
                        VALUES (?, ?, ?, ?, ?, ?)
                        """, com.baomidou.mybatisplus.core.toolkit.IdWorker.getId(),
                        current.tenantId(), storeId, grant.brandId(), grant.status(), now);
            } else {
                jdbcTemplate.update("""
                        UPDATE sys_store_brand SET status = ? WHERE tenant_id = ? AND id = ?
                        """, grant.status(), current.tenantId(), existing.getFirst());
            }
        }
        auditService.record("WRITE", "IAM_STORE_BRANDS_UPDATED", "STORE", storeId,
                null, null, "Store brand authorizations updated", "SUCCESS");
        return storeBrandAuthorization(storeId);
    }

    public boolean isLastActiveGroupAdmin(long tenantId, long userId) {
        Long isAdmin = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM sys_user u
                JOIN sys_user_role ur ON ur.user_id = u.id AND ur.tenant_id = u.tenant_id
                JOIN sys_role r ON r.id = ur.role_id AND r.tenant_id = ur.tenant_id
                WHERE u.tenant_id = ? AND u.id = ? AND u.status = 'ACTIVE' AND r.role_code = 'GROUP_ADMIN'
                """, Long.class, tenantId, userId);
        if (isAdmin == null || isAdmin == 0) {
            return false;
        }
        Long others = jdbcTemplate.queryForObject("""
                SELECT COUNT(DISTINCT u.id)
                FROM sys_user u
                JOIN sys_user_role ur ON ur.user_id = u.id AND ur.tenant_id = u.tenant_id
                JOIN sys_role r ON r.id = ur.role_id AND r.tenant_id = ur.tenant_id
                WHERE u.tenant_id = ? AND u.id <> ? AND u.status = 'ACTIVE' AND r.role_code = 'GROUP_ADMIN'
                """, Long.class, tenantId, userId);
        return others == null || others == 0;
    }

    private boolean containsGroupAdmin(long tenantId, List<Long> roleIds) {
        Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_role
                WHERE tenant_id = ? AND role_code = 'GROUP_ADMIN' AND id IN (%s)
                """.formatted(roleIds.stream().map(String::valueOf).reduce((a, b) -> a + "," + b).orElse("-1")),
                Long.class, tenantId);
        return count != null && count > 0;
    }

    private Map<String, Object> requireUser(TenantContext.CurrentUser current, long userId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT id, username, real_name, status, token_version
                FROM sys_user WHERE tenant_id = ? AND id = ?
                """, current.tenantId(), userId);
        if (rows.isEmpty()) {
            throw BizException.notFound("User not found");
        }
        return rows.getFirst();
    }

    private void requireStore(TenantContext.CurrentUser current, long storeId) {
        Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_store WHERE tenant_id = ? AND id = ?
                """, Long.class, current.tenantId(), storeId);
        if (count == null || count == 0) {
            throw BizException.notFound("Store not found");
        }
    }

    private void requireAdmin(TenantContext.CurrentUser current) {
        if (!current.hasRole("GROUP_ADMIN")) {
            throw BizException.forbidden("Current role cannot manage IAM");
        }
    }

    public record StoreBrandGrant(long brandId, String status) {
    }
}
