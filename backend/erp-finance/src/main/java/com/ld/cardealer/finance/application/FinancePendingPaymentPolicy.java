package com.ld.cardealer.finance.application;

import com.ld.cardealer.infra.payment.PendingPaymentPolicy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class FinancePendingPaymentPolicy implements PendingPaymentPolicy {

    private final JdbcTemplate jdbcTemplate;

    public FinancePendingPaymentPolicy(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public boolean hasPendingPayment(long tenantId, long storeId, String bizType, long bizId) {
        Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM fin_payment_order
                WHERE tenant_id = ? AND store_id = ? AND biz_type = ? AND biz_id = ?
                  AND status IN ('PAYING', 'PENDING_CASHIER_CONFIRM')
                """, Long.class, tenantId, storeId, bizType, bizId);
        return count != null && count > 0;
    }
}
