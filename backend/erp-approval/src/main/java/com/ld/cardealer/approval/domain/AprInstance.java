package com.ld.cardealer.approval.domain;

import java.time.LocalDateTime;

public record AprInstance(
        Long id,
        Long tenantId,
        Long storeId,
        String bizType,
        Long bizId,
        String bizNo,
        Long ruleId,
        Long applicantId,
        String title,
        String summaryJson,
        Integer currentStep,
        Integer totalSteps,
        String status,
        String cancelReason,
        Long cancelledBy,
        LocalDateTime finishedAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
