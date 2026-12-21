package com.ld.cardealer.hr.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.hr.domain.HrAttendanceDaily;
import com.ld.cardealer.hr.domain.HrAttendancePeriodLock;
import com.ld.cardealer.hr.domain.HrEmployee;
import com.ld.cardealer.hr.infrastructure.HrAttendanceDailyMapper;
import com.ld.cardealer.hr.infrastructure.HrAttendancePeriodLockMapper;
import com.ld.cardealer.hr.infrastructure.HrEmployeeMapper;
import com.ld.cardealer.hr.integration.ExternalHrProvider;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.audit.AuditFieldDiff;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

@Service
public class HrAttendanceService {

    public record AttendanceQuery(Long storeId, Long employeeId, LocalDate startDate,
                                  LocalDate endDate, String adjustStatus) {
    }

    public record AdjustRequest(String attendanceStatus, Integer lateMinutes,
                                Integer earlyLeaveMinutes, String leaveType,
                                BigDecimal leaveHours, BigDecimal overtimeHours,
                                BigDecimal workDayValue, String reason) {
    }

    public record LockRequest(long storeId, String yearMonth) {
    }

    public record UnlockRequest(long storeId, String yearMonth, String reason) {
    }

    public record ManualAttendanceRequest(long employeeId, LocalDate workDate,
                                          String attendanceStatus, Integer lateMinutes,
                                          Integer earlyLeaveMinutes, String leaveType,
                                          BigDecimal leaveHours, BigDecimal overtimeHours,
                                          BigDecimal workDayValue) {
    }

    private final HrAttendanceDailyMapper attendanceMapper;
    private final HrAttendancePeriodLockMapper lockMapper;
    private final HrEmployeeMapper employeeMapper;
    private final AuditService auditService;
    private final HrAccessSupport accessSupport;
    private final JdbcTemplate jdbcTemplate;

    public HrAttendanceService(HrAttendanceDailyMapper attendanceMapper,
                               HrAttendancePeriodLockMapper lockMapper,
                               HrEmployeeMapper employeeMapper,
                               AuditService auditService,
                               HrAccessSupport accessSupport,
                               JdbcTemplate jdbcTemplate) {
        this.attendanceMapper = attendanceMapper;
        this.lockMapper = lockMapper;
        this.employeeMapper = employeeMapper;
        this.auditService = auditService;
        this.accessSupport = accessSupport;
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<HrAttendanceDaily> list(AttendanceQuery query) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (accessSupport.isEmployeeSelf(current) && query.employeeId() != null) {
            HrEmployee self = employeeMapper.selectOne(new LambdaQueryWrapper<HrEmployee>()
                    .eq(HrEmployee::getTenantId, current.tenantId())
                    .eq(HrEmployee::getUserId, current.userId())
                    .last("LIMIT 1"));
            if (self == null || !self.getId().equals(query.employeeId())) {
                auditService.record("SENSITIVE_READ", "HR_ACCESS_DENIED", "HR_ATTENDANCE_DAILY", null,
                        String.valueOf(query.employeeId()), null,
                        "Employee attempted to query another employee attendance", "FAIL");
                throw BizException.forbidden("Employees can only view their own attendance");
            }
        }
        LambdaQueryWrapper<HrAttendanceDaily> wrapper = new LambdaQueryWrapper<HrAttendanceDaily>()
                .eq(HrAttendanceDaily::getTenantId, current.tenantId())
                .orderByAsc(HrAttendanceDaily::getWorkDate)
                .orderByAsc(HrAttendanceDaily::getEmployeeId);
        if (query.storeId() != null) {
            wrapper.eq(HrAttendanceDaily::getStoreId, query.storeId());
        }
        if (query.employeeId() != null) {
            wrapper.eq(HrAttendanceDaily::getEmployeeId, query.employeeId());
        }
        if (query.startDate() != null) {
            wrapper.ge(HrAttendanceDaily::getWorkDate, query.startDate());
        }
        if (query.endDate() != null) {
            wrapper.le(HrAttendanceDaily::getWorkDate, query.endDate());
        }
        if (query.adjustStatus() != null && !query.adjustStatus().isBlank()) {
            wrapper.eq(HrAttendanceDaily::getAdjustStatus, query.adjustStatus());
        }
        return attendanceMapper.selectList(wrapper);
    }

