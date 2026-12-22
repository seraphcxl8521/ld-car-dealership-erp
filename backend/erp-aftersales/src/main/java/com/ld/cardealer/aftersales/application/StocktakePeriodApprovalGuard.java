package com.ld.cardealer.aftersales.application;

import com.ld.cardealer.approval.api.ApprovalGuard;
import com.ld.cardealer.finance.application.FinancePeriodGuard;
import com.ld.cardealer.aftersales.infrastructure.AftersalesQueryMapper;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Component;

import java.time.YearMonth;
import java.util.List;
import java.util.function.Supplier;

@Component
public class StocktakePeriodApprovalGuard implements ApprovalGuard {

    private final AftersalesQueryMapper queryMapper;
    private final FinancePeriodGuard financePeriodGuard;

    public StocktakePeriodApprovalGuard(AftersalesQueryMapper queryMapper,
                                        FinancePeriodGuard financePeriodGuard) {
        this.queryMapper = queryMapper;
        this.financePeriodGuard = financePeriodGuard;
    }

    @Override
    public String bizType() {
        return "AFTER_STOCKTAKE";
    }

    @Override
    public void beforeApprove(long tenantId, long storeId, String bizType, long bizId, long instanceId) {
        TenantContext.CurrentUser previous = TenantContext.peek();
        TenantContext.set(new TenantContext.CurrentUser(tenantId, 0L, "SYSTEM", storeId,
                List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
        Long hasDiff;
        try {
            hasDiff = queryMapper.countStocktakeDiffs(tenantId, bizId);
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
        if (hasDiff == null || hasDiff == 0) {
            return;
        }
        financePeriodGuard.requireOpen(storeId, YearMonth.now().toString());
    }
}
