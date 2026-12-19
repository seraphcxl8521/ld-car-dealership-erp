package com.ld.cardealer.infra.platform;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Service
public class TenantStatusPolicy {

    public static final String ACTIVE = "ACTIVE";
    public static final String SUSPENDED = "SUSPENDED";
    public static final String EXPIRED = "EXPIRED";

    private final JdbcTemplate jdbcTemplate;

    public TenantStatusPolicy(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** Effective tenant status: persisted SUSPENDED wins; otherwise expiry is computed on read. */
    public String effectiveStatus(long tenantId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT status, expired_at FROM plt_tenant WHERE id = ?", tenantId);
        if (rows.isEmpty()) {
            return EXPIRED;
        }
        Map<String, Object> row = rows.getFirst();
        String status = row.get("status") == null ? "" : row.get("status").toString();
        if (SUSPENDED.equals(status)) {
            return SUSPENDED;
        }
        Object expiredAt = row.get("expired_at");
        if (expiredAt != null && toLocalDateTime(expiredAt).isBefore(LocalDateTime.now())) {
            return EXPIRED;
        }
        return status.isEmpty() ? EXPIRED : status;
    }

    public boolean isUsable(long tenantId) {
        return ACTIVE.equals(effectiveStatus(tenantId));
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
}
