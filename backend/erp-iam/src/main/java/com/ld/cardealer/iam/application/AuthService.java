package com.ld.cardealer.iam.application;

import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;

@Service
public class AuthService {

    public record LoginRequest(Long tenantId, String username, String password, Long storeId) {
    }

    public record SessionUser(long tenantId, long userId, String userName, long storeId,
                              String storeName, List<Long> allowedStores, List<String> roles,
                              String tenantName, String tenantLogoUrl, String tenantThemeColor) {
    }

    private static final java.util.regex.Pattern THEME_COLOR = java.util.regex.Pattern.compile("^#[0-9a-fA-F]{6}$");

    private final JdbcTemplate jdbcTemplate;
    private final StoreAccessService storeAccessService;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final SecureRandom random = new SecureRandom();

    public AuthService(JdbcTemplate jdbcTemplate, StoreAccessService storeAccessService) {
        this.jdbcTemplate = jdbcTemplate;
        this.storeAccessService = storeAccessService;
    }

    public String login(LoginRequest request) {
        List<UserRow> users = jdbcTemplate.query("""
                        SELECT id, tenant_id, password_hash, real_name, primary_store_id, status
                        FROM sys_user
                        WHERE tenant_id = ? AND username = ?
                        """,
                (rs, rowNum) -> mapUser(rs), request.tenantId(), request.username());
        if (users.isEmpty()) {
            throw BizException.badRequest("Invalid tenant, username or password");
        }
        UserRow user = users.getFirst();
        if (!"ACTIVE".equals(user.status())
                || !encoder.matches(request.password(), normalizeBcrypt(user.passwordHash()))) {
            throw BizException.badRequest("Invalid tenant, username or password");
        }

        String dataScope = dataScope(request.tenantId(), user.id());
        long storeId = storeAccessService.requireStore(
                request.tenantId(), user.id(), dataScope, request.storeId());

        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        LocalDateTime now = LocalDateTime.now();
        jdbcTemplate.update("""
                        INSERT INTO sys_user_session
                        (token, tenant_id, user_id, current_store_id, expires_at, created_at)
                        VALUES (?, ?, ?, ?, ?, ?)
                        """,
                token, request.tenantId(), user.id(), storeId, now.plusHours(12), now);
        return token;
    }

    public TenantContext.CurrentUser authenticate(String token) {
        List<SessionRow> sessions = jdbcTemplate.query("""
                        SELECT tenant_id, user_id, current_store_id, expires_at
                        FROM sys_user_session
                        WHERE token = ?
                        """,
                (rs, rowNum) -> new SessionRow(
                        rs.getLong("tenant_id"),
                        rs.getLong("user_id"),
                        rs.getLong("current_store_id"),
                        rs.getTimestamp("expires_at").toLocalDateTime()),
                token);
        if (sessions.isEmpty()) {
            throw BizException.forbidden("Session expired or invalid");
        }
        SessionRow session = sessions.getFirst();
        if (session.expiresAt().isBefore(LocalDateTime.now())) {
            throw BizException.forbidden("Session expired or invalid");
        }
        List<UserRow> users = jdbcTemplate.query("""
                        SELECT id, tenant_id, password_hash, real_name, primary_store_id, status
                        FROM sys_user
                        WHERE tenant_id = ? AND id = ?
                        """,
                (rs, rowNum) -> mapUser(rs), session.tenantId(), session.userId());
        if (users.isEmpty() || !"ACTIVE".equals(users.getFirst().status())) {
            throw BizException.forbidden("User is not active");
        }

        UserRow user = users.getFirst();
        String dataScope = dataScope(user.tenantId(), user.id());
        return new TenantContext.CurrentUser(
                user.tenantId(), user.id(), user.realName(), session.currentStoreId(),
                roles(user.tenantId(), user.id()), dataScope, "HUMAN", null);
    }

