package com.ld.cardealer.finance.application;

import com.ld.cardealer.infra.payment.PendingPaymentPolicy;
import com.ld.cardealer.finance.infrastructure.FinanceQueryMapper;
import org.springframework.stereotype.Service;

@Service
public class FinancePendingPaymentPolicy implements PendingPaymentPolicy {

    private final FinanceQueryMapper queryMapper;

    public FinancePendingPaymentPolicy(FinanceQueryMapper queryMapper) {
        this.queryMapper = queryMapper;
    }

    @Override
    public boolean hasPendingPayment(long tenantId, long storeId, String bizType, long bizId) {
        Long count = queryMapper.countPendingPayment(tenantId, storeId, bizType, bizId);
        return count != null && count > 0;
    }
}
