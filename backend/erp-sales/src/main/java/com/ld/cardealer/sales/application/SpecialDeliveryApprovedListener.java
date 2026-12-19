package com.ld.cardealer.sales.application;

import com.ld.cardealer.infra.approval.ApprovalCompletedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
public class SpecialDeliveryApprovedListener {

    private final SalesOrderService salesOrderService;

    public SpecialDeliveryApprovedListener(SalesOrderService salesOrderService) {
        this.salesOrderService = salesOrderService;
    }

    @EventListener
    public void onApproved(ApprovalCompletedEvent event) {
        if (!"SPECIAL_DELIVERY".equals(event.bizType()) || !event.approved()) {
            return;
        }
        salesOrderService.onSpecialDeliveryApproved(event);
    }
}
