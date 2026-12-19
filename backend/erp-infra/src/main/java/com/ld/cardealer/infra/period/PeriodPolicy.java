package com.ld.cardealer.infra.period;

public interface PeriodPolicy {

    enum PeriodState {
        OPEN,
        CLOSED,
        REOPENED
    }

    PeriodState inspect(long storeId, String accountingPeriod);

    void recordAudit(long storeId, String accountingPeriod, String action);
}
