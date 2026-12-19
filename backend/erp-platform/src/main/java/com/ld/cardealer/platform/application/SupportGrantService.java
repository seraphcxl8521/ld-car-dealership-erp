package com.ld.cardealer.platform.application;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.platform.PlatformContext;
import com.ld.cardealer.infra.platform.SupportSessionResolver;
import com.ld.cardealer.infra.platform.TenantStatusPolicy;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;

@Service
public class SupportGrantService implements SupportSessionResolver {

    public record CreateGrantRequest(String grantScope, String reason, Integer durationHours) {
    }

    public record ImpersonateResult(String token, LocalDateTime expiresAt, long tenantId,
                                    String tenantName, String grantScope) {
    }

    public record GrantView(long id, long targetTenantId, String tenantName, long grantedByUserId,
                            Long platformUserId, String grantScope, String reason, String status,
                            String effectiveStatus, LocalDateTime expiresAt, LocalDateTime revokedAt,
                            LocalDateTime createdAt) {
    }

    private final JdbcTemplate jdbcTemplate;
    private final TenantStatusPolicy tenantStatusPolicy;
    private final PlatformAuditService platformAuditService;
    private final AuditService auditService;
    private final SecureRandom random = new SecureRandom();

    public SupportGrantService(JdbcTemplate jdbcTemplate, TenantStatusPolicy tenantStatusPolicy,
                               PlatformAuditService platformAuditService, AuditService auditService) {
        this.jdbcTemplate = jdbcTemplate;
        this.tenantStatusPolicy = tenantStatusPolicy;
        this.platformAuditService = platformAuditService;
        this.auditService = auditService;
    }

    // ---------- tenant side ----------

    public List<GrantView> listForCurrentTenant() {
        TenantContext.CurrentUser current = TenantContext.require();
        requireGroupAdmin(current);
        return jdbcTemplate.query("""
                        SELECT g.id, g.target_tenant_id, t.tenant_name, g.granted_by_user_id,
                               g.platform_user_id, g.grant_scope, g.reason, g.status,
                               g.expires_at, g.revoked_at, g.created_at
                        FROM plt_support_grant g
                        JOIN plt_tenant t ON t.id = g.target_tenant_id
                        WHERE g.target_tenant_id = ?
                        ORDER BY g.created_at DESC, g.id DESC
                        """,
                (rs, rowNum) -> mapGrant(rs), current.tenantId());
    }

    @Transactional
    public GrantView createForCurrentTenant(CreateGrantRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireGroupAdmin(current);
        if (!tenantStatusPolicy.isUsable(current.tenantId())) {
            throw BizException.forbidden("Tenant is suspended or expired");
        }
        String scope = request.grantScope() == null || request.grantScope().isBlank()
                ? "READ_ONLY" : request.grantScope().trim().toUpperCase();
        if (!List.of("READ_ONLY", "LIMITED_WRITE").contains(scope)) {
            throw BizException.badRequest("grantScope must be READ_ONLY or LIMITED_WRITE");
        }
        int hours = request.durationHours() == null ? 2 : request.durationHours();
        if (hours < 1 || hours > 24) {
            throw BizException.badRequest("durationHours must be between 1 and 24");
        }
        if (request.reason() == null || request.reason().isBlank()) {
            throw BizException.badRequest("reason is required");
        }
        long id = IdWorker.getId();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expiresAt = now.plusHours(hours);
        jdbcTemplate.update("""
                        INSERT INTO plt_support_grant
                        (id, target_tenant_id, granted_by_user_id, platform_user_id, grant_scope,
                         reason, status, expires_at, revoked_at, created_at)
                        VALUES (?, ?, ?, NULL, ?, ?, 'ACTIVE', ?, NULL, ?)
                        """,
                id, current.tenantId(), current.userId(), scope, request.reason().trim(),
                expiresAt, now);
        platformAuditService.recordTenantInitiated(current.userName(), "SUPPORT_GRANT_CREATED",
                current.tenantId(), "PLT_SUPPORT_GRANT", id,
                "Tenant admin created " + scope + " grant for " + hours + "h: " + request.reason(),
                "SUCCESS");
        return findGrant(id);
    }

