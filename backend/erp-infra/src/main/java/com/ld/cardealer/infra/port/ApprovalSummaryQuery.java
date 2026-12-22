package com.ld.cardealer.infra.port;

public interface ApprovalSummaryQuery {

    String summaryJson(long tenantId, long instanceId);
}
