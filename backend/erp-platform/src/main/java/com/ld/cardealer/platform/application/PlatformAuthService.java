package com.ld.cardealer.platform.application;

import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.audit.AuditSanitizer;
import com.ld.cardealer.infra.platform.PlatformContext;
import com.ld.cardealer.infra.platform.PlatformSessionResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;

@Service
public class PlatformAuthService implements PlatformSessionResolver {

    public record LoginRequest(String username, String password) {
    }

    public record PlatformSessionUser(long platformUserId, String username, String realName) {
    }

    public record ChangePasswordRequest(String oldPassword, String newPassword) {
    }

    private final JdbcTemplate jdbcTemplate;
    private final PlatformAuditService auditService;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final SecureRandom random = new SecureRandom();

    public PlatformAuthService(JdbcTemplate jdbcTemplate, PlatformAuditService auditService) {
        this.jdbcTemplate = jdbcTemplate;
        this.auditService = auditService;
    }

    public String login(LoginRequest request) {
        if (request.username() == null || request.username().isBlank()
                || request.password() == null || request.password().isBlank()) {
            recordLoginFailure(request.username(), "Username or password missing");
            throw BizException.badRequest("username and password are required");
        }
        String username = request.username().trim();
        List<PlatformUserRow> users = jdbcTemplate.query("""
                        SELECT id, username, password_hash, real_name, status
                        FROM plt_platform_user WHERE username = ?
                        """,
                (rs, rowNum) -> mapUser(rs), username);
        if (users.isEmpty()) {
            recordLoginFailure(username, "Unknown platform username");
            throw BizException.badRequest("Invalid platform username or password");
        }
        PlatformUserRow user = users.getFirst();
        if (!"ACTIVE".equals(user.status())
                || !encoder.matches(request.password(), normalizeBcrypt(user.passwordHash()))) {
            recordLoginFailure(username, "Invalid credential or inactive account");
            throw BizException.badRequest("Invalid platform username or password");
        }
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        LocalDateTime now = LocalDateTime.now();
        jdbcTemplate.update("""
                        INSERT INTO plt_platform_session (token, platform_user_id, expires_at, created_at)
                        VALUES (?, ?, ?, ?)
                        """,
                token, user.id(), now.plusHours(12), now);
        jdbcTemplate.update("""
                        INSERT INTO plt_audit_log
                        (id, platform_user_id, platform_user_name, action, target_tenant_id,
                         target_type, target_id, summary, result, created_at, updated_at)
                        VALUES (?, ?, ?, 'PLATFORM_LOGIN_SUCCESS', NULL, 'PLATFORM_USER', ?,
                                ?, 'SUCCESS', ?, ?)
                        """,
                com.baomidou.mybatisplus.core.toolkit.IdWorker.getId(), user.id(), user.realName(),
                user.id(), "Platform user " + user.username() + " logged in successfully", now, now);
        return token;
    }

    private void recordLoginFailure(String username, String reason) {
        String safeName = AuditSanitizer.sanitizeSummary(
                username == null || username.isBlank() ? "UNKNOWN" : username.trim());
        LocalDateTime now = LocalDateTime.now();
        jdbcTemplate.update("""
                        INSERT INTO plt_audit_log
                        (id, platform_user_id, platform_user_name, action, target_tenant_id,
                         target_type, target_id, summary, result, created_at, updated_at)
                        VALUES (?, NULL, ?, 'PLATFORM_LOGIN_FAILED', NULL, 'PLATFORM_USER', NULL,
                                ?, 'FAIL', ?, ?)
                        """,
                com.baomidou.mybatisplus.core.toolkit.IdWorker.getId(), safeName,
                "Platform login failed for " + safeName + ": " + reason, now, now);
    }

