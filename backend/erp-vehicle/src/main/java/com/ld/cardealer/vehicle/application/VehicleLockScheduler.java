package com.ld.cardealer.vehicle.application;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.infra.event.VehicleLockExpiredEvent;
import com.ld.cardealer.infra.payment.PendingPaymentPolicy;
import com.ld.cardealer.infra.port.ActiveTenantQuery;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.vehicle.infrastructure.VehicleMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Component
public class VehicleLockScheduler {

    private final VehicleMapper vehicleMapper;
    private final ActiveTenantQuery activeTenantQuery;
    private final ObjectProvider<PendingPaymentPolicy> pendingPaymentPolicyProvider;
    private final ApplicationEventPublisher eventPublisher;

    public VehicleLockScheduler(VehicleMapper vehicleMapper, ActiveTenantQuery activeTenantQuery,
                                ObjectProvider<PendingPaymentPolicy> pendingPaymentPolicyProvider,
                                ApplicationEventPublisher eventPublisher) {
        this.vehicleMapper = vehicleMapper;
        this.activeTenantQuery = activeTenantQuery;
        this.pendingPaymentPolicyProvider = pendingPaymentPolicyProvider;
        this.eventPublisher = eventPublisher;
    }

    @Scheduled(fixedDelayString = "${demo.lock-scan-delay-ms:60000}")
    @SchedulerLock(name = "erp:vehicle:lock-scan", lockAtMostFor = "PT5M", lockAtLeastFor = "PT5S")
    public void releaseExpiredLocks() {
        TenantContext.CurrentUser previous = TenantContext.peek();
        try {
            for (Long tenantId : activeTenantQuery.activeTenantIds()) {
                TenantContext.set(new TenantContext.CurrentUser(tenantId, 0L, "SYSTEM", 0L,
                        List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
                releaseExpiredLocksForTenant(tenantId);
            }
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }

    private void releaseExpiredLocksForTenant(long tenantId) {
        List<Map<String, Object>> expired = vehicleMapper.findExpiredSalesLocks(
                tenantId, LocalDateTime.now());
        for (Map<String, Object> row : expired) {
            long vehicleId = ((Number) row.get("id")).longValue();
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
            int updated = vehicleMapper.releaseExpiredSalesLock(
                    tenantId, vehicleId, version, lockedOrderId);
            if (updated > 0) {
                vehicleMapper.insertTxn(IdWorker.getId(), tenantId, storeId, vehicleId,
                        String.valueOf(row.get("vin")), "UNLOCK", "SALES_LOCKED", "IN_STOCK",
                        "SALES_ORDER", lockedOrderId, "Lock expired and released",
                        LocalDateTime.now());
                eventPublisher.publishEvent(new VehicleLockExpiredEvent(
                        tenantId, storeId, vehicleId, lockedOrderId, String.valueOf(row.get("vin"))));
            }
        }
    }
}
