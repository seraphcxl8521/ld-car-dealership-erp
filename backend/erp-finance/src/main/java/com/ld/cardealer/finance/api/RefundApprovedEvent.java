package com.ld.cardealer.finance.api;

public record RefundApprovedEvent(
        long tenantId,
        long storeId,
        String bizType,
        long bizId,
        long refundOrderId
) {
}
