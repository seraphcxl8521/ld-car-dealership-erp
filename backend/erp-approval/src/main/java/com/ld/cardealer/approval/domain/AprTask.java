package com.ld.cardealer.approval.domain;

import java.time.LocalDateTime;

public record AprTask(
        Long id,
        Long tenantId,
        Long storeId,
        Long instanceId,
        Integer stepNo,
        Long assigneeRoleId,
        Long assigneeUserId,
        String action,
        String comment,
        LocalDateTime actedAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
