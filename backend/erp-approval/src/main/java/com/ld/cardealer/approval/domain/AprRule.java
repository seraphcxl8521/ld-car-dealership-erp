package com.ld.cardealer.approval.domain;

import java.time.LocalDateTime;

public record AprRule(
        Long id,
        Long tenantId,
        Long storeId,
        String bizType,
        String ruleName,
        String conditionJson,
        String stepsJson,
        Integer priority,
        String status,
        LocalDateTime createdAt
) {
}
