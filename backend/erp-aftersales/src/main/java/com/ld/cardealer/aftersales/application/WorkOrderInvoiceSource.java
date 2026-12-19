package com.ld.cardealer.aftersales.application;

import com.ld.cardealer.aftersales.domain.AftWorkOrder;
import com.ld.cardealer.aftersales.infrastructure.AftWorkOrderMapper;
import com.ld.cardealer.finance.application.InvoiceSource;
import com.ld.cardealer.master.api.CustomerFacade;
import org.springframework.stereotype.Component;

@Component
public class WorkOrderInvoiceSource implements InvoiceSource {

    private final AftWorkOrderMapper workOrderMapper;
    private final CustomerFacade customerFacade;

    public WorkOrderInvoiceSource(AftWorkOrderMapper workOrderMapper, CustomerFacade customerFacade) {
        this.workOrderMapper = workOrderMapper;
        this.customerFacade = customerFacade;
    }

    @Override
    public String bizType() {
        return "WORK_ORDER";
    }

    @Override
    public Long findStoreId(long tenantId, long bizId) {
        AftWorkOrder workOrder = workOrderMapper.selectById(bizId);
        if (workOrder == null || !workOrder.getTenantId().equals(tenantId)) {
            return null;
        }
        return workOrder.getStoreId();
    }

    @Override
    public InvoiceSnapshot snapshot(long tenantId, long storeId, long bizId) {
        AftWorkOrder workOrder = workOrderMapper.selectById(bizId);
        if (workOrder == null || !workOrder.getTenantId().equals(tenantId)
                || !workOrder.getStoreId().equals(storeId)) {
            return new InvoiceSnapshot(false, 0, null, null, null, "Work order not found", null);
        }
        if (!"SETTLED".equals(workOrder.getStatus()) && !"CLOSED".equals(workOrder.getStatus())) {
            return new InvoiceSnapshot(false, 0, null, null, workOrder.getWoNo(),
                    "Work order must be SETTLED or CLOSED before invoicing", workOrder.getStoreId());
        }
        String buyerName = customerFacade.requireCustomer(workOrder.getCustomerId()).getCustomerName();
        return new InvoiceSnapshot(true, workOrder.getReceivableTotalCents(), buyerName, null,
                workOrder.getWoNo(), null, workOrder.getStoreId());
    }
}
