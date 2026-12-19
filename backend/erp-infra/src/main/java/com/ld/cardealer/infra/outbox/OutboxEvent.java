package com.ld.cardealer.infra.outbox;

public record OutboxEvent(long eventId, long tenantId, long storeId, String eventType,
                          String bizKey, String payloadJson) {
}
