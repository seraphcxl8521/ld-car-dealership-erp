package com.ld.cardealer.infra.event;

public record EmployeeResignedEvent(
        long tenantId,
        long employeeId,
        long userId,
        String employeeNo,
        String employeeName,
        String resignedAt
) {
}
