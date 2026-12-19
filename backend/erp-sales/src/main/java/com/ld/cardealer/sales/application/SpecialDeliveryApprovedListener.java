package com.ld.cardealer.sales.application;

import com.ld.cardealer.approval.api.ApprovalCompletedEvent;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.List;

@Component
public class SpecialDeliveryApprovedListener {

    private final SalesOrderService salesOrderService;

    public SpecialDeliveryApprovedListener(SalesOrderService salesOrderService) {
        this.salesOrderService = salesOrderService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onApproved(ApprovalCompletedEvent event) {
        if (!"SPECIAL_DELIVERY".equals(event.bizType()) || !event.approved()) {
            return;
        }
        TenantContext.CurrentUser previous = TenantContext.peek();
        TenantContext.set(new TenantContext.CurrentUser(
                event.tenantId(), 0L, "SYSTEM", event.storeId(),
                List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
        try {
            salesOrderService.onSpecialDeliveryApproved(event);
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }
}
