package com.ld.cardealer.aftersales.application;

import com.ld.cardealer.approval.api.ApprovalGuard;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.finance.api.InvoiceFacade;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class ReversalInvoiceApprovalGuard implements ApprovalGuard {

    private final JdbcTemplate jdbcTemplate;
    private final InvoiceFacade invoiceFacade;

    public ReversalInvoiceApprovalGuard(JdbcTemplate jdbcTemplate, InvoiceFacade invoiceFacade) {
        this.jdbcTemplate = jdbcTemplate;
        this.invoiceFacade = invoiceFacade;
    }

    @Override
    public String bizType() {
        return "AFTER_REVERSAL";
    }

    @Override
    public void beforeApprove(long tenantId, long storeId, String bizType, long bizId, long instanceId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT wo_id FROM aft_work_order_reversal
                WHERE tenant_id = ? AND id = ?
                """, tenantId, bizId);
        if (rows.isEmpty()) {
            throw BizException.notFound("Reversal record not found");
        }
        long woId = ((Number) rows.getFirst().get("wo_id")).longValue();
        invoiceFacade.assertNoIssuedInvoice(tenantId, storeId, "WORK_ORDER", woId);
    }
}