    @Transactional
    public GrantView revokeForCurrentTenant(long grantId) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireGroupAdmin(current);
        GrantView grant = findGrant(grantId);
        if (grant.targetTenantId() != current.tenantId()) {
            throw BizException.notFound("Support grant not found in the current tenant");
        }
        if (!"ACTIVE".equals(grant.status())) {
            throw BizException.conflict("Support grant is not active");
        }
        jdbcTemplate.update("""
                        UPDATE plt_support_grant SET status = 'REVOKED', revoked_at = ?
                        WHERE id = ?
                        """, LocalDateTime.now(), grantId);
        jdbcTemplate.update("DELETE FROM plt_support_session WHERE grant_id = ?", grantId);
        platformAuditService.recordTenantInitiated(current.userName(), "SUPPORT_GRANT_REVOKED",
                current.tenantId(), "PLT_SUPPORT_GRANT", grantId,
                "Tenant admin revoked support grant", "SUCCESS");
        return findGrant(grantId);
    }

    public List<Map<String, Object>> supportAuditsForCurrentTenant() {
        TenantContext.CurrentUser current = TenantContext.require();
        requireGroupAdmin(current);
        return jdbcTemplate.queryForList("""
                SELECT id, operator_id, operator_name, action, summary, actor_type,
                       delegated_by_user_id, created_at
                FROM sys_audit_log
                WHERE tenant_id = ? AND actor_type = 'IMPERSONATED'
                ORDER BY created_at DESC, id DESC
                LIMIT 100
                """, current.tenantId());
    }

    // ---------- platform side ----------

    public List<GrantView> listAll(Long tenantId) {
        if (tenantId == null) {
            return jdbcTemplate.query("""
                            SELECT g.id, g.target_tenant_id, t.tenant_name, g.granted_by_user_id,
                                   g.platform_user_id, g.grant_scope, g.reason, g.status,
                                   g.expires_at, g.revoked_at, g.created_at
                            FROM plt_support_grant g
                            JOIN plt_tenant t ON t.id = g.target_tenant_id
                            ORDER BY g.created_at DESC, g.id DESC
                            """,
                    (rs, rowNum) -> mapGrant(rs));
        }
        return jdbcTemplate.query("""
                        SELECT g.id, g.target_tenant_id, t.tenant_name, g.granted_by_user_id,
                               g.platform_user_id, g.grant_scope, g.reason, g.status,
                               g.expires_at, g.revoked_at, g.created_at
                        FROM plt_support_grant g
                        JOIN plt_tenant t ON t.id = g.target_tenant_id
                        WHERE g.target_tenant_id = ?
                        ORDER BY g.created_at DESC, g.id DESC
                        """,
                (rs, rowNum) -> mapGrant(rs), tenantId);
    }

    @Transactional
    public ImpersonateResult impersonate(long grantId) {
        PlatformContext.PlatformUser platformUser = PlatformContext.require();
        GrantView grant = findGrant(grantId);
        if (!"ACTIVE".equals(grant.status())) {
            throw BizException.conflict("Support grant is not active");
        }
        if (grant.expiresAt() != null && grant.expiresAt().isBefore(LocalDateTime.now())) {
            throw BizException.conflict("Support grant has expired");
        }
        if (!"READ_ONLY".equals(grant.grantScope())) {
            throw BizException.conflict("LIMITED_WRITE support access is not available in this demo");
        }
        if (!tenantStatusPolicy.isUsable(grant.targetTenantId())) {
            throw BizException.conflict("Target tenant is suspended or expired");
        }
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime sessionExpires = grant.expiresAt().isBefore(now.plusHours(2))
                ? grant.expiresAt() : now.plusHours(2);
        jdbcTemplate.update("""
                        INSERT INTO plt_support_session
                        (token, platform_user_id, grant_id, target_tenant_id, expires_at, created_at)
                        VALUES (?, ?, ?, ?, ?, ?)
                        """,
                token, platformUser.platformUserId(), grantId, grant.targetTenantId(),
                sessionExpires, now);
        jdbcTemplate.update("""
                        UPDATE plt_support_grant SET platform_user_id = ? WHERE id = ?
                        """, platformUser.platformUserId(), grantId);
        platformAuditService.recordPlatform("SUPPORT_IMPERSONATE", grant.targetTenantId(),
                "PLT_SUPPORT_GRANT", grantId,
                "Platform " + platformUser.username() + " started read-only support session", "SUCCESS");
        String tenantName = jdbcTemplate.queryForObject(
                "SELECT tenant_name FROM plt_tenant WHERE id = ?", String.class, grant.targetTenantId());
        return new ImpersonateResult(token, sessionExpires, grant.targetTenantId(),
                tenantName, grant.grantScope());
    }

    // ---------- SupportSessionResolver ----------

    @Override
    public SupportSession resolve(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT s.token, s.platform_user_id, s.grant_id, s.target_tenant_id, s.expires_at,
                       g.grant_scope, g.status AS grant_status, g.expires_at AS grant_expires_at,
                       g.revoked_at, u.real_name AS platform_user_name
                FROM plt_support_session s
                JOIN plt_support_grant g ON g.id = s.grant_id
                JOIN plt_platform_user u ON u.id = s.platform_user_id
                WHERE s.token = ?
                """, token);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> row = rows.getFirst();
        LocalDateTime sessionExpires = toLocalDateTime(row.get("expires_at"));
        LocalDateTime grantExpires = toLocalDateTime(row.get("grant_expires_at"));
        boolean active = "ACTIVE".equals(String.valueOf(row.get("grant_status")))
                && row.get("revoked_at") == null
                && sessionExpires.isAfter(LocalDateTime.now())
                && grantExpires.isAfter(LocalDateTime.now());
        return new SupportSession(
                token,
                ((Number) row.get("platform_user_id")).longValue(),
                String.valueOf(row.get("platform_user_name")),
                ((Number) row.get("grant_id")).longValue(),
                ((Number) row.get("target_tenant_id")).longValue(),
                String.valueOf(row.get("grant_scope")),
                active);
    }

    private GrantView findGrant(long grantId) {
        List<GrantView> rows = jdbcTemplate.query("""
                        SELECT g.id, g.target_tenant_id, t.tenant_name, g.granted_by_user_id,
                               g.platform_user_id, g.grant_scope, g.reason, g.status,
                               g.expires_at, g.revoked_at, g.created_at
                        FROM plt_support_grant g
                        JOIN plt_tenant t ON t.id = g.target_tenant_id
                        WHERE g.id = ?
                        """,
                (rs, rowNum) -> mapGrant(rs), grantId);
        if (rows.isEmpty()) {
            throw BizException.notFound("Support grant not found");
        }
        return rows.getFirst();
    }

    private GrantView mapGrant(java.sql.ResultSet rs) throws java.sql.SQLException {
        String status = rs.getString("status");
        Timestamp expiresTs = rs.getTimestamp("expires_at");
        LocalDateTime expiresAt = expiresTs == null ? null : expiresTs.toLocalDateTime();
        String effective = status;
        if ("ACTIVE".equals(status) && expiresAt != null && expiresAt.isBefore(LocalDateTime.now())) {
            effective = "EXPIRED";
        }
        Timestamp revokedTs = rs.getTimestamp("revoked_at");
        return new GrantView(
                rs.getLong("id"), rs.getLong("target_tenant_id"), rs.getString("tenant_name"),
                rs.getLong("granted_by_user_id"),
                rs.getObject("platform_user_id") == null ? null : rs.getLong("platform_user_id"),
                rs.getString("grant_scope"), rs.getString("reason"), status, effective,
                expiresAt, revokedTs == null ? null : revokedTs.toLocalDateTime(),
                rs.getTimestamp("created_at").toLocalDateTime());
    }

    private LocalDateTime toLocalDateTime(Object value) {
        if (value instanceof Timestamp ts) {
            return ts.toLocalDateTime();
        }
        if (value instanceof LocalDateTime ldt) {
            return ldt;
        }
        return LocalDateTime.parse(value.toString().replace(' ', 'T'));
    }

    private void requireGroupAdmin(TenantContext.CurrentUser current) {
        if (!current.hasRole("GROUP_ADMIN")) {
            throw BizException.forbidden("Only GROUP_ADMIN can manage support grants");
        }
    }
}
