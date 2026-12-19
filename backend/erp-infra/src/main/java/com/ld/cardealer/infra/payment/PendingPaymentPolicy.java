package com.ld.cardealer.infra.payment;

public interface PendingPaymentPolicy {

    boolean hasPendingPayment(long tenantId, long storeId, String bizType, long bizId);
}
