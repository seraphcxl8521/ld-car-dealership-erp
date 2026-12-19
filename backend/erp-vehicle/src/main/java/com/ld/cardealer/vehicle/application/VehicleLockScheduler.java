package com.ld.cardealer.vehicle.application;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Map;

@Component
public class VehicleLockScheduler {

    private final JdbcTemplate jdbcTemplate;

    public VehicleLockScheduler(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Scheduled(fixedDelayString = "${demo.lock-scan-delay-ms:60000}")
    public void releaseExpiredLocks() {
        var expired = jdbcTemplate.queryForList("""
                SELECT id, tenant_id, store_id, vin, version
                FROM veh_vehicle_unit
                WHERE status = 'SALES_LOCKED' AND lock_expire_at < ?
                """, Map.class, LocalDateTime.now());
        for (Map<?, ?> row : expired) {
            long vehicleId = ((Number) row.get("id")).longValue();
            long tenantId = ((Number) row.get("tenant_id")).longValue();
            long storeId = ((Number) row.get("store_id")).longValue();
            int version = ((Number) row.get("version")).intValue();
            int updated = jdbcTemplate.update("""
                    UPDATE veh_vehicle_unit
                    SET status = 'IN_STOCK', locked_biz_type = NULL, locked_biz_id = NULL,
                        lock_expire_at = NULL, version = version + 1
                    WHERE tenant_id = ? AND id = ? AND version = ? AND status = 'SALES_LOCKED'
                    """, tenantId, vehicleId, version);
            if (updated > 0) {
                jdbcTemplate.update("""
                                INSERT INTO veh_vehicle_txn
                                (id, tenant_id, store_id, vehicle_unit_id, vin, txn_type, from_status, to_status,
                                 biz_type, biz_id, remark, created_at)
                                VALUES (?, ?, ?, ?, ?, 'UNLOCK', 'SALES_LOCKED', 'IN_STOCK',
                                        'SALES_ORDER', NULL, 'Lock expired and released', ?)
                                """,
                        com.baomidou.mybatisplus.core.toolkit.IdWorker.getId(), tenantId, storeId,
                        vehicleId, String.valueOf(row.get("vin")), LocalDateTime.now());
            }
        }
    }
}
