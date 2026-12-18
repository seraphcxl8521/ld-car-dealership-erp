package com.ld.cardealer.sales.application;

import com.ld.cardealer.finance.api.ReceivablePaidEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
public class ReceivablePaidListener {

    private final SalesOrderService salesOrderService;

    public ReceivablePaidListener(SalesOrderService salesOrderService) {
        this.salesOrderService = salesOrderService;
    }

    @EventListener
    public void onPaid(ReceivablePaidEvent event) {
        salesOrderService.onReceivablePaid(event);
    }
}
