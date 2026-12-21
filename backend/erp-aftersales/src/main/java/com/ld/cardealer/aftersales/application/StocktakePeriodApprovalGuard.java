package com.ld.cardealer.aftersales.application;

import com.ld.cardealer.approval.api.ApprovalGuard;
import com.ld.cardealer.finance.application.FinancePeriodGuard;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.YearMonth;

@Component
public class StocktakePeriodApprovalGuard implements ApprovalGuard {

    private final JdbcTemplate jdbcTemplate;
    private final FinancePeriodGuard financePeriodGuard;

    public StocktakePeriodApprovalGuard(JdbcTemplate jdbcTemplate, FinancePeriodGuard financePeriodGuard) {
        this.jdbcTemplate = jdbcTemplate;
        this.financePeriodGuard = financePeriodGuard;
    }

    @Override
    public String bizType() {
        return "AFTER_STOCKTAKE";
    }

    @Override
    public void beforeApprove(long tenantId, long storeId, String bizType, long bizId, long instanceId) {
        Long hasDiff = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM aft_part_stocktake_item
                WHERE tenant_id = ? AND stocktake_id = ? AND COALESCE(diff_qty, 0) <> 0
                """, Long.class, tenantId, bizId);
        if (hasDiff == null || hasDiff == 0) {
            return;
        }
        financePeriodGuard.requireOpen(storeId, YearMonth.now().toString());
    }
}
