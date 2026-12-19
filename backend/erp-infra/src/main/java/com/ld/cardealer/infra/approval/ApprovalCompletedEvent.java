package com.ld.cardealer.infra.approval;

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
