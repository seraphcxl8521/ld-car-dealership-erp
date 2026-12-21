package com.ld.cardealer.iam.application;

import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.platform.SupportSessionResolver;
import com.ld.cardealer.infra.platform.TenantStatusPolicy;
import com.ld.cardealer.infra.security.JwtTokenProvider;
import com.ld.cardealer.infra.security.SecurityStateStore;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class AuthService {

    public record LoginRequest(String tenantId, String username, String password, String storeId) {
    }

    public record LoginResponse(String token, String refreshToken, int expiresInSeconds) {
    }

    public record RefreshRequest(String refreshToken) {
    }

    public record SessionUser(long tenantId, long userId, String userName, long storeId,
                              String storeName, List<Long> allowedStores, List<String> roles,
                              String tenantName, String tenantLogoUrl, String tenantThemeColor) {
    }

    private static final java.util.regex.Pattern THEME_COLOR = java.util.regex.Pattern.compile("^#[0-9a-fA-F]{6}$");

    private final JdbcTemplate jdbcTemplate;
    private final StoreAccessService storeAccessService;
    private final TenantStatusPolicy tenantStatusPolicy;
    private final SupportSessionResolver supportSessionResolver;
    private final JwtTokenProvider jwtTokenProvider;
    private final SecurityStateStore securityStateStore;
    private final AuditService auditService;
    private final int loginMaxFailures;
    private final long loginLockSeconds;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public AuthService(JdbcTemplate jdbcTemplate, StoreAccessService storeAccessService,
                       TenantStatusPolicy tenantStatusPolicy,
                       SupportSessionResolver supportSessionResolver,
                       JwtTokenProvider jwtTokenProvider,
                       SecurityStateStore securityStateStore,
                       AuditService auditService,
                       @Value("${erp.security.login-max-failures:5}") int loginMaxFailures,
                       @Value("${erp.security.login-lock-seconds:900}") long loginLockSeconds) {
        this.jdbcTemplate = jdbcTemplate;
        this.storeAccessService = storeAccessService;
        this.tenantStatusPolicy = tenantStatusPolicy;
        this.supportSessionResolver = supportSessionResolver;
        this.jwtTokenProvider = jwtTokenProvider;
        this.securityStateStore = securityStateStore;
        this.auditService = auditService;
        this.loginMaxFailures = loginMaxFailures;
        this.loginLockSeconds = loginLockSeconds;
    }

    public LoginResponse login(LoginRequest request) {
        long tenantId;
        try {
            tenantId = Long.parseLong(request.tenantId() == null ? "" : request.tenantId().trim());
        } catch (NumberFormatException ex) {
            auditService.recordAuthFailure(0L, request.username(), "AUTH_LOGIN_FAILED",
                    "Login failed: invalid tenant id");
            throw BizException.badRequest("Tenant id is required");
        }
        String username = request.username() == null ? "" : request.username().trim();
        if (securityStateStore.loginFailureCount(String.valueOf(tenantId), username) >= loginMaxFailures) {
            long retryAfterMinutes = Math.max(1, (securityStateStore
                    .loginLockRemaining(String.valueOf(tenantId), username).toSeconds() + 59) / 60);
            auditService.recordAuthFailure(tenantId, username, "AUTH_LOGIN_FAILED",
                    "Login failed: account temporarily locked; retry after " + retryAfterMinutes + " minutes");
            throw BizException.forbidden(
                    "Account is temporarily locked; retry after " + retryAfterMinutes + " minutes");
        }
        if (!tenantStatusPolicy.isUsable(tenantId)) {
            auditService.recordAuthFailure(tenantId, username, "AUTH_LOGIN_FAILED",
                    "Login failed: tenant is suspended or expired");
            throw BizException.forbidden("Tenant is suspended or expired");
        }
        List<UserRow> users = jdbcTemplate.query("""
                        SELECT id, tenant_id, password_hash, real_name, primary_store_id, status, token_version
                        FROM sys_user
                        WHERE tenant_id = ? AND username = ?
                        """,
                (rs, rowNum) -> mapUser(rs), tenantId, username);
        if (users.isEmpty()) {
            recordLoginFailure(tenantId, username);
            auditService.recordAuthFailure(tenantId, username, "AUTH_LOGIN_FAILED",
                    "Login failed: invalid tenant, username or password");
            throw BizException.badRequest("Invalid tenant, username or password");
        }
        UserRow user = users.getFirst();
        if (!"ACTIVE".equals(user.status())
                || request.password() == null
                || !encoder.matches(request.password(), normalizeBcrypt(user.passwordHash()))) {
            recordLoginFailure(tenantId, username);
            auditService.recordAuthFailure(tenantId, username, "AUTH_LOGIN_FAILED",
                    "Login failed: invalid tenant, username or password");
            throw BizException.badRequest("Invalid tenant, username or password");
        }
        securityStateStore.clearLoginFailure(String.valueOf(tenantId), username);

        String dataScope = dataScope(tenantId, user.id(), null);
        Long requestedStoreId = null;
        if (request.storeId() != null && !request.storeId().isBlank()) {
            try {
                requestedStoreId = Long.parseLong(request.storeId().trim());
            } catch (NumberFormatException ex) {
                throw BizException.badRequest("storeId must be numeric");
            }
        }
        long storeId = storeAccessService.requireStore(
                tenantId, user.id(), dataScope, requestedStoreId);

        String sid = UUID.randomUUID().toString().replace("-", "");
        String accessToken = jwtTokenProvider.issueAccessToken(
                user.id(), tenantId, sid, user.tokenVersion());
        String refreshToken = jwtTokenProvider.issueRefreshToken(
                user.id(), tenantId, sid, user.tokenVersion());
        JwtTokenProvider.Claims accessClaims = jwtTokenProvider.parseAndVerify(accessToken);
        JwtTokenProvider.Claims refreshClaims = jwtTokenProvider.parseAndVerify(refreshToken);
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime refreshExpiresAt = now.plusSeconds(jwtTokenProvider.refreshTtlSeconds());
        jdbcTemplate.update("""
                        INSERT INTO sys_user_session
                        (token, tenant_id, user_id, current_store_id, expires_at, created_at,
                         jti, refresh_jti, refresh_token_hash, refresh_expires_at, revoked_at, last_used_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULL, ?)
                        """,
                sid, tenantId, user.id(), storeId, refreshExpiresAt, now,
                accessClaims.jti(), refreshClaims.jti(), sha256Hex(refreshToken),
                refreshExpiresAt, now);
        TenantContext.CurrentUser permissionUser = new TenantContext.CurrentUser(
                tenantId, user.id(), user.realName(), storeId,
                roles(tenantId, user.id(), storeId), dataScope, "HUMAN", null,
                storeAccessService.permittedStores(tenantId, user.id(), dataScope), false);
        auditService.record("AUTH", "AUTH_LOGIN_SUCCESS", "AUTH", user.id(), username, null,
                "Login succeeded for user " + username + " at store " + storeId,
                "SUCCESS", "NORMAL", null, permissionUser);
        return new LoginResponse(accessToken, refreshToken, (int) jwtTokenProvider.accessTtlSeconds());
    }

    public LoginResponse refresh(String refreshToken) {
        JwtTokenProvider.Claims claims = jwtTokenProvider.parseAndVerify(refreshToken);
        if (!JwtTokenProvider.REFRESH.equals(claims.act())) {
            throw BizException.unauthorized("Refresh token is required");
        }
        if (securityStateStore.isTokenBlacklisted(claims.jti())) {
            throw BizException.unauthorized("Refresh token has been revoked");
        }
        List<SessionRow> sessions = jdbcTemplate.query("""
                        SELECT token, tenant_id, user_id, current_store_id, expires_at, revoked_at,
                               refresh_jti, refresh_token_hash, refresh_expires_at
                        FROM sys_user_session
                        WHERE token = ? AND tenant_id = ? AND user_id = ?
                        """,
                (rs, rowNum) -> new SessionRow(
                        rs.getString("token"),
                        rs.getLong("tenant_id"),
                        rs.getLong("user_id"),
                        rs.getLong("current_store_id"),
                        toLocalDateTime(rs.getTimestamp("expires_at")),
                        toLocalDateTime(rs.getTimestamp("revoked_at")),
                        rs.getString("refresh_jti"),
                        rs.getString("refresh_token_hash"),
                        toLocalDateTime(rs.getTimestamp("refresh_expires_at"))),
                claims.sid(), claims.tenantId(), claims.userId());
        if (sessions.isEmpty()) {
            throw BizException.unauthorized("Session expired or invalid");
        }
        SessionRow session = sessions.getFirst();
        if (session.revokedAt() != null
                || !claims.jti().equals(session.refreshJti())
                || !sha256Hex(refreshToken).equals(session.refreshTokenHash())) {
            throw BizException.unauthorized("Refresh token has been revoked");
        }
        LocalDateTime now = LocalDateTime.now();
        if (session.refreshExpiresAt() == null || session.refreshExpiresAt().isBefore(now)
                || session.expiresAt().isBefore(now)) {
            throw BizException.unauthorized("Refresh token expired");
        }
        UserRow user = requireActiveUser(claims.tenantId(), claims.userId());
        if (user.tokenVersion() != claims.tokenVersion() || !"ACTIVE".equals(user.status())) {
            throw BizException.unauthorized("Refresh token has been revoked");
        }
        if (!tenantStatusPolicy.isUsable(claims.tenantId())) {
            throw BizException.forbidden("Tenant is suspended or expired");
        }
        String newAccess = jwtTokenProvider.issueAccessToken(
                user.id(), claims.tenantId(), claims.sid(), user.tokenVersion());
        String newRefresh = jwtTokenProvider.issueRefreshToken(
                user.id(), claims.tenantId(), claims.sid(), user.tokenVersion());
        JwtTokenProvider.Claims newAccessClaims = jwtTokenProvider.parseAndVerify(newAccess);
        JwtTokenProvider.Claims newRefreshClaims = jwtTokenProvider.parseAndVerify(newRefresh);
        LocalDateTime newRefreshExpiresAt = now.plusSeconds(jwtTokenProvider.refreshTtlSeconds());
        int updated = jdbcTemplate.update("""
                        UPDATE sys_user_session
                        SET jti = ?, refresh_jti = ?, refresh_token_hash = ?,
                            refresh_expires_at = ?, expires_at = ?, last_used_at = ?
                        WHERE tenant_id = ? AND token = ? AND revoked_at IS NULL AND refresh_jti = ?
                        """,
                newAccessClaims.jti(), newRefreshClaims.jti(), sha256Hex(newRefresh),
                newRefreshExpiresAt, newRefreshExpiresAt, now, claims.tenantId(),
                claims.sid(), claims.jti());
        if (updated == 0) {
            throw BizException.unauthorized("Refresh token has already been used");
        }
        securityStateStore.blacklistToken(claims.jti(),
                Duration.ofSeconds(Math.max(1, claims.remainingSeconds())));
        TenantContext.CurrentUser refreshedUser = new TenantContext.CurrentUser(
                user.tenantId(), user.id(), user.realName(), session.currentStoreId(),
                roles(user.tenantId(), user.id(), session.currentStoreId()),
                dataScope(user.tenantId(), user.id(), session.currentStoreId()), "HUMAN", null,
                storeAccessService.permittedStores(user.tenantId(), user.id(),
                        dataScope(user.tenantId(), user.id(), session.currentStoreId())), false);
        auditService.record("AUTH", "AUTH_REFRESH", "AUTH", user.id(), null, null,
                "Access token refreshed", "SUCCESS", "NORMAL", null, refreshedUser);
        return new LoginResponse(newAccess, newRefresh, (int) jwtTokenProvider.accessTtlSeconds());
    }

    public void logout(String accessToken) {
        JwtTokenProvider.Claims claims;
        try {
            claims = jwtTokenProvider.parseAndVerify(accessToken);
        } catch (BizException ignored) {
            return;
        }
        if (!JwtTokenProvider.ACCESS.equals(claims.act())) {
            return;
        }
        securityStateStore.blacklistToken(claims.jti(),
                Duration.ofSeconds(Math.max(1, claims.remainingSeconds())));
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT refresh_jti, refresh_expires_at
                FROM sys_user_session
                WHERE token = ? AND tenant_id = ? AND user_id = ?
                """, claims.sid(), claims.tenantId(), claims.userId());
        LocalDateTime now = LocalDateTime.now();
        if (!rows.isEmpty()) {
            Map<String, Object> row = rows.getFirst();
            Object refreshJti = row.get("refresh_jti");
            LocalDateTime refreshExpiresAt = toLocalDateTime(
                    toTimestamp(row.get("refresh_expires_at")));
            if (refreshJti != null && refreshExpiresAt != null && refreshExpiresAt.isAfter(now)) {
                securityStateStore.blacklistToken(String.valueOf(refreshJti),
                        Duration.between(now, refreshExpiresAt));
            }
        }
        jdbcTemplate.update("""
                UPDATE sys_user_session SET revoked_at = COALESCE(revoked_at, ?)
                WHERE token = ? AND tenant_id = ? AND user_id = ?
                """, now, claims.sid(), claims.tenantId(), claims.userId());
    }

    public long revokeUserTokens(long tenantId, long userId) {
        int updated = jdbcTemplate.update("""
                UPDATE sys_user SET token_version = token_version + 1
                WHERE tenant_id = ? AND id = ?
                """, tenantId, userId);
        if (updated == 0) {
            throw BizException.notFound("User not found");
        }
        jdbcTemplate.update("""
                UPDATE sys_user_session SET revoked_at = ?
                WHERE tenant_id = ? AND user_id = ? AND revoked_at IS NULL
                """, LocalDateTime.now(), tenantId, userId);
        Long version = jdbcTemplate.queryForObject(
                "SELECT token_version FROM sys_user WHERE tenant_id = ? AND id = ?",
                Long.class, tenantId, userId);
        return version == null ? 0L : version;
    }

    public TenantContext.CurrentUser authenticate(String token) {
        SupportSessionResolver.SupportSession support = supportSessionResolver.resolve(token);
        if (support != null) {
            return authenticateSupportSession(support);
        }
        if (token == null || token.split("\\.").length != 3) {
            throw BizException.forbidden("Session expired or invalid");
        }
        JwtTokenProvider.Claims claims = jwtTokenProvider.parseAndVerify(token);
        if (!JwtTokenProvider.ACCESS.equals(claims.act())) {
            throw BizException.unauthorized("Access token is required");
        }
        if (securityStateStore.isTokenBlacklisted(claims.jti())) {
            throw BizException.unauthorized("Token has been revoked");
        }
        UserRow user = requireActiveUser(claims.tenantId(), claims.userId());
        if (user.tokenVersion() != claims.tokenVersion()) {
            throw BizException.unauthorized("Token has been revoked");
        }
        if (!"ACTIVE".equals(user.status())) {
            throw BizException.forbidden("User is not active");
        }
        if (!tenantStatusPolicy.isUsable(claims.tenantId())) {
            throw BizException.forbidden("Tenant is suspended or expired");
        }
        List<Map<String, Object>> sessions = jdbcTemplate.queryForList("""
                SELECT current_store_id, revoked_at
                FROM sys_user_session
                WHERE token = ? AND tenant_id = ? AND user_id = ?
                """, claims.sid(), claims.tenantId(), claims.userId());
        if (sessions.isEmpty()) {
            throw BizException.unauthorized("Session expired or invalid");
        }
        Map<String, Object> session = sessions.getFirst();
        if (session.get("revoked_at") != null) {
            throw BizException.unauthorized("Session has been revoked");
        }
        long currentStoreId = ((Number) session.get("current_store_id")).longValue();
        jdbcTemplate.update("""
                UPDATE sys_user_session SET last_used_at = ?
                WHERE token = ? AND tenant_id = ? AND user_id = ?
                """, LocalDateTime.now(), claims.sid(), claims.tenantId(), claims.userId());
        String dataScope = dataScope(user.tenantId(), user.id(), currentStoreId);
        List<Long> permittedStores = storeAccessService.permittedStores(
                user.tenantId(), user.id(), dataScope);
        return new TenantContext.CurrentUser(
                user.tenantId(), user.id(), user.realName(), currentStoreId,
                roles(user.tenantId(), user.id(), currentStoreId), dataScope, "HUMAN", null,
                permittedStores, false);
    }

    private TenantContext.CurrentUser authenticateSupportSession(
            SupportSessionResolver.SupportSession support) {
        if (!support.grantActive()) {
            throw BizException.forbidden("Support grant is revoked or expired");
        }
        if (!tenantStatusPolicy.isUsable(support.targetTenantId())) {
            throw BizException.forbidden("Tenant is suspended or expired");
        }
        long storeId = firstOpenStore(support.targetTenantId());
        return new TenantContext.CurrentUser(
                support.targetTenantId(), support.platformUserId(), support.platformUserName(),
                storeId, List.of("GROUP_ADMIN"), "ALL_TENANT", "IMPERSONATED", support.platformUserId(),
                jdbcTemplate.queryForList(
                        "SELECT id FROM sys_store WHERE tenant_id = ? AND status = 'OPEN' ORDER BY id",
                        Long.class, support.targetTenantId()), false);
    }

    private UserRow requireActiveUser(long tenantId, long userId) {
        List<UserRow> users = jdbcTemplate.query("""
                        SELECT id, tenant_id, password_hash, real_name, primary_store_id, status, token_version
                        FROM sys_user
                        WHERE tenant_id = ? AND id = ?
                        """,
                (rs, rowNum) -> mapUser(rs), tenantId, userId);
        if (users.isEmpty()) {
            throw BizException.unauthorized("User is not active");
        }
        return users.getFirst();
    }

    private void recordLoginFailure(long tenantId, String username) {
        securityStateStore.incrementLoginFailure(
                String.valueOf(tenantId), username, Duration.ofSeconds(loginLockSeconds));
    }

    private long firstOpenStore(long tenantId) {
        List<Long> storeIds = jdbcTemplate.queryForList(
                "SELECT id FROM sys_store WHERE tenant_id = ? AND status = 'OPEN' ORDER BY id LIMIT 1",
                Long.class, tenantId);
        return storeIds.isEmpty() ? 0L : storeIds.getFirst();
    }

    public SessionUser sessionUser(TenantContext.CurrentUser current) {
        boolean impersonated = "IMPERSONATED".equals(current.actorType());
        String dataScope = impersonated ? current.dataScope()
                : dataScope(current.tenantId(), current.userId(), current.currentStoreId());
        List<Long> allowed = storeAccessService.permittedStores(
                current.tenantId(), current.userId(), dataScope);
        if (impersonated) {
            allowed = jdbcTemplate.queryForList(
                    "SELECT id FROM sys_store WHERE tenant_id = ? AND status = 'OPEN' ORDER BY id",
                    Long.class, current.tenantId());
        }
        String storeName = allowed.isEmpty() ? "" : jdbcTemplate.queryForList(
                "SELECT store_name FROM sys_store WHERE tenant_id = ? AND id = ?",
                String.class, current.tenantId(), current.currentStoreId())
                .stream().findFirst().orElse("");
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
        if ("IMPERSONATED".equals(current.actorType())) {
            Long count = jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM sys_store
                    WHERE tenant_id = ? AND id = ? AND status = 'OPEN'
                    """, Long.class, current.tenantId(), storeId);
            if (count == null || count == 0) {
                throw BizException.forbidden("Store is outside the current tenant");
            }
            List<Long> allowedStores = jdbcTemplate.queryForList(
                    "SELECT id FROM sys_store WHERE tenant_id = ? AND status = 'OPEN' ORDER BY id",
                    Long.class, current.tenantId());
            return new TenantContext.CurrentUser(current.tenantId(), current.userId(),
                    current.userName(), storeId, current.roleCodes(), current.dataScope(),
                    current.actorType(), current.delegatedByUserId(), allowedStores, false);
        }
        long validStore = storeAccessService.requireStore(
                current.tenantId(), current.userId(),
                dataScope(current.tenantId(), current.userId(), storeId), storeId);
        String switchedScope = dataScope(current.tenantId(), current.userId(), validStore);
        return new TenantContext.CurrentUser(current.tenantId(), current.userId(),
                current.userName(), validStore, roles(current.tenantId(), current.userId(), validStore),
                switchedScope, current.actorType(), current.delegatedByUserId(),
                storeAccessService.permittedStores(current.tenantId(), current.userId(), switchedScope),
                false);
    }

    public TenantContext.CurrentUser switchToAllStores(TenantContext.CurrentUser current) {
        if (!current.hasAllTenantScope() && !current.hasRegionScope()) {
            throw BizException.forbidden("X-Store-Id: ALL requires ALL_TENANT or REGION data scope");
        }
        List<Long> stores = "IMPERSONATED".equals(current.actorType())
                ? jdbcTemplate.queryForList(
                        "SELECT id FROM sys_store WHERE tenant_id = ? AND status = 'OPEN' ORDER BY id",
                        Long.class, current.tenantId())
                : storeAccessService.permittedStores(
                        current.tenantId(), current.userId(), current.dataScope());
        return new TenantContext.CurrentUser(current.tenantId(), current.userId(),
                current.userName(), 0L, current.roleCodes(), current.dataScope(),
                current.actorType(), current.delegatedByUserId(), stores, true);
    }

    public void updateSessionStore(String accessToken, long storeId) {
        JwtTokenProvider.Claims claims;
        try {
            claims = jwtTokenProvider.parseAndVerify(accessToken);
        } catch (BizException ex) {
            return;
        }
        int updated = jdbcTemplate.update("""
                UPDATE sys_user_session SET current_store_id = ?
                WHERE token = ? AND tenant_id = ? AND user_id = ? AND revoked_at IS NULL
                """, storeId, claims.sid(), claims.tenantId(), claims.userId());
        if (updated == 0) {
            throw BizException.forbidden("Session is invalid");
        }
    }

    private String dataScope(long tenantId, long userId, Long currentStoreId) {
        List<String> scopes = jdbcTemplate.queryForList("""
                        SELECT r.data_scope
                        FROM sys_user_role ur
                        JOIN sys_role r ON r.id = ur.role_id AND r.tenant_id = ur.tenant_id
                        WHERE ur.tenant_id = ? AND ur.user_id = ?
                          AND (ur.scope_store_id = 0 OR ur.scope_store_id = COALESCE(?, ur.scope_store_id))
                        ORDER BY CASE r.data_scope
                            WHEN 'ALL_TENANT' THEN 4
                            WHEN 'REGION' THEN 3
                            WHEN 'STORE' THEN 2
                            WHEN 'SELF' THEN 1
                            ELSE 0 END DESC
                        LIMIT 1
                        """,
                String.class, tenantId, userId, currentStoreId);
        return scopes.isEmpty() ? "SELF" : scopes.getFirst();
    }

    private List<String> roles(long tenantId, long userId, long currentStoreId) {
        return jdbcTemplate.queryForList("""
                        SELECT r.role_code
                        FROM sys_user_role ur
                        JOIN sys_role r ON r.id = ur.role_id AND r.tenant_id = ur.tenant_id
                        WHERE ur.tenant_id = ? AND ur.user_id = ?
                          AND (ur.scope_store_id = 0 OR ur.scope_store_id = ?)
                        ORDER BY r.role_code
                        """,
                String.class, tenantId, userId, currentStoreId);
    }

    private UserRow mapUser(ResultSet rs) throws SQLException {
        return new UserRow(
                rs.getLong("id"),
                rs.getLong("tenant_id"),
                rs.getString("password_hash"),
                rs.getString("real_name"),
                rs.getLong("primary_store_id"),
                rs.getString("status"),
                rs.getInt("token_version"));
    }

    private String normalizeBcrypt(String hash) {
        return hash.startsWith("$2y$") ? "$2a$" + hash.substring(4) : hash;
    }

    private String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to hash refresh token", ex);
        }
    }

    private LocalDateTime toLocalDateTime(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toLocalDateTime();
    }

    private Timestamp toTimestamp(Object value) {
        if (value instanceof Timestamp ts) {
            return ts;
        }
        if (value instanceof LocalDateTime ldt) {
            return Timestamp.valueOf(ldt);
        }
        return null;
    }

    private record UserRow(long id, long tenantId, String passwordHash, String realName,
                           long primaryStoreId, String status, int tokenVersion) {
    }

    private record SessionRow(String sid, long tenantId, long userId, long currentStoreId,
                              LocalDateTime expiresAt, LocalDateTime revokedAt,
                              String refreshJti, String refreshTokenHash,
                              LocalDateTime refreshExpiresAt) {
    }
}
