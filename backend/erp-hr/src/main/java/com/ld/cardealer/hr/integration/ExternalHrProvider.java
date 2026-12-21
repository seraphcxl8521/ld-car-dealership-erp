package com.ld.cardealer.hr.integration;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface ExternalHrProvider {

    record ExternalDepartment(String extDeptId, String deptCode, String deptName,
                              String parentExtDeptId, Long storeId) {
    }

    record ExternalEmployee(String extUserId, String employeeNo, String employeeName,
                            String mobileMasked, String departmentExtId, String jobTitle,
                            String employmentStatus, LocalDate hireDate, LocalDate resignDate) {
    }

    record ExternalAttendance(String extUserId, LocalDate workDate, String status,
                              int lateMinutes, int earlyLeaveMinutes, String leaveType,
                              BigDecimal leaveHours, BigDecimal overtimeHours,
                              BigDecimal workDayValue, String rawSnapshotJson) {
    }

    String providerType();

    List<ExternalDepartment> fetchDepartments(long tenantId, String corpId, String appKey,
                                              String appSecretPlain);

    List<ExternalEmployee> fetchEmployees(long tenantId, String corpId, String appKey,
                                          String appSecretPlain);

    List<ExternalAttendance> fetchAttendance(long tenantId, String corpId, String appKey,
                                             String appSecretPlain, LocalDate startDate,
                                             LocalDate endDate, List<String> extUserIds);
}
