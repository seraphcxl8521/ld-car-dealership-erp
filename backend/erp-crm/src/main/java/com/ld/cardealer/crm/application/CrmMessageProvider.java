package com.ld.cardealer.crm.application;

public interface CrmMessageProvider {

    record MessageCommand(long tenantId, long storeId, long customerId, String channel,
                          String templateCode, String contentSummary, long touchLogId) {
    }

    record SendResult(String status, String extMsgId, String failReason) {
    }

    SendResult send(MessageCommand command);
}
