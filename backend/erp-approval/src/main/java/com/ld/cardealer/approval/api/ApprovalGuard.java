package com.ld.cardealer.approval.api;

public interface ApprovalGuard {

    String bizType();

    void beforeApprove(long tenantId, long storeId, String bizType, long bizId, long instanceId);
}
