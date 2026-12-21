package com.ld.cardealer.hr.application;

import com.ld.cardealer.approval.api.ApprovalCompletedEvent;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.List;

@Component
public class HrPerformanceApprovalListener {

    private final HrPerformanceService performanceService;

    public HrPerformanceApprovalListener(HrPerformanceService performanceService) {
        this.performanceService = performanceService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onApprovalCompleted(ApprovalCompletedEvent event) {
        if (!"HR_PERFORMANCE".equals(event.bizType())) {
            return;
        }
        TenantContext.CurrentUser previous = TenantContext.peek();
        TenantContext.set(new TenantContext.CurrentUser(
                event.tenantId(), 0L, "SYSTEM", event.storeId(),
                List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
        try {
            performanceService.onApprovalCompleted(event.tenantId(), event.bizId(), event.approved());
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }
}
