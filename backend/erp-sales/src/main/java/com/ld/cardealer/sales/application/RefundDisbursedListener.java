package com.ld.cardealer.sales.application;

import com.ld.cardealer.finance.api.RefundApprovedEvent;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.List;

@Component
public class RefundDisbursedListener {

    private final SalesOrderService salesOrderService;

    public RefundDisbursedListener(SalesOrderService salesOrderService) {
        this.salesOrderService = salesOrderService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRefundDisbursed(RefundApprovedEvent event) {
        if (!"VEHICLE_SALES".equals(event.bizType())) {
            return;
        }
        TenantContext.CurrentUser previous = TenantContext.peek();
        TenantContext.set(new TenantContext.CurrentUser(event.tenantId(), 0L, "SYSTEM",
                event.storeId(), List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
        try {
            salesOrderService.onRefundDisbursed(event);
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }
}
