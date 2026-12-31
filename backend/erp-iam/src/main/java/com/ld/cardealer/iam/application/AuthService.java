package com.ld.cardealer.iam.application;

import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.platform.SupportSessionResolver;
import com.ld.cardealer.infra.platform.TenantStatusPolicy;
import com.ld.cardealer.infra.security.ErpStpKit;
import com.ld.cardealer.infra.security.SecurityStateStore;
import com.ld.cardealer.infra.tenant.TenantBrandingQuery;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.iam.infrastructure.IamRoleMapper;
import com.ld.cardealer.iam.infrastructure.IamStoreMapper;
import com.ld.cardealer.iam.infrastructure.IamUserMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

@Service
public class AuthService {

    public record LoginRequest(String tenantId, String username, String password, String storeId,
                               String device) {
    }

    public record LoginResponse(String token, int expiresInSeconds) {
    }

    public record ChangePasswordRequest(String oldPassword, String newPassword) {
    }

    public record SessionUser(long tenantId, long userId, String userName, long storeId,
                              String storeName, List<Long> allowedStores,
                              Map<Long, String> storeNames, List<String> roles,
                              String tenantName, String tenantLogoUrl, String tenantThemeColor) {
    }

    private static final java.util.regex.Pattern THEME_COLOR = java.util.regex.Pattern.compile("^#[0-9a-fA-F]{6}$");

    private final IamUserMapper userMapper;
    private final IamStoreMapper storeMapper;
    private final IamRoleMapper roleMapper;
    private final TenantBrandingQuery tenantBrandingQuery;
    private final StoreAccessService storeAccessService;
    private final TenantStatusPolicy tenantStatusPolicy;
    private final SupportSessionResolver supportSessionResolver;
    private final SecurityStateStore securityStateStore;
    private final AuditService auditService;
    private final int loginMaxFailures;
    private final long loginLockSeconds;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public AuthService(IamUserMapper userMapper,
                       IamStoreMapper storeMapper, IamRoleMapper roleMapper,
                       TenantBrandingQuery tenantBrandingQuery,
                       StoreAccessService storeAccessService,
                       TenantStatusPolicy tenantStatusPolicy,
                       SupportSessionResolver supportSessionResolver,
                       SecurityStateStore securityStateStore,
                       AuditService auditService,
                       @Value("${erp.security.login-max-failures:5}") int loginMaxFailures,
                       @Value("${erp.security.login-lock-seconds:900}") long loginLockSeconds) {
        this.userMapper = userMapper;
        this.storeMapper = storeMapper;
        this.roleMapper = roleMapper;
        this.tenantBrandingQuery = tenantBrandingQuery;
        this.storeAccessService = storeAccessService;
        this.tenantStatusPolicy = tenantStatusPolicy;
        this.supportSessionResolver = supportSessionResolver;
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
        return withTenantContext(tenantId, () -> loginInternal(request, tenantId));
    }

    private LoginResponse loginInternal(LoginRequest request, long tenantId) {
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
        List<UserRow> users = userMapper.findByUsername(tenantId, username).stream()
                .map(this::mapUser).toList();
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

        String device = request.device() == null || request.device().isBlank()
                ? "PC" : request.device().trim();
        ErpStpKit.TENANT.login(user.id(), device);
        String token = ErpStpKit.TENANT.getTokenValue();
        ErpStpKit.setTenantSessionAttrs(token, tenantId, storeId);

        TenantContext.CurrentUser permissionUser = new TenantContext.CurrentUser(
                tenantId, user.id(), user.realName(), storeId,
                roles(tenantId, user.id(), storeId), dataScope, "HUMAN", null,
                storeAccessService.permittedStores(tenantId, user.id(), dataScope), false);
        auditService.record("AUTH", "AUTH_LOGIN_SUCCESS", "AUTH", user.id(), username, null,
                "Login succeeded for user " + username + " at store " + storeId,
                "SUCCESS", "NORMAL", null, permissionUser);
        return new LoginResponse(token, (int) ErpStpKit.TENANT_ACTIVE_TIMEOUT);
    }

    public void logout(String token) {
        if (token == null || token.isBlank()) {
            return;
        }
        ErpStpKit.TENANT.logoutByTokenValue(token);
    }

