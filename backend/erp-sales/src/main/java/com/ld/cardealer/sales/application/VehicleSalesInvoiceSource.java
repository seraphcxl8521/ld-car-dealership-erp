package com.ld.cardealer.sales.application;

import com.ld.cardealer.finance.application.InvoiceSource;
import com.ld.cardealer.master.api.CustomerFacade;
import com.ld.cardealer.sales.domain.SalesOrder;
import com.ld.cardealer.sales.infrastructure.SalesOrderMapper;
import org.springframework.stereotype.Component;

@Component
public class VehicleSalesInvoiceSource implements InvoiceSource {

    private final SalesOrderMapper salesOrderMapper;
    private final CustomerFacade customerFacade;

    public VehicleSalesInvoiceSource(SalesOrderMapper salesOrderMapper, CustomerFacade customerFacade) {
        this.salesOrderMapper = salesOrderMapper;
        this.customerFacade = customerFacade;
    }

    @Override
    public String bizType() {
        return "VEHICLE_SALES";
    }

    @Override
    public Long findStoreId(long tenantId, long bizId) {
        SalesOrder order = salesOrderMapper.selectById(bizId);
        if (order == null || !order.getTenantId().equals(tenantId)) {
            return null;
        }
        return order.getStoreId();
    }

    @Override
    public InvoiceSnapshot snapshot(long tenantId, long storeId, long bizId) {
        SalesOrder order = salesOrderMapper.selectById(bizId);
        if (order == null || !order.getTenantId().equals(tenantId) || !order.getStoreId().equals(storeId)) {
            return new InvoiceSnapshot(false, 0, null, null, null, "Sales order not found", null);
        }
        if (!"DELIVERED".equals(order.getStatus())) {
            return new InvoiceSnapshot(false, 0, null, null, order.getOrderNo(),
                    "Sales order must be DELIVERED before invoicing", order.getStoreId());
        }
        String buyerName = customerFacade.requireCustomer(order.getCustomerId()).getCustomerName();
        return new InvoiceSnapshot(true, order.getVehicleSalePriceCents(), buyerName, null,
                order.getOrderNo(), null, order.getStoreId());
    }
}
