package com.ld.cardealer.aftersales.application;

import com.ld.cardealer.approval.api.ApprovalGuard;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.finance.api.InvoiceFacade;
import com.ld.cardealer.aftersales.infrastructure.AftersalesQueryMapper;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.function.Supplier;

@Component
public class ReversalInvoiceApprovalGuard implements ApprovalGuard {

    private final AftersalesQueryMapper queryMapper;
    private final InvoiceFacade invoiceFacade;

    public ReversalInvoiceApprovalGuard(AftersalesQueryMapper queryMapper, InvoiceFacade invoiceFacade) {
        this.queryMapper = queryMapper;
        this.invoiceFacade = invoiceFacade;
    }

    @Override
    public String bizType() {
        return "AFTER_REVERSAL";
    }

    @Override
    public void beforeApprove(long tenantId, long storeId, String bizType, long bizId, long instanceId) {
        Map<String, Object> row = withTenantContext(tenantId, 0L, () ->
                queryMapper.findReversal(tenantId, bizId));
        if (row == null) {
            throw BizException.notFound("Reversal record not found");
        }
        long woId = ((Number) row.get("wo_id")).longValue();
        invoiceFacade.assertNoIssuedInvoice(tenantId, storeId, "WORK_ORDER", woId);
    }

    private <T> T withTenantContext(long tenantId, long storeId, Supplier<T> action) {
        TenantContext.CurrentUser previous = TenantContext.peek();
        TenantContext.set(new TenantContext.CurrentUser(tenantId, 0L, "SYSTEM", storeId,
                java.util.List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
        try {
            return action.get();
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }
}