    public void changePassword(TenantContext.CurrentUser current, ChangePasswordRequest request) {
        String oldPassword = request == null || request.oldPassword() == null ? "" : request.oldPassword();
        String newPassword = request == null || request.newPassword() == null ? "" : request.newPassword();
        if (oldPassword.isBlank() || newPassword.isBlank()) {
            throw BizException.badRequest("oldPassword and newPassword are required");
        }
        validateNewPassword(newPassword);
        UserRow user = requireActiveUser(current.tenantId(), current.userId());
        if (!encoder.matches(oldPassword, normalizeBcrypt(user.passwordHash()))) {
            throw BizException.badRequest("原密码不正确");
        }
        if (encoder.matches(newPassword, normalizeBcrypt(user.passwordHash()))) {
            throw BizException.badRequest("新密码不能与原密码相同");
        }
        LocalDateTime now = LocalDateTime.now();
        userMapper.updatePassword(current.tenantId(), current.userId(), encoder.encode(newPassword), now);
        userMapper.incrementTokenVersion(current.tenantId(), current.userId());
        ErpStpKit.TENANT.kickout(current.userId());
        auditService.record("AUTH", "AUTH_PASSWORD_CHANGE", "AUTH", current.userId(), null, null,
                "Password changed; all sessions revoked", "SUCCESS", "NORMAL", null);
    }

    private void validateNewPassword(String newPassword) {
        if (newPassword.length() < 8 || newPassword.length() > 64) {
            throw BizException.badRequest("New password length must be between 8 and 64");
        }
        if (!newPassword.matches(".*[A-Za-z].*") || !newPassword.matches(".*\\d.*")) {
            throw BizException.badRequest("New password must contain both letters and digits");
        }
    }

    public long revokeUserTokens(long tenantId, long userId) {
        return withTenantContext(tenantId, () -> {
            int updated = userMapper.incrementTokenVersion(tenantId, userId);
            if (updated == 0) {
                throw BizException.notFound("User not found");
            }
            ErpStpKit.TENANT.kickout(userId);
            Long version = userMapper.tokenVersion(tenantId, userId);
            return version == null ? 0L : version;
        });
    }

    public TenantContext.CurrentUser authenticate(String token) {
        SupportSessionResolver.SupportSession support = supportSessionResolver.resolve(token);
        if (support != null) {
            return withTenantContext(support.targetTenantId(),
                    () -> authenticateSupportSession(support));
        }
        Object loginId = token == null || token.isBlank()
                ? null : ErpStpKit.TENANT.getLoginIdByToken(token);
        if (loginId == null) {
            throw BizException.unauthorized("Session expired or invalid");
        }
        Long tenantId = ErpStpKit.getTenantId(token);
        Long storeId = ErpStpKit.getCurrentStoreId(token);
        if (tenantId == null || tenantId <= 0 || storeId == null) {
            throw BizException.unauthorized("Session expired or invalid");
        }
        long userId = Long.parseLong(String.valueOf(loginId));
        return withTenantContext(tenantId, () -> authenticateInternal(tenantId, userId, storeId, token));
    }

    private TenantContext.CurrentUser authenticateInternal(long tenantId, long userId, long currentStoreId,
                                                           String token) {
        UserRow user = requireActiveUser(tenantId, userId);
        if (!"ACTIVE".equals(user.status())) {
            throw BizException.forbidden("User is not active");
        }
        if (!tenantStatusPolicy.isUsable(tenantId)) {
            throw BizException.forbidden("Tenant is suspended or expired");
        }
        ErpStpKit.TENANT.updateLastActiveToNow(token);
        String dataScope = dataScope(user.tenantId(), user.id(), currentStoreId);
        List<Long> permittedStores = storeAccessService.permittedStores(
                user.tenantId(), user.id(), dataScope);
        return new TenantContext.CurrentUser(
                user.tenantId(), user.id(), user.realName(), currentStoreId,
                roles(user.tenantId(), user.id(), currentStoreId), dataScope, "HUMAN", null,
                permittedStores, false);
    }

