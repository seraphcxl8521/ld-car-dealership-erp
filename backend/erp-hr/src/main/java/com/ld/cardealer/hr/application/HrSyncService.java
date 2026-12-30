package com.ld.cardealer.hr.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.hr.domain.HrAttendanceDaily;
import com.ld.cardealer.hr.domain.HrEmployee;
import com.ld.cardealer.hr.domain.HrExtSyncConfig;
import com.ld.cardealer.hr.domain.HrExtSyncLog;
import com.ld.cardealer.hr.infrastructure.HrAttendanceDailyMapper;
import com.ld.cardealer.hr.infrastructure.HrEmployeeMapper;
import com.ld.cardealer.hr.infrastructure.HrExtSyncConfigMapper;
import com.ld.cardealer.hr.infrastructure.HrExtSyncLogMapper;
import com.ld.cardealer.hr.integration.ExternalHrProvider;
import com.ld.cardealer.hr.integration.ExternalHrProviderRegistry;
import com.ld.cardealer.hr.integration.MockExternalHrProvider;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.port.ActiveTenantQuery;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.beans.factory.annotation.Value;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
public class HrSyncService {

    private static final Logger LOGGER = LoggerFactory.getLogger(HrSyncService.class);

    public record SyncRequest(Long storeId, LocalDate startDate, LocalDate endDate) {
    }

    private final HrExtSyncConfigMapper configMapper;
    private final HrExtSyncLogMapper syncLogMapper;
    private final HrEmployeeMapper employeeMapper;
    private final HrAttendanceDailyMapper attendanceMapper;
    private final HrSyncConfigService configService;
    private final ExternalHrProviderRegistry providerRegistry;
    private final HrAttendanceService attendanceService;
    private final HrEmployeeService employeeService;
    private final ActiveTenantQuery activeTenantQuery;
    private final AuditService auditService;
    private final HrAccessSupport accessSupport;
    private final boolean autoSyncEnabled;
    private final TransactionTemplate requiresNewTransaction;

