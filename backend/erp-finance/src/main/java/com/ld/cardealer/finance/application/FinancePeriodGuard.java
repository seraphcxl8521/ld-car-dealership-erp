package com.ld.cardealer.finance.application;

import com.ld.cardealer.infra.period.PeriodGuard;
import org.springframework.stereotype.Service;

@Service
public class FinancePeriodGuard {

    @PeriodGuard(storeId = "#storeId", accountingPeriod = "#period")
    public void requireOpen(long storeId, String period) {
    }
}
