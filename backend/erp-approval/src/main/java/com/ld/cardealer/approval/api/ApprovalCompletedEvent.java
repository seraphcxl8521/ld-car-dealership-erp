package com.ld.cardealer.approval.api;

public record ApprovalCompletedEvent(
        long tenantId,
        long storeId,
        String bizType,
        long bizId,
        long instanceId,
        String bizNo,
        boolean approved
) {
}