    public SessionUser sessionUser(TenantContext.CurrentUser current) {
        String dataScope = dataScope(current.tenantId(), current.userId());
        List<Long> allowed = storeAccessService.permittedStores(
                current.tenantId(), current.userId(), dataScope);
        String storeName = allowed.isEmpty() ? "" : jdbcTemplate.queryForObject(
                "SELECT store_name FROM sys_store WHERE id = ?", String.class, current.currentStoreId());
        TenantBrandingView branding = tenantBranding(current.tenantId());
        return new SessionUser(current.tenantId(), current.userId(), current.userName(),
                current.currentStoreId(), storeName, allowed, current.roleCodes(),
                branding.tenantName(), branding.logoUrl(), branding.themeColor());
    }

    private TenantBrandingView tenantBranding(long tenantId) {
        List<java.util.Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT tenant_name, logo_url, theme_color
                FROM plt_tenant
                WHERE id = ?
                """, tenantId);
        if (rows.isEmpty()) {
            return new TenantBrandingView("", null, null);
        }
        java.util.Map<String, Object> row = rows.getFirst();
        String name = row.get("tenant_name") == null ? "" : row.get("tenant_name").toString();
        String logoUrl = row.get("logo_url") == null ? null : row.get("logo_url").toString();
        if (logoUrl != null && logoUrl.isBlank()) {
            logoUrl = null;
        }
        Object rawColor = row.get("theme_color");
        String color = rawColor == null ? null : rawColor.toString();
        if (color != null && !THEME_COLOR.matcher(color).matches()) {
            color = null;
        }
        return new TenantBrandingView(name, logoUrl, color);
    }

    private record TenantBrandingView(String tenantName, String logoUrl, String themeColor) {
    }

    public TenantContext.CurrentUser switchStore(TenantContext.CurrentUser current, long storeId) {
        long validStore = storeAccessService.requireStore(
                current.tenantId(), current.userId(),
                dataScope(current.tenantId(), current.userId()), storeId);
        return new TenantContext.CurrentUser(current.tenantId(), current.userId(),
                current.userName(), validStore, current.roleCodes(),
                dataScope(current.tenantId(), current.userId()), current.actorType(),
                current.delegatedByUserId());
    }

    public void updateSessionStore(String token, long storeId) {
        int updated = jdbcTemplate.update(
                "UPDATE sys_user_session SET current_store_id = ? WHERE token = ?",
                storeId, token);
        if (updated == 0) {
            throw BizException.forbidden("Session is invalid");
        }
    }

    private String dataScope(long tenantId, long userId) {
        List<String> scopes = jdbcTemplate.queryForList("""
                        SELECT r.data_scope
                        FROM sys_user_role ur
                        JOIN sys_role r ON r.id = ur.role_id AND r.tenant_id = ur.tenant_id
                        WHERE ur.tenant_id = ? AND ur.user_id = ?
                        ORDER BY CASE r.data_scope
                            WHEN 'ALL_TENANT' THEN 4
                            WHEN 'REGION' THEN 3
                            WHEN 'STORE' THEN 2
                            WHEN 'SELF' THEN 1
                            ELSE 0 END DESC
                        LIMIT 1
                        """,
                String.class, tenantId, userId);
        return scopes.isEmpty() ? "SELF" : scopes.getFirst();
    }

    private List<String> roles(long tenantId, long userId) {
        return jdbcTemplate.queryForList("""
                        SELECT r.role_code
                        FROM sys_user_role ur
                        JOIN sys_role r ON r.id = ur.role_id AND r.tenant_id = ur.tenant_id
                        WHERE ur.tenant_id = ? AND ur.user_id = ?
                        """,
                String.class, tenantId, userId);
    }

    private UserRow mapUser(ResultSet rs) throws SQLException {
        return new UserRow(
                rs.getLong("id"),
                rs.getLong("tenant_id"),
                rs.getString("password_hash"),
                rs.getString("real_name"),
                rs.getLong("primary_store_id"),
                rs.getString("status"));
    }

    private String normalizeBcrypt(String hash) {
        return hash.startsWith("$2y$") ? "$2a$" + hash.substring(4) : hash;
    }

    private record UserRow(long id, long tenantId, String passwordHash, String realName,
                           long primaryStoreId, String status) {
    }

    private record SessionRow(long tenantId, long userId, long currentStoreId, LocalDateTime expiresAt) {
    }
}
