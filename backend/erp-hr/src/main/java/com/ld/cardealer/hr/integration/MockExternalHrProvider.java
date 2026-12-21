package com.ld.cardealer.hr.integration;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Component
public class MockExternalHrProvider implements ExternalHrProvider {

    @Override
    public String providerType() {
        return "MOCK";
    }

    @Override
    public List<ExternalDepartment> fetchDepartments(long tenantId, String corpId, String appKey,
                                                     String appSecretPlain) {
        return List.of();
    }

    @Override
    public List<ExternalEmployee> fetchEmployees(long tenantId, String corpId, String appKey,
                                                 String appSecretPlain) {
        return List.of();
    }

    @Override
    public List<ExternalAttendance> fetchAttendance(long tenantId, String corpId, String appKey,
                                                    String appSecretPlain, LocalDate startDate,
                                                    LocalDate endDate, List<String> extUserIds) {
        List<ExternalAttendance> rows = new ArrayList<>();
        LocalDate cursor = startDate;
        while (!cursor.isAfter(endDate)) {
            rows.add(attendanceRow(cursor, false));
            cursor = cursor.plusDays(1);
        }
        return rows;
    }

    public List<ExternalAttendance> mockRange(LocalDate startDate, LocalDate endDate, boolean rawStatus) {
        List<ExternalAttendance> rows = new ArrayList<>();
        LocalDate cursor = startDate;
        while (!cursor.isAfter(endDate)) {
            rows.add(attendanceRow(cursor, rawStatus));
            cursor = cursor.plusDays(1);
        }
        return rows;
    }

    private ExternalAttendance attendanceRow(LocalDate date, boolean rawStatus) {
        String status;
        int lateMinutes = 0;
        BigDecimal workDayValue = BigDecimal.ONE;
        if (date.getDayOfWeek().getValue() == 7) {
            status = "REST";
            workDayValue = BigDecimal.ZERO;
        } else if (rawStatus && date.getDayOfMonth() == 5) {
            status = "MISSING_CARD";
            workDayValue = new BigDecimal("0.50");
        } else if (rawStatus && date.getDayOfMonth() == 9) {
            status = "LATE";
            lateMinutes = 10;
        } else {
            status = "NORMAL";
        }
        return new ExternalAttendance(null, date, status, lateMinutes, 0,
                null, BigDecimal.ZERO, BigDecimal.ZERO, workDayValue,
                "{\"status\":\"" + status + "\"}");
    }
}