    public HrAttendanceDaily detail(long id) {
        TenantContext.CurrentUser current = TenantContext.require();
        HrAttendanceDaily record = attendanceMapper.selectById(id);
        if (record == null) {
            if (accessSupport.isEmployeeSelf(current)
                    && jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM hr_attendance_daily WHERE tenant_id = ? AND id = ?
                    """, Long.class, current.tenantId(), id) > 0) {
                auditService.record("SENSITIVE_READ", "HR_ACCESS_DENIED", "HR_ATTENDANCE_DAILY", id,
                        null, null, "Employee attempted to read another employee attendance", "FAIL");
            }
            throw BizException.notFound("Attendance record not found");
        }
        if (!record.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Attendance record not found");
        }
        if (accessSupport.isEmployeeSelf(current)) {
            HrEmployee employee = employeeMapper.selectById(record.getEmployeeId());
            if (employee == null || !Long.valueOf(current.userId()).equals(employee.getUserId())) {
                auditService.record("SENSITIVE_READ", "HR_ACCESS_DENIED", "HR_ATTENDANCE_DAILY", id,
                        String.valueOf(record.getEmployeeId()), null,
                        "Employee attempted to read another employee attendance", "FAIL");
                throw BizException.forbidden("Employees can only view their own attendance");
            }
        } else {
            accessSupport.requireStoreInScope(current, record.getStoreId());
        }
        return record;
    }

    @Transactional
    public HrAttendanceDaily adjust(long id, AdjustRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        accessSupport.requireHrManager(current);
        if (request.reason() == null || request.reason().isBlank()) {
            throw BizException.badRequest("reason is required for manual attendance adjustment");
        }
        HrAttendanceDaily record = attendanceMapper.selectById(id);
        if (record == null || !record.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Attendance record not found");
        }
        accessSupport.requireStoreInScope(current, record.getStoreId());
        if (isLocked(current.tenantId(), record.getStoreId(), record.getWorkDate())) {
            throw BizException.conflict("Attendance period is locked: " + YearMonth.from(record.getWorkDate()));
        }
        String status = request.attendanceStatus() == null || request.attendanceStatus().isBlank()
                ? record.getAttendanceStatus() : request.attendanceStatus().trim().toUpperCase();
        if (!List.of("NORMAL", "LATE", "EARLY_LEAVE", "MISSING_CARD", "ABSENT",
                "LEAVE", "BUSINESS_TRIP", "REST").contains(status)) {
            throw BizException.badRequest("Invalid attendanceStatus");
        }
        String beforeStatus = record.getAttendanceStatus();
        Integer beforeLate = record.getLateMinutes();
        Integer beforeEarly = record.getEarlyLeaveMinutes();
        BigDecimal beforeOvertime = record.getOvertimeHours();
        record.setAttendanceStatus(status);
        if (request.lateMinutes() != null) {
            record.setLateMinutes(Math.max(0, request.lateMinutes()));
        }
        if (request.earlyLeaveMinutes() != null) {
            record.setEarlyLeaveMinutes(Math.max(0, request.earlyLeaveMinutes()));
        }
        if (request.leaveType() != null) {
            record.setLeaveType(request.leaveType());
        }
        if (request.leaveHours() != null) {
            record.setLeaveHours(request.leaveHours());
        }
        if (request.overtimeHours() != null) {
            record.setOvertimeHours(request.overtimeHours());
        }
        if (request.workDayValue() != null) {
            record.setWorkDayValue(request.workDayValue());
        } else {
            record.setWorkDayValue(defaultWorkDayValue(status));
        }
        record.setAdjustStatus("MANUALLY_ADJUSTED");
        record.setAdjustReason(request.reason().trim());
        record.setAdjustedBy(current.userId());
        record.setAdjustedAt(LocalDateTime.now());
        attendanceMapper.updateById(record);
        auditService.record("WRITE", "HR_ATTENDANCE_ADJUSTED", "HR_ATTENDANCE_DAILY", id,
                String.valueOf(record.getEmployeeId()), null,
                "Attendance adjusted to " + status + "; reason=" + request.reason().trim(),
                "SUCCESS", "HIGH",
                List.of(AuditFieldDiff.of("attendanceStatus", "考勤状态", beforeStatus, status),
                        AuditFieldDiff.of("lateMinutes", "迟到分钟", beforeLate, record.getLateMinutes()),
                        AuditFieldDiff.of("earlyLeaveMinutes", "早退分钟", beforeEarly, record.getEarlyLeaveMinutes()),
                        AuditFieldDiff.of("overtimeHours", "加班小时", beforeOvertime, record.getOvertimeHours()),
                        AuditFieldDiff.of("adjustReason", "修正原因", record.getAdjustReason(), request.reason().trim())));
        return record;
    }

    @Transactional
    public HrAttendanceDaily recordManual(ManualAttendanceRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        accessSupport.requireHrManager(current);
        if (request.employeeId() <= 0 || request.workDate() == null) {
            throw BizException.badRequest("employeeId and workDate are required");
        }
        HrEmployee employee = employeeMapper.selectById(request.employeeId());
        if (employee == null || !employee.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Employee not found");
        }
        accessSupport.requireStoreInScope(current, employee.getStoreId());
        if (isLocked(current.tenantId(), employee.getStoreId(), request.workDate())) {
            throw BizException.conflict("Attendance period is locked: " + YearMonth.from(request.workDate()));
        }
        String status = request.attendanceStatus() == null || request.attendanceStatus().isBlank()
                ? "NORMAL" : request.attendanceStatus().trim().toUpperCase();
        if (!List.of("NORMAL", "LATE", "EARLY_LEAVE", "MISSING_CARD", "ABSENT",
                "LEAVE", "BUSINESS_TRIP", "REST").contains(status)) {
            throw BizException.badRequest("Invalid attendanceStatus");
        }
        HrAttendanceDaily record = find(current.tenantId(), employee.getId(), request.workDate());
        if (record != null && "MANUALLY_ADJUSTED".equals(record.getAdjustStatus())) {
            throw BizException.conflict("Attendance record is manually adjusted; use adjust endpoint");
        }
        if (record == null) {
            record = new HrAttendanceDaily();
            record.setId(IdWorker.getId());
            record.setTenantId(current.tenantId());
            record.setEmployeeId(employee.getId());
            record.setWorkDate(request.workDate());
        }
        record.setStoreId(employee.getStoreId());
        record.setDepartmentId(employee.getDepartmentId());
        record.setAttendanceStatus(status);
        record.setLateMinutes(request.lateMinutes() == null ? 0 : Math.max(0, request.lateMinutes()));
        record.setEarlyLeaveMinutes(request.earlyLeaveMinutes() == null
                ? 0 : Math.max(0, request.earlyLeaveMinutes()));
        record.setLeaveType(request.leaveType());
        record.setLeaveHours(request.leaveHours() == null ? BigDecimal.ZERO : request.leaveHours());
        record.setOvertimeHours(request.overtimeHours() == null ? BigDecimal.ZERO : request.overtimeHours());
        record.setWorkDayValue(request.workDayValue() == null
                ? defaultWorkDayValue(status) : request.workDayValue());
        record.setSourceType("MANUAL");
        record.setRawSnapshotJson("{\"source\":\"MANUAL\"}");
        record.setAdjustStatus("ORIGINAL");
        if (attendanceMapper.selectById(record.getId()) == null) {
            attendanceMapper.insert(record);
        } else {
            attendanceMapper.updateById(record);
        }
        auditService.record("WRITE", "HR_ATTENDANCE_MANUAL_RECORDED", "HR_ATTENDANCE_DAILY", record.getId(),
                String.valueOf(employee.getId()), null,
                "Manual attendance recorded: " + status + " on " + request.workDate(), "SUCCESS");
        return record;
    }

    @Transactional
    public HrAttendancePeriodLock lock(LockRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        accessSupport.requireHrManager(current);
        validateYearMonth(request.yearMonth());
        accessSupport.requireStoreInScope(current, request.storeId());
        HrAttendancePeriodLock lock = findLock(current.tenantId(), request.storeId(), request.yearMonth());
        if (lock == null) {
            lock = new HrAttendancePeriodLock();
            lock.setId(IdWorker.getId());
            lock.setTenantId(current.tenantId());
            lock.setStoreId(request.storeId());
            lock.setYearMonth(request.yearMonth());
        }
        lock.setLockStatus("LOCKED");
        lock.setLockedBy(current.userId());
        lock.setLockedAt(LocalDateTime.now());
        if (lockMapper.selectById(lock.getId()) == null) {
            lockMapper.insert(lock);
        } else {
            lockMapper.updateById(lock);
        }
        auditService.record("WRITE", "HR_ATTENDANCE_PERIOD_LOCKED", "HR_ATTENDANCE_PERIOD_LOCK",
                lock.getId(), request.yearMonth(), null,
                "Store " + request.storeId() + " attendance locked for " + request.yearMonth(), "SUCCESS");
        return lock;
    }

    @Transactional
    public HrAttendancePeriodLock unlock(UnlockRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "HR_ADMIN", "STORE_GM")) {
            throw BizException.forbidden("Only HR_ADMIN or STORE_GM can unlock attendance periods");
        }
        if (request.reason() == null || request.reason().isBlank()) {
            throw BizException.badRequest("reason is required to unlock attendance period");
        }
        validateYearMonth(request.yearMonth());
        accessSupport.requireStoreInScope(current, request.storeId());
        HrAttendancePeriodLock lock = findLock(current.tenantId(), request.storeId(), request.yearMonth());
        if (lock == null || !"LOCKED".equals(lock.getLockStatus())) {
            throw BizException.conflict("Attendance period is not locked");
        }
        lock.setLockStatus("OPEN");
        lock.setUnlockReason(request.reason().trim());
        lock.setUnlockedBy(current.userId());
        lock.setUnlockedAt(LocalDateTime.now());
        lockMapper.updateById(lock);
        auditService.record("WRITE", "HR_ATTENDANCE_PERIOD_UNLOCKED", "HR_ATTENDANCE_PERIOD_LOCK",
                lock.getId(), request.yearMonth(), null,
                "Store " + request.storeId() + " attendance unlocked; reason=" + request.reason().trim(),
                "SUCCESS", "HIGH",
                List.of(AuditFieldDiff.of("lockStatus", "锁定状态", "LOCKED", "OPEN"),
                        AuditFieldDiff.of("unlockReason", "解锁原因", null, request.reason().trim())));
        return lock;
    }

    public List<HrAttendancePeriodLock> locks(Long storeId, String yearMonth) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "HR_ADMIN", "STORE_HR", "STORE_GM")) {
            throw BizException.forbidden("Current role cannot view attendance locks");
        }
        LambdaQueryWrapper<HrAttendancePeriodLock> wrapper = new LambdaQueryWrapper<HrAttendancePeriodLock>()
                .eq(HrAttendancePeriodLock::getTenantId, current.tenantId())
                .orderByDesc(HrAttendancePeriodLock::getYearMonth);
        if (storeId != null) {
            wrapper.eq(HrAttendancePeriodLock::getStoreId, storeId);
        }
        if (yearMonth != null && !yearMonth.isBlank()) {
            wrapper.eq(HrAttendancePeriodLock::getYearMonth, yearMonth);
        }
        return lockMapper.selectList(wrapper);
    }

    public boolean isLocked(long tenantId, long storeId, LocalDate workDate) {
        return isLocked(tenantId, storeId, YearMonth.from(workDate).toString());
    }

    public boolean isLocked(long tenantId, long storeId, String yearMonth) {
        HrAttendancePeriodLock lock = findLock(tenantId, storeId, yearMonth);
        return lock != null && "LOCKED".equals(lock.getLockStatus());
    }

    public HrAttendanceDaily find(long tenantId, long employeeId, LocalDate workDate) {
        return attendanceMapper.selectOne(new LambdaQueryWrapper<HrAttendanceDaily>()
                .eq(HrAttendanceDaily::getTenantId, tenantId)
                .eq(HrAttendanceDaily::getEmployeeId, employeeId)
                .eq(HrAttendanceDaily::getWorkDate, workDate));
    }

    public void upsertExternal(HrEmployee employee, ExternalHrProvider.ExternalAttendance row,
                               String providerType) {
        HrAttendanceDaily record = find(employee.getTenantId(), employee.getId(), row.workDate());
        if (record == null) {
            record = new HrAttendanceDaily();
            record.setId(IdWorker.getId());
            record.setTenantId(employee.getTenantId());
            record.setEmployeeId(employee.getId());
            record.setWorkDate(row.workDate());
            record.setAdjustStatus("ORIGINAL");
        }
        record.setStoreId(employee.getStoreId());
        record.setDepartmentId(employee.getDepartmentId());
        record.setAttendanceStatus(row.status());
        record.setLateMinutes(Math.max(0, row.lateMinutes()));
        record.setEarlyLeaveMinutes(Math.max(0, row.earlyLeaveMinutes()));
        record.setLeaveType(row.leaveType());
        record.setLeaveHours(row.leaveHours() == null ? BigDecimal.ZERO : row.leaveHours());
        record.setOvertimeHours(row.overtimeHours() == null ? BigDecimal.ZERO : row.overtimeHours());
        record.setWorkDayValue(row.workDayValue() == null ? defaultWorkDayValue(row.status()) : row.workDayValue());
        record.setSourceType(providerType);
        record.setRawSnapshotJson(row.rawSnapshotJson());
        if (attendanceMapper.selectById(record.getId()) == null) {
            attendanceMapper.insert(record);
        } else {
            attendanceMapper.updateById(record);
        }
    }

    public AttendanceSummary summarize(long tenantId, long employeeId, LocalDate startDate, LocalDate endDate) {
        List<HrAttendanceDaily> records = attendanceMapper.selectList(
                new LambdaQueryWrapper<HrAttendanceDaily>()
                        .eq(HrAttendanceDaily::getTenantId, tenantId)
                        .eq(HrAttendanceDaily::getEmployeeId, employeeId)
                        .between(HrAttendanceDaily::getWorkDate, startDate, endDate));
        long scheduledDays = records.stream()
                .filter(r -> !"REST".equals(r.getAttendanceStatus())).count();
        BigDecimal presentDays = records.stream()
                .filter(r -> !"REST".equals(r.getAttendanceStatus()))
                .map(HrAttendanceDaily::getWorkDayValue)
                .filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        long lateCount = records.stream().filter(r -> r.getLateMinutes() != null && r.getLateMinutes() > 0).count();
        long earlyOrMissing = records.stream()
                .filter(r -> (r.getEarlyLeaveMinutes() != null && r.getEarlyLeaveMinutes() > 0)
                        || "MISSING_CARD".equals(r.getAttendanceStatus())).count();
        long absentDays = records.stream().filter(r -> "ABSENT".equals(r.getAttendanceStatus())).count();
        BigDecimal sickLeaveDays = records.stream()
                .filter(r -> "LEAVE".equals(r.getAttendanceStatus()) && "SICK".equals(r.getLeaveType()))
                .map(r -> r.getLeaveHours() == null ? BigDecimal.ZERO
                        : r.getLeaveHours().divide(BigDecimal.valueOf(8), 2, RoundingMode.HALF_UP))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal attendanceRate = scheduledDays == 0 ? BigDecimal.valueOf(100)
                : presentDays.multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(scheduledDays), 2, RoundingMode.HALF_UP);
        return new AttendanceSummary(attendanceRate, lateCount, earlyOrMissing, absentDays,
                sickLeaveDays, scheduledDays, records.size());
    }

    public record AttendanceSummary(BigDecimal attendanceRate, long lateCount,
                                    long earlyOrMissingCount, long absentDays,
                                    BigDecimal sickLeaveDays, long scheduledDays, long recordCount) {
    }

    private HrAttendancePeriodLock findLock(long tenantId, long storeId, String yearMonth) {
        return lockMapper.selectOne(new LambdaQueryWrapper<HrAttendancePeriodLock>()
                .eq(HrAttendancePeriodLock::getTenantId, tenantId)
                .eq(HrAttendancePeriodLock::getStoreId, storeId)
                .eq(HrAttendancePeriodLock::getYearMonth, yearMonth));
    }

    private void validateYearMonth(String yearMonth) {
        try {
            YearMonth.parse(yearMonth);
        } catch (Exception ex) {
            throw BizException.badRequest("yearMonth must be formatted as YYYY-MM");
        }
    }

    private BigDecimal defaultWorkDayValue(String status) {
        return switch (status) {
            case "REST", "ABSENT" -> BigDecimal.ZERO;
            case "LEAVE", "BUSINESS_TRIP", "MISSING_CARD" -> new BigDecimal("0.50");
            default -> BigDecimal.ONE;
        };
    }
}
