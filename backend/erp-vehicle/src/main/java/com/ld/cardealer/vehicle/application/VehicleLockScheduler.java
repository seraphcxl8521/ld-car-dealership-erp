package com.ld.cardealer.vehicle.application;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Map;

@Component
public class VehicleLockScheduler {

    private static final long DEMO_TENANT_ID = 1001L;

    private final JdbcTemplate jdbcTemplate;

    public VehicleLockScheduler(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Scheduled(fixedDelayString = "${demo.lock-scan-delay-ms:60000}")
    public void releaseExpiredLocks() {
        // Explicit tenant_id keeps scheduled jobs outside request-scoped MyBatis interception.
        var expired = jdbcTemplate.queryForList("""
                SELECT id, version
                FROM veh_vehicle_unit
                WHERE tenant_id = ? AND status = 'SALES_LOCKED' AND lock_expire_at < ?
                """, Map.class, DEMO_TENANT_ID, LocalDateTime.now());
        for (Map<?, ?> row : expired) {
            long vehicleId = ((Number) row.get("id")).longValue();
            int version = ((Number) row.get("version")).intValue();
            jdbcTemplate.update("""
                    UPDATE veh_vehicle_unit
                    SET status = 'IN_STOCK', locked_biz_type = NULL, locked_biz_id = NULL,
                        lock_expire_at = NULL, version = version + 1
                    WHERE tenant_id = ? AND id = ? AND version = ? AND status = 'SALES_LOCKED'
                    """, DEMO_TENANT_ID, vehicleId, version);
        }
    }
}
