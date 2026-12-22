package com.ld.cardealer.approval.application;

import com.ld.cardealer.approval.infrastructure.AprInstanceMapper;
import com.ld.cardealer.infra.port.ApprovalSummaryQuery;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class ApprovalSummaryQueryAdapter implements ApprovalSummaryQuery {

    private final AprInstanceMapper instanceMapper;

    public ApprovalSummaryQueryAdapter(AprInstanceMapper instanceMapper) {
        this.instanceMapper = instanceMapper;
    }

    @Override
    public String summaryJson(long tenantId, long instanceId) {
        TenantContext.CurrentUser previous = TenantContext.peek();
        if (previous == null || previous.tenantId() != tenantId) {
            TenantContext.set(new TenantContext.CurrentUser(tenantId, 0L, "SYSTEM", 0L,
                    List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
        }
        try {
            return instanceMapper.findSummaryJson(tenantId, instanceId);
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }
}
