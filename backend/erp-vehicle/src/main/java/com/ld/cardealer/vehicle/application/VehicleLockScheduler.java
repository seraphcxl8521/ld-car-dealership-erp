package com.ld.cardealer.vehicle.application;

import com.ld.cardealer.infra.event.VehicleLockExpiredEvent;
import com.ld.cardealer.infra.payment.PendingPaymentPolicy;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Component
public class VehicleLockScheduler {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectProvider<PendingPaymentPolicy> pendingPaymentPolicyProvider;
    private final ApplicationEventPublisher eventPublisher;

    public VehicleLockScheduler(JdbcTemplate jdbcTemplate,
                                ObjectProvider<PendingPaymentPolicy> pendingPaymentPolicyProvider,
                                ApplicationEventPublisher eventPublisher) {
        this.jdbcTemplate = jdbcTemplate;
        this.pendingPaymentPolicyProvider = pendingPaymentPolicyProvider;
        this.eventPublisher = eventPublisher;
    }

    @Scheduled(fixedDelayString = "${demo.lock-scan-delay-ms:60000}")
    public void releaseExpiredLocks() {
        List<Map<String, Object>> expired = jdbcTemplate.queryForList("""
                SELECT id, tenant_id, store_id, vin, version, locked_biz_type, locked_biz_id
                FROM veh_vehicle_unit
                WHERE status = 'SALES_LOCKED' AND lock_expire_at < ?
                """, LocalDateTime.now());
        for (Map<String, Object> row : expired) {
            long vehicleId = ((Number) row.get("id")).longValue();
            long tenantId = ((Number) row.get("tenant_id")).longValue();
            long storeId = ((Number) row.get("store_id")).longValue();
            int version = ((Number) row.get("version")).intValue();
            String lockedBizType = row.get("locked_biz_type") == null
                    ? null : String.valueOf(row.get("locked_biz_type"));
            Long lockedOrderId = row.get("locked_biz_id") == null
                    ? null : ((Number) row.get("locked_biz_id")).longValue();
            if (!"SALES_ORDER".equals(lockedBizType) || lockedOrderId == null) {
                continue;
            }
            PendingPaymentPolicy pendingPolicy = pendingPaymentPolicyProvider.getIfAvailable();
            if (pendingPolicy != null
                    && pendingPolicy.hasPendingPayment(tenantId, storeId, "VEHICLE_SALES", lockedOrderId)) {
                continue;
            }
            int updated = jdbcTemplate.update("""
                    UPDATE veh_vehicle_unit
                    SET status = 'IN_STOCK', locked_biz_type = NULL, locked_biz_id = NULL,
                        lock_expire_at = NULL, version = version + 1
                    WHERE tenant_id = ? AND id = ? AND version = ? AND status = 'SALES_LOCKED'
                      AND locked_biz_type = 'SALES_ORDER' AND locked_biz_id = ?
                    """, tenantId, vehicleId, version, lockedOrderId);
            if (updated > 0) {
                jdbcTemplate.update("""
                                INSERT INTO veh_vehicle_txn
                                (id, tenant_id, store_id, vehicle_unit_id, vin, txn_type, from_status, to_status,
                                 biz_type, biz_id, remark, created_at)
                                VALUES (?, ?, ?, ?, ?, 'UNLOCK', 'SALES_LOCKED', 'IN_STOCK',
                                        'SALES_ORDER', ?, 'Lock expired and released', ?)
                                """,
                        com.baomidou.mybatisplus.core.toolkit.IdWorker.getId(), tenantId, storeId,
                        vehicleId, String.valueOf(row.get("vin")), lockedOrderId, LocalDateTime.now());
                eventPublisher.publishEvent(new VehicleLockExpiredEvent(
                        tenantId, storeId, vehicleId, lockedOrderId, String.valueOf(row.get("vin"))));
            }
        }
    }
}