    @Override
    public PlatformContext.PlatformUser resolve(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT s.expires_at, u.id, u.username, u.real_name, u.status
                FROM plt_platform_session s
                JOIN plt_platform_user u ON u.id = s.platform_user_id
                WHERE s.token = ?
                """, token);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> row = rows.getFirst();
        Object expires = row.get("expires_at");
        LocalDateTime expiresAt = expires instanceof java.sql.Timestamp ts
                ? ts.toLocalDateTime() : LocalDateTime.parse(expires.toString().replace(' ', 'T'));
        if (expiresAt.isBefore(LocalDateTime.now()) || !"ACTIVE".equals(String.valueOf(row.get("status")))) {
            return null;
        }
        return new PlatformContext.PlatformUser(
                ((Number) row.get("id")).longValue(),
                String.valueOf(row.get("username")),
                String.valueOf(row.get("real_name")));
    }

    public PlatformSessionUser me() {
        PlatformContext.PlatformUser user = PlatformContext.require();
        return new PlatformSessionUser(user.platformUserId(), user.username(), user.realName());
    }

    public void changePassword(ChangePasswordRequest request) {
        PlatformContext.PlatformUser current = PlatformContext.require();
        String oldPassword = request == null || request.oldPassword() == null ? "" : request.oldPassword();
        String newPassword = request == null || request.newPassword() == null ? "" : request.newPassword();
        if (oldPassword.isBlank() || newPassword.isBlank()) {
            throw BizException.badRequest("oldPassword and newPassword are required");
        }
        validateNewPassword(newPassword);
        List<PlatformUserRow> users = jdbcTemplate.query("""
                        SELECT id, username, password_hash, real_name, status
                        FROM plt_platform_user WHERE id = ?
                        """,
                (rs, rowNum) -> mapUser(rs), current.platformUserId());
        if (users.isEmpty()) {
            throw BizException.notFound("Platform user not found");
        }
        PlatformUserRow user = users.getFirst();
        if (!encoder.matches(oldPassword, normalizeBcrypt(user.passwordHash()))) {
            throw BizException.badRequest("原密码不正确");
        }
        if (encoder.matches(newPassword, normalizeBcrypt(user.passwordHash()))) {
            throw BizException.badRequest("新密码不能与原密码相同");
        }
        LocalDateTime now = LocalDateTime.now();
        jdbcTemplate.update("""
                        UPDATE plt_platform_user SET password_hash = ?, updated_at = ? WHERE id = ?
                        """,
                encoder.encode(newPassword), now, user.id());
        jdbcTemplate.update("""
                        UPDATE plt_platform_session SET expires_at = ? WHERE platform_user_id = ?
                        """,
                now.minusSeconds(1), user.id());
        jdbcTemplate.update("""
                        INSERT INTO plt_audit_log
                        (id, platform_user_id, platform_user_name, action, target_tenant_id,
                         target_type, target_id, summary, result, created_at, updated_at)
                        VALUES (?, ?, ?, 'PLATFORM_PASSWORD_CHANGE', NULL, 'PLATFORM_USER', ?,
                                ?, 'SUCCESS', ?, ?)
                        """,
                com.baomidou.mybatisplus.core.toolkit.IdWorker.getId(), user.id(), user.realName(),
                user.id(), "Platform user " + user.username() + " changed password", now, now);
    }

    private void validateNewPassword(String newPassword) {
        if (newPassword.length() < 8 || newPassword.length() > 64) {
            throw BizException.badRequest("New password length must be between 8 and 64");
        }
        if (!newPassword.matches(".*[A-Za-z].*") || !newPassword.matches(".*\\d.*")) {
            throw BizException.badRequest("New password must contain both letters and digits");
        }
    }

    private PlatformUserRow mapUser(ResultSet rs) throws SQLException {
        return new PlatformUserRow(rs.getLong("id"), rs.getString("username"),
                rs.getString("password_hash"), rs.getString("real_name"), rs.getString("status"));
    }

    private String normalizeBcrypt(String hash) {
        return hash.startsWith("$2y$") ? "$2a$" + hash.substring(4) : hash;
    }

    private record PlatformUserRow(long id, String username, String passwordHash,
                                   String realName, String status) {
    }
}