    public Long extractTenantIdFromToken(String token) {
        try {
            return ErpStpKit.getTenantId(token);
        } catch (RuntimeException ex) {
            return null;
        }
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
                storeMapper.openStoreIds(support.targetTenantId()), false);
    }

    private UserRow requireActiveUser(long tenantId, long userId) {
        List<UserRow> users = userMapper.findAuthUser(tenantId, userId).stream()
                .map(this::mapUser).toList();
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
        Long storeId = storeMapper.firstOpenStoreId(tenantId);
        return storeId == null ? 0L : storeId;
    }

    public SessionUser sessionUser(TenantContext.CurrentUser current) {
        boolean impersonated = "IMPERSONATED".equals(current.actorType());
        String dataScope = impersonated ? current.dataScope()
                : dataScope(current.tenantId(), current.userId(), current.currentStoreId());
        List<Long> allowed = storeAccessService.permittedStores(
                current.tenantId(), current.userId(), dataScope);
        if (impersonated) {
            allowed = storeMapper.openStoreIds(current.tenantId());
        }
        String storeName = allowed.isEmpty() ? ""
                : storeMapper.storeName(current.tenantId(), current.currentStoreId());
        if (storeName == null) {
            storeName = "";
        }
        Map<Long, String> storeNames = new LinkedHashMap<>();
        for (Map<String, Object> row : storeMapper.listStores(current.tenantId())) {
            long id = ((Number) row.get("id")).longValue();
            if (allowed.contains(id)) {
                storeNames.put(id, String.valueOf(row.get("store_name")));
            }
        }
        TenantBrandingQuery.TenantBranding branding = tenantBrandingQuery.branding(current.tenantId());
        return new SessionUser(current.tenantId(), current.userId(), current.userName(),
                current.currentStoreId(), storeName, allowed, storeNames, current.roleCodes(),
                branding.tenantName(), branding.logoUrl(),
                branding.themeColor() != null && THEME_COLOR.matcher(branding.themeColor()).matches()
                        ? branding.themeColor() : null);
    }

    public TenantContext.CurrentUser switchStore(TenantContext.CurrentUser current, long storeId) {
        if ("IMPERSONATED".equals(current.actorType())) {
            Long count = storeMapper.countOpenStore(current.tenantId(), storeId);
            if (count == null || count == 0) {
                throw BizException.forbidden("Store is outside the current tenant");
            }
            List<Long> allowedStores = storeMapper.openStoreIds(current.tenantId());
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
                ? storeMapper.openStoreIds(current.tenantId())
                : storeAccessService.permittedStores(
                        current.tenantId(), current.userId(), current.dataScope());
        return new TenantContext.CurrentUser(current.tenantId(), current.userId(),
                current.userName(), 0L, current.roleCodes(), current.dataScope(),
                current.actorType(), current.delegatedByUserId(), stores, true);
    }

    public void updateSessionStore(String token, long storeId) {
        try {
            ErpStpKit.updateCurrentStoreId(token, storeId);
        } catch (IllegalStateException ex) {
            throw BizException.forbidden("Session is invalid");
        }
    }

    private String dataScope(long tenantId, long userId, Long currentStoreId) {
        List<String> scopes = roleMapper.dataScopes(tenantId, userId, currentStoreId);
        return scopes.isEmpty() ? "SELF" : scopes.getFirst();
    }

    private List<String> roles(long tenantId, long userId, long currentStoreId) {
        return roleMapper.roleCodesAtStore(tenantId, userId, currentStoreId);
    }

    private UserRow mapUser(Map<String, Object> row) {
        return new UserRow(
                ((Number) row.get("id")).longValue(),
                ((Number) row.get("tenant_id")).longValue(),
                String.valueOf(row.get("password_hash")),
                row.get("real_name") == null ? null : String.valueOf(row.get("real_name")),
                row.get("primary_store_id") == null ? 0L
                        : ((Number) row.get("primary_store_id")).longValue(),
                String.valueOf(row.get("status")),
                row.get("token_version") == null ? 0
                        : ((Number) row.get("token_version")).intValue());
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

    private <T> T withTenantContext(long tenantId, Supplier<T> action) {
        TenantContext.CurrentUser previous = TenantContext.peek();
        if (previous != null && previous.tenantId() == tenantId) {
            return action.get();
        }
        TenantContext.set(new TenantContext.CurrentUser(tenantId, 0L, "SYSTEM", 0L,
                List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
        try {
            return action.get();
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }

    private String normalizeBcrypt(String hash) {
        return hash.startsWith("$2y$") ? "$2a$" + hash.substring(4) : hash;
    }

    private record UserRow(long id, long tenantId, String passwordHash, String realName,
                           long primaryStoreId, String status, int tokenVersion) {
    }
}