    public HrSyncService(HrExtSyncConfigMapper configMapper, HrExtSyncLogMapper syncLogMapper,
                         HrEmployeeMapper employeeMapper, HrAttendanceDailyMapper attendanceMapper,
                         HrSyncConfigService configService,
                         ExternalHrProviderRegistry providerRegistry,
                         HrAttendanceService attendanceService,
                         HrEmployeeService employeeService,
                         ActiveTenantQuery activeTenantQuery,
                         AuditService auditService,
                         HrAccessSupport accessSupport,
                         PlatformTransactionManager transactionManager,
                         @Value("${demo.hr.auto-sync-enabled:false}") boolean autoSyncEnabled) {
        this.configMapper = configMapper;
        this.syncLogMapper = syncLogMapper;
        this.employeeMapper = employeeMapper;
        this.attendanceMapper = attendanceMapper;
        this.configService = configService;
        this.providerRegistry = providerRegistry;
        this.attendanceService = attendanceService;
        this.employeeService = employeeService;
        this.activeTenantQuery = activeTenantQuery;
        this.auditService = auditService;
        this.accessSupport = accessSupport;
        this.autoSyncEnabled = autoSyncEnabled;
        this.requiresNewTransaction = new TransactionTemplate(transactionManager);
        this.requiresNewTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public List<HrExtSyncLog> logs(Long storeId) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "HR_ADMIN", "STORE_HR", "STORE_GM")) {
            throw BizException.forbidden("Current role cannot view sync logs");
        }
        LambdaQueryWrapper<HrExtSyncLog> query = new LambdaQueryWrapper<HrExtSyncLog>()
                .eq(HrExtSyncLog::getTenantId, current.tenantId())
                .orderByDesc(HrExtSyncLog::getStartedAt)
                .orderByDesc(HrExtSyncLog::getId);
        if (storeId != null) {
            query.eq(HrExtSyncLog::getStoreId, storeId);
        }
        return syncLogMapper.selectList(query);
    }

    @Transactional
    public HrExtSyncLog triggerAttendanceSync(SyncRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        accessSupport.requireHrAdmin(current);
        HrExtSyncConfig config = requireConfig(current.tenantId());
        ExternalHrProvider provider = providerRegistry.require(config.getProviderType());
        LocalDate endDate = request.endDate() == null ? LocalDate.now() : request.endDate();
        LocalDate startDate = request.startDate() == null ? endDate : request.startDate();
        if (startDate.isAfter(endDate)) {
            throw BizException.badRequest("startDate must not be after endDate");
        }
        long storeId = request.storeId() == null ? 0L : request.storeId();
        HrExtSyncLog log = requiresNewTransaction.execute(status ->
                beginLog(current, config.getProviderType(), "ATTENDANCE",
                        startDate, endDate, storeId, current.userName(), current.userId()));
        try {
            List<HrEmployee> employees = employeeMapper.selectList(new LambdaQueryWrapper<HrEmployee>()
                    .eq(HrEmployee::getTenantId, current.tenantId())
                    .ne(HrEmployee::getEmploymentStatus, "RESIGNED")
                    .orderByAsc(HrEmployee::getId));
            List<ExternalHrProvider.ExternalAttendance> externalRows;
            if ("MOCK".equals(config.getProviderType())) {
                LocalDate mockEnd = endDate.isBefore(startDate.plusDays(10)) ? startDate.plusDays(10) : endDate;
                externalRows = simulateAttendance(config, startDate, mockEnd, employees);
            } else {
                externalRows = provider.fetchAttendance(current.tenantId(), config.getCorpId(),
                        config.getAppKey(), configService.decryptSecret(config),
                        startDate, endDate, null);
            }
            int skipped = 0;
            int skippedLocked = 0;
            int success = 0;
            int failed = 0;
            List<String> errors = new ArrayList<>();
            List<String> lockedStores = new ArrayList<>();
            List<ExternalHrProvider.ExternalAttendance> rowsToApply = externalRows;
            for (ExternalHrProvider.ExternalAttendance row : rowsToApply) {
                HrEmployee employee = resolveEmployee(current.tenantId(), row, employees);
                if (employee == null) {
                    failed++;
                    errors.add("Unknown employee " + row.extUserId());
                    continue;
                }
                if (storeId > 0 && employee.getStoreId() != storeId) {
                    continue;
                }
                if (attendanceService.isLocked(current.tenantId(), employee.getStoreId(), row.workDate())) {
                    skippedLocked++;
                    String lockedKey = employee.getStoreId() + ":"
                            + java.time.YearMonth.from(row.workDate());
                    if (!lockedStores.contains(lockedKey)) {
                        lockedStores.add(lockedKey);
                        LOGGER.info("Skipping locked attendance period {} for store {} during sync",
                                java.time.YearMonth.from(row.workDate()), employee.getStoreId());
                    }
                    continue;
                }
                HrAttendanceDaily existing = attendanceService.find(current.tenantId(), employee.getId(), row.workDate());
                if (existing != null && "MANUALLY_ADJUSTED".equals(existing.getAdjustStatus())) {
                    skipped++;
                    continue;
                }
                attendanceService.upsertExternal(employee, row, config.getProviderType());
                success++;
            }
            log.setTotalCount(rowsToApply.size());
            log.setSuccessCount(success);
            log.setFailedCount(failed);
            log.setSkippedAdjustedCount(skipped + skippedLocked);
            log.setStatus(failed == 0 ? "SUCCESS" : (success > 0 ? "PARTIAL_SUCCESS" : "FAILED"));
            List<String> summaries = new ArrayList<>(errors);
            if (skippedLocked > 0) {
                summaries.add("Skipped locked attendance periods: " + String.join(", ", lockedStores));
            }
            String errorSummary = summaries.isEmpty() ? null : String.join("; ", summaries);
            log.setErrorSummary(errorSummary == null ? null : errorSummary.substring(0,
                    Math.min(1024, errorSummary.length())));
            log.setFinishedAt(LocalDateTime.now());
            syncLogMapper.updateById(log);
            config.setLastSyncAt(LocalDateTime.now());
            configMapper.updateById(config);
            auditService.record("WRITE", "HR_ATTENDANCE_SYNC_TRIGGERED", "HR_SYNC_LOG", log.getId(),
                    log.getProviderType(), null,
                    "Attendance sync " + startDate + "~" + endDate + " success=" + success
                            + " skipped=" + skipped + " skippedLocked=" + skippedLocked, "SUCCESS");
            return log;
        } catch (RuntimeException ex) {
            requiresNewTransaction.executeWithoutResult(status -> {
                HrExtSyncLog failed = syncLogMapper.selectById(log.getId());
                if (failed != null) {
                    failed.setStatus("FAILED");
                    failed.setErrorSummary(ex.getMessage() == null ? ex.getClass().getSimpleName()
                            : ex.getMessage().substring(0, Math.min(1024, ex.getMessage().length())));
                    failed.setFinishedAt(LocalDateTime.now());
                    syncLogMapper.updateById(failed);
                }
            });
            throw ex;
        }
    }

    @Transactional
    public HrExtSyncLog triggerOrgSync(Long storeId) {
        TenantContext.CurrentUser current = TenantContext.require();
        accessSupport.requireHrAdmin(current);
        HrExtSyncConfig config = requireConfig(current.tenantId());
        if ("MOCK".equals(config.getProviderType()) || "MANUAL".equals(config.getProviderType())) {
            long resolvedStore = storeId == null ? current.currentStoreId() : storeId;
            HrExtSyncLog log = beginLog(current, config.getProviderType(), "ORG",
                    null, null, resolvedStore, current.userName(), current.userId());
            List<HrEmployee> employees = employeeMapper.selectList(new LambdaQueryWrapper<HrEmployee>()
                    .eq(HrEmployee::getTenantId, current.tenantId()));
            log.setTotalCount(employees.size());
            log.setSuccessCount(employees.size());
            log.setStatus("SUCCESS");
            log.setFinishedAt(LocalDateTime.now());
            syncLogMapper.updateById(log);
            auditService.record("WRITE", "HR_ORG_SYNC_TRIGGERED", "HR_SYNC_LOG", log.getId(),
                    log.getProviderType(), null,
                    "Organization sync " + resolvedStore + " success=" + employees.size(), "SUCCESS");
            return log;
        }
        ExternalHrProvider provider = providerRegistry.require(config.getProviderType());
        HrExtSyncLog log = beginLog(current, config.getProviderType(), "ORG",
                null, null, storeId == null ? 0L : storeId, current.userName(), current.userId());
        try {
            List<ExternalHrProvider.ExternalEmployee> external = provider.fetchEmployees(
                    current.tenantId(), config.getCorpId(), config.getAppKey(),
                    configService.decryptSecret(config));
            int success = 0;
            int failed = 0;
            for (ExternalHrProvider.ExternalEmployee row : external) {
                try {
                    List<HrEmployee> existing = employeeMapper.selectList(
                            new LambdaQueryWrapper<HrEmployee>()
                                    .eq(HrEmployee::getTenantId, current.tenantId())
                                    .eq(HrEmployee::getExtUserId, row.extUserId()));
                    if (existing.isEmpty()) {
                        failed++;
                        continue;
                    }
                    HrEmployee employee = existing.getFirst();
                    if (row.employeeName() != null && !row.employeeName().isBlank()) {
                        employee.setEmployeeName(row.employeeName());
                    }
                    if ("RESIGNED".equals(row.employmentStatus())) {
                        employeeService.markResignedFromSync(employee);
                    } else {
                        employeeMapper.updateById(employee);
                    }
                    success++;
                } catch (RuntimeException ex) {
                    failed++;
                }
            }
            log.setTotalCount(external.size());
            log.setSuccessCount(success);
            log.setFailedCount(failed);
            log.setStatus(failed == 0 ? "SUCCESS" : (success > 0 ? "PARTIAL_SUCCESS" : "FAILED"));
            log.setFinishedAt(LocalDateTime.now());
            syncLogMapper.updateById(log);
            return log;
        } catch (RuntimeException ex) {
            log.setStatus("FAILED");
            log.setErrorSummary(ex.getMessage());
            log.setFinishedAt(LocalDateTime.now());
            syncLogMapper.updateById(log);
            throw ex;
        }
    }

    @Scheduled(cron = "${erp.hr.auto-sync-cron:0 0 2 * * *}", zone = "Asia/Shanghai")
    @SchedulerLock(name = "erp:hr:attendance-sync", lockAtMostFor = "PT15M", lockAtLeastFor = "PT10S")
    public void scheduledAttendanceSync() {
        if (!autoSyncEnabled) {
            return;
        }
        List<Long> tenantIds = activeTenantQuery.activeTenantIds();
        for (Long tenantId : tenantIds) {
            HrExtSyncConfig config = configService.findConfig(tenantId);
            if (config == null || !Boolean.TRUE.equals(config.getSyncEnabled())
                    || "MANUAL".equals(config.getProviderType())) {
                continue;
            }
            TenantContext.set(new TenantContext.CurrentUser(tenantId, 0L, "SYSTEM", 0L,
                    List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
            try {
                HrExtSyncLog previous = syncLogMapper.selectOne(new LambdaQueryWrapper<HrExtSyncLog>()
                        .eq(HrExtSyncLog::getTenantId, tenantId)
                        .eq(HrExtSyncLog::getSyncType, "ATTENDANCE")
                        .orderByDesc(HrExtSyncLog::getStartedAt)
                        .last("LIMIT 1"));
                LocalDate end = LocalDate.now();
                LocalDate start = previous != null && previous.getEndDate() != null
                        ? previous.getEndDate().plusDays(1) : end;
                if (start.isAfter(end)) {
                    continue;
                }
                TenantContext.set(new TenantContext.CurrentUser(tenantId, 0L, "SYSTEM", 0L,
                        List.of("GROUP_ADMIN"), "ALL_TENANT", "SYSTEM", null));
                triggerAttendanceSync(new SyncRequest(0L, start, end));
            } catch (RuntimeException ignored) {
                // Batch failure is already recorded in hr_ext_sync_log.
            } finally {
                TenantContext.clear();
            }
        }
    }

    private List<ExternalHrProvider.ExternalAttendance> simulateAttendance(
            HrExtSyncConfig config, LocalDate startDate, LocalDate endDate, List<HrEmployee> employees) {
        ExternalHrProvider mock = providerRegistry.require("MOCK");
        boolean rawStatus = true;
        List<ExternalHrProvider.ExternalAttendance> rows = new ArrayList<>();
        List<ExternalHrProvider.ExternalAttendance> dayTemplates;
        if (mock instanceof MockExternalHrProvider mockProvider) {
            dayTemplates = mockProvider.mockRange(startDate, endDate, rawStatus);
        } else {
            dayTemplates = mock.fetchAttendance(0L, null, null, null, startDate, endDate, null);
        }
        for (HrEmployee employee : employees) {
            if (employee.getExtUserId() == null || employee.getExtUserId().isBlank()) {
                continue;
            }
            for (ExternalHrProvider.ExternalAttendance day : dayTemplates) {
                rows.add(new ExternalHrProvider.ExternalAttendance(employee.getExtUserId(),
                        day.workDate(), day.status(), day.lateMinutes(), day.earlyLeaveMinutes(),
                        day.leaveType(), day.leaveHours(), day.overtimeHours(),
                        day.workDayValue(), day.rawSnapshotJson()));
            }
        }
        return rows;
    }

    private HrEmployee resolveEmployee(long tenantId, ExternalHrProvider.ExternalAttendance row,
                                       List<HrEmployee> employees) {
        if (row.extUserId() == null) {
            return employees.isEmpty() ? null : employees.getFirst();
        }
        return employees.stream()
                .filter(employee -> row.extUserId().equals(employee.getExtUserId()))
                .findFirst().orElse(null);
    }

    private HrExtSyncLog beginLog(TenantContext.CurrentUser current, String providerType,
                                  String syncType, LocalDate startDate, LocalDate endDate,
                                  long storeId, String triggeredBy, Long triggeredByUserId) {
        HrExtSyncLog log = new HrExtSyncLog();
        log.setId(IdWorker.getId());
        log.setTenantId(current.tenantId());
        log.setStoreId(storeId);
        log.setProviderType(providerType);
        log.setSyncType(syncType);
        log.setStartDate(startDate);
        log.setEndDate(endDate);
        log.setStatus("RUNNING");
        log.setTotalCount(0);
        log.setSuccessCount(0);
        log.setFailedCount(0);
        log.setSkippedAdjustedCount(0);
        log.setTriggeredBy(triggeredBy);
        log.setTriggeredByUserId(triggeredByUserId);
        log.setStartedAt(LocalDateTime.now());
        syncLogMapper.insert(log);
        return log;
    }

    private HrExtSyncConfig requireConfig(long tenantId) {
        HrExtSyncConfig config = configService.findConfig(tenantId);
        if (config == null) {
            throw BizException.conflict("External HR sync config is not configured");
        }
        return config;
    }
}
