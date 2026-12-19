package com.ld.cardealer.platform.application;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.iam.api.IamProvisioningFacade;
import com.ld.cardealer.infra.platform.PlatformContext;
import com.ld.cardealer.infra.platform.TenantStatusPolicy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class PlatformTenantService {

    public record CreateTenantRequest(String tenantCode, String tenantName, String contactName,
                                      String contactMobile, Long planId, Integer maxStores,
                                      Integer maxUsers, LocalDateTime expiredAt,
                                      String firstStoreCode, String firstStoreName,
                                      String adminUsername, String adminPassword, String adminRealName) {
    }

    public record UpdateTenantRequest(String tenantName, String contactName, String contactMobile,
                                      Long planId, Integer maxStores, Integer maxUsers,
                                      LocalDateTime expiredAt) {
    }

    public record TenantRow(long id, String tenantCode, String tenantName, String status,
                            String effectiveStatus, String contactName, String contactMobile,
                            Long planId, String planName, Integer maxStores, Integer maxUsers,
                            LocalDateTime expiredAt, long storeCount, long userCount,
                            LocalDateTime createdAt) {
    }

    public record TenantDetail(TenantRow tenant, List<Map<String, Object>> audits,
                               List<Map<String, Object>> grants) {
    }

    private final JdbcTemplate jdbcTemplate;
    private final IamProvisioningFacade provisioningFacade;
    private final TenantStatusPolicy tenantStatusPolicy;
    private final PlatformAuditService auditService;

    public PlatformTenantService(JdbcTemplate jdbcTemplate, IamProvisioningFacade provisioningFacade,
                                 TenantStatusPolicy tenantStatusPolicy, PlatformAuditService auditService) {
        this.jdbcTemplate = jdbcTemplate;
        this.provisioningFacade = provisioningFacade;
        this.tenantStatusPolicy = tenantStatusPolicy;
        this.auditService = auditService;
    }

    public List<TenantRow> list() {
        return jdbcTemplate.query("""
                SELECT t.id, t.tenant_code, t.tenant_name, t.status, t.contact_name, t.contact_mobile,
                       t.plan_id, p.plan_name, t.max_stores, t.max_users, t.expired_at, t.created_at,
                       (SELECT COUNT(*) FROM sys_store s WHERE s.tenant_id = t.id) AS store_count,
                       (SELECT COUNT(*) FROM sys_user u WHERE u.tenant_id = t.id) AS user_count
                FROM plt_tenant t
                LEFT JOIN plt_tenant_plan p ON p.id = t.plan_id
                ORDER BY t.id
                """, (rs, rowNum) -> mapTenant(rs));
    }

    public TenantRow get(long tenantId) {
        List<TenantRow> rows = jdbcTemplate.query("""
                SELECT t.id, t.tenant_code, t.tenant_name, t.status, t.contact_name, t.contact_mobile,
                       t.plan_id, p.plan_name, t.max_stores, t.max_users, t.expired_at, t.created_at,
                       (SELECT COUNT(*) FROM sys_store s WHERE s.tenant_id = t.id) AS store_count,
                       (SELECT COUNT(*) FROM sys_user u WHERE u.tenant_id = t.id) AS user_count
                FROM plt_tenant t
                LEFT JOIN plt_tenant_plan p ON p.id = t.plan_id
                WHERE t.id = ?
                """, (rs, rowNum) -> mapTenant(rs), tenantId);
        if (rows.isEmpty()) {
            throw BizException.notFound("Tenant not found");
        }
        return rows.getFirst();
    }

    public TenantDetail detail(long tenantId) {
        TenantRow tenant = get(tenantId);
        List<Map<String, Object>> audits = jdbcTemplate.queryForList("""
                SELECT id, platform_user_name, action, target_type, target_id, summary, result, created_at
                FROM plt_audit_log
                WHERE target_tenant_id = ?
                ORDER BY created_at DESC, id DESC
                LIMIT 20
                """, tenantId);
        List<Map<String, Object>> grants = jdbcTemplate.queryForList("""
                SELECT id, grant_scope, reason, status, expires_at, revoked_at, platform_user_id, created_at
                FROM plt_support_grant
                WHERE target_tenant_id = ?
                ORDER BY created_at DESC, id DESC
                """, tenantId);
        return new TenantDetail(tenant, audits, grants);
    }

    @Transactional
    public TenantRow create(CreateTenantRequest request) {
        if (request.tenantCode() == null || request.tenantCode().isBlank()
                || request.tenantName() == null || request.tenantName().isBlank()) {
            throw BizException.badRequest("tenantCode and tenantName are required");
        }
        String code = request.tenantCode().trim();
        Long existing = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM plt_tenant WHERE tenant_code = ?", Long.class, code);
        if (existing != null && existing > 0) {
            throw BizException.conflict("Tenant code already exists: " + code);
        }
        PlanDefaults plan = resolvePlan(request.planId());
        int maxStores = request.maxStores() == null ? (plan == null ? 1 : plan.defaultMaxStores()) : request.maxStores();
        int maxUsers = request.maxUsers() == null ? (plan == null ? 5 : plan.defaultMaxUsers()) : request.maxUsers();
        validateQuota(maxStores, maxUsers, 0, 0);

        long tenantId = IdWorker.getId();
        LocalDateTime now = LocalDateTime.now();
        jdbcTemplate.update("""
                        INSERT INTO plt_tenant
                        (id, tenant_code, tenant_name, status, created_at, contact_name, contact_mobile,
                         plan_id, max_stores, max_users, expired_at, updated_at)
                        VALUES (?, ?, ?, 'ACTIVE', ?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                tenantId, code, request.tenantName().trim(), now,
                request.contactName(), request.contactMobile(), request.planId(),
                maxStores, maxUsers, request.expiredAt(), now);

        IamProvisioningFacade.ProvisionResult provisioned = provisioningFacade.provision(
                new IamProvisioningFacade.ProvisionRequest(tenantId, request.firstStoreCode(),
                        request.firstStoreName(), request.adminUsername(), request.adminPassword(),
                        request.adminRealName()));
        auditService.recordPlatform("TENANT_CREATED", tenantId, "PLT_TENANT", tenantId,
                "Created tenant " + code + " store=" + provisioned.storeId()
                        + " admin=" + provisioned.adminUserId(), "SUCCESS");
        return get(tenantId);
    }

    @Transactional
    public TenantRow update(long tenantId, UpdateTenantRequest request) {
        TenantRow current = get(tenantId);
        IamProvisioningFacade.TenantUsage usage = provisioningFacade.usage(tenantId);
        Integer maxStores = request.maxStores() == null ? current.maxStores()
                : request.maxStores();
        Integer maxUsers = request.maxUsers() == null ? current.maxUsers() : request.maxUsers();
        if (maxStores == null || maxUsers == null) {
            PlanDefaults plan = resolvePlan(request.planId() == null ? current.planId() : request.planId());
            if (maxStores == null) {
                maxStores = plan == null ? 1 : plan.defaultMaxStores();
            }
            if (maxUsers == null) {
                maxUsers = plan == null ? 5 : plan.defaultMaxUsers();
            }
        }
        validateQuota(maxStores, maxUsers, usage.stores(), usage.users());
        String name = request.tenantName() == null || request.tenantName().isBlank()
                ? current.tenantName() : request.tenantName().trim();
        jdbcTemplate.update("""
                        UPDATE plt_tenant
                        SET tenant_name = ?, contact_name = ?, contact_mobile = ?, plan_id = ?,
                            max_stores = ?, max_users = ?, expired_at = ?, updated_at = ?
                        WHERE id = ?
                        """,
                name,
                request.contactName() == null ? current.contactName() : request.contactName(),
                request.contactMobile() == null ? current.contactMobile() : request.contactMobile(),
                request.planId() == null ? current.planId() : request.planId(),
                maxStores, maxUsers,
                request.expiredAt() == null ? current.expiredAt() : request.expiredAt(),
                LocalDateTime.now(), tenantId);
        auditService.recordPlatform("TENANT_UPDATED", tenantId, "PLT_TENANT", tenantId,
                "Updated tenant profile/quota plan=" + request.planId(), "SUCCESS");
        return get(tenantId);
    }

    @Transactional
    public TenantRow suspend(long tenantId) {
        TenantRow tenant = get(tenantId);
        if ("SUSPENDED".equals(tenant.status())) {
            throw BizException.conflict("Tenant is already suspended");
        }
        jdbcTemplate.update("""
                        UPDATE plt_tenant SET status = 'SUSPENDED', updated_at = ? WHERE id = ?
                        """, LocalDateTime.now(), tenantId);
        auditService.recordPlatform("TENANT_SUSPENDED", tenantId, "PLT_TENANT", tenantId,
                "Suspended tenant " + tenant.tenantCode(), "SUCCESS");
        return get(tenantId);
    }

    @Transactional
    public TenantRow resume(long tenantId) {
        TenantRow tenant = get(tenantId);
        if (!"SUSPENDED".equals(tenant.status())) {
            throw BizException.conflict("Tenant is not suspended");
        }
        jdbcTemplate.update("""
                        UPDATE plt_tenant SET status = 'ACTIVE', updated_at = ? WHERE id = ?
                        """, LocalDateTime.now(), tenantId);
        auditService.recordPlatform("TENANT_RESUMED", tenantId, "PLT_TENANT", tenantId,
                "Resumed tenant " + tenant.tenantCode(), "SUCCESS");
        return get(tenantId);
    }

    private void validateQuota(int maxStores, int maxUsers, long usedStores, long usedUsers) {
        if (maxStores < 1 || maxUsers < 1) {
            throw BizException.badRequest("maxStores and maxUsers must be at least 1");
        }
        if (maxStores < usedStores || maxUsers < usedUsers) {
            throw BizException.badRequest(
                    "Quota cannot be lower than current usage: stores=" + usedStores + " users=" + usedUsers);
        }
    }

    private PlanDefaults resolvePlan(Long planId) {
        if (planId == null) {
            return null;
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT default_max_stores, default_max_users FROM plt_tenant_plan WHERE id = ?", planId);
        if (rows.isEmpty()) {
            throw BizException.badRequest("Plan not found");
        }
        Map<String, Object> row = rows.getFirst();
        return new PlanDefaults(((Number) row.get("default_max_stores")).intValue(),
                ((Number) row.get("default_max_users")).intValue());
    }

    private TenantRow mapTenant(java.sql.ResultSet rs) throws java.sql.SQLException {
        long id = rs.getLong("id");
        String expiredAtText = null;
        Timestamp expiredTs = rs.getTimestamp("expired_at");
        LocalDateTime expiredAt = expiredTs == null ? null : expiredTs.toLocalDateTime();
        return new TenantRow(
                id, rs.getString("tenant_code"), rs.getString("tenant_name"), rs.getString("status"),
                tenantStatusPolicy.effectiveStatus(id), rs.getString("contact_name"),
                rs.getString("contact_mobile"),
                rs.getObject("plan_id") == null ? null : rs.getLong("plan_id"),
                rs.getString("plan_name"),
                rs.getObject("max_stores") == null ? null : rs.getInt("max_stores"),
                rs.getObject("max_users") == null ? null : rs.getInt("max_users"),
                expiredAt, rs.getLong("store_count"), rs.getLong("user_count"),
                rs.getTimestamp("created_at").toLocalDateTime());
    }

    private record PlanDefaults(int defaultMaxStores, int defaultMaxUsers) {
    }
}
