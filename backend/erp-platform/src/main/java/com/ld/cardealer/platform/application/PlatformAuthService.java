package com.ld.cardealer.platform.application;

import com.ld.cardealer.common.BizException;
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

    private final JdbcTemplate jdbcTemplate;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final SecureRandom random = new SecureRandom();

    public PlatformAuthService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public String login(LoginRequest request) {
        if (request.username() == null || request.username().isBlank()
                || request.password() == null || request.password().isBlank()) {
            throw BizException.badRequest("username and password are required");
        }
        List<PlatformUserRow> users = jdbcTemplate.query("""
                        SELECT id, username, password_hash, real_name, status
                        FROM plt_platform_user WHERE username = ?
                        """,
                (rs, rowNum) -> mapUser(rs), request.username().trim());
        if (users.isEmpty()) {
            throw BizException.badRequest("Invalid platform username or password");
        }
        PlatformUserRow user = users.getFirst();
        if (!"ACTIVE".equals(user.status())
                || !encoder.matches(request.password(), normalizeBcrypt(user.passwordHash()))) {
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
        return token;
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
