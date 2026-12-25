package com.ld.cardealer.crm.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.DocumentTimeQuery;
import com.ld.cardealer.crm.domain.CrmCareRule;
import com.ld.cardealer.crm.domain.CrmCareTask;
import com.ld.cardealer.crm.domain.CrmServiceAppointment;
import com.ld.cardealer.crm.domain.CrmTouchLog;
import com.ld.cardealer.crm.infrastructure.CrmCareRuleMapper;
import com.ld.cardealer.crm.infrastructure.CrmCareTaskMapper;
import com.ld.cardealer.crm.infrastructure.CrmServiceAppointmentMapper;
import com.ld.cardealer.crm.infrastructure.CrmTouchLogMapper;
import com.ld.cardealer.crm.infrastructure.CrmQueryMapper;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.audit.AuditFieldDiff;
import com.ld.cardealer.infra.port.CrmReferenceQuery;
import com.ld.cardealer.infra.port.StoreStaffQuery;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.master.api.CustomerFacade;
import com.ld.cardealer.master.api.CustomerVehicleFacade;
import com.ld.cardealer.master.domain.Customer;
import com.ld.cardealer.master.domain.CustomerVehicle;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class CrmCareService {

    public static final java.util.Map<String, DocumentTimeQuery.Field> TASK_TIME_FIELDS = java.util.Map.of(
            "dueDate", new DocumentTimeQuery.Field("dueDate", "due_date", DocumentTimeQuery.Kind.DATE),
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME),
            "completedAt", new DocumentTimeQuery.Field("completedAt", "completed_at", DocumentTimeQuery.Kind.DATETIME));
    public static final java.util.Map<String, DocumentTimeQuery.Field> APPOINTMENT_TIME_FIELDS = java.util.Map.of(
            "appointedAt", new DocumentTimeQuery.Field("appointedAt", "appointed_at", DocumentTimeQuery.Kind.DATETIME),
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME));

    private static final List<String> ENABLED_CARE_TYPES = List.of(
            "FIRST_MAINTENANCE", "REGULAR_MAINTENANCE", "DELIVERY_FOLLOW_UP",
            "SERVICE_FOLLOW_UP", "BIRTHDAY_CARE");
    private static final List<String> ALL_CARE_TYPES = List.of(
            "FIRST_MAINTENANCE", "REGULAR_MAINTENANCE", "INSURANCE_RENEWAL", "ANNUAL_INSPECTION",
            "DELIVERY_FOLLOW_UP", "SERVICE_FOLLOW_UP", "BIRTHDAY_CARE", "ANNIVERSARY_CARE",
            "CHURN_WINBACK");
    private static final List<String> FUEL_TYPES = List.of("ICE", "EV", "PHEV", "ALL");
    private static final List<String> TASK_STATUSES = List.of(
            "PENDING", "CONTACTED", "APPOINTED", "COMPLETED", "CLOSED", "SKIPPED");
    private static final List<String> FOLLOW_RESULTS = List.of(
            "APPOINTED", "NOT_NEEDED", "NO_ANSWER", "LOST");
    private static final List<String> TOUCH_CHANNELS = List.of("SMS", "WECOM_EXTERNAL");

    public record CareRuleRequest(Long storeId, Long brandId, String fuelType, String careType,
                                  Integer triggerMonths, Integer triggerKm, Integer advanceDays,
                                  String autoTouchChannelsJson, String msgTemplateCode,
                                  Integer freqLimitDays, String status) {
    }

    public record TaskResultRequest(String followResult, String remark, LocalDateTime appointedAt,
                                    String serviceType) {
    }

    public record TouchRequest(String channel, String templateCode, String contentSummary) {
    }

    public record AppointmentRequest(Long careTaskId, Long customerId, Long customerVehicleId,
                                     String vin, LocalDateTime appointedAt, String serviceType,
                                     String remark) {
    }

    public record RescheduleRequest(LocalDateTime appointedAt) {
    }

    private final CrmCareRuleMapper ruleMapper;
    private final CrmCareTaskMapper taskMapper;
    private final CrmTouchLogMapper touchLogMapper;
    private final CrmServiceAppointmentMapper appointmentMapper;
    private final CustomerFacade customerFacade;
    private final CustomerVehicleFacade customerVehicleFacade;
    private final StoreStaffQuery storeStaffQuery;
    private final CrmReferenceQuery crmReferenceQuery;
    private final CrmMessageProvider messageProvider;
    private final AuditService auditService;
    private final CrmQueryMapper queryMapper;

    public CrmCareService(CrmCareRuleMapper ruleMapper, CrmCareTaskMapper taskMapper,
                          CrmTouchLogMapper touchLogMapper, CrmServiceAppointmentMapper appointmentMapper,
                          CustomerFacade customerFacade, CustomerVehicleFacade customerVehicleFacade,
                          StoreStaffQuery storeStaffQuery, CrmReferenceQuery crmReferenceQuery,
                          CrmMessageProvider messageProvider,
                          AuditService auditService, CrmQueryMapper queryMapper) {
        this.ruleMapper = ruleMapper;
        this.taskMapper = taskMapper;
        this.touchLogMapper = touchLogMapper;
        this.appointmentMapper = appointmentMapper;
        this.customerFacade = customerFacade;
        this.customerVehicleFacade = customerVehicleFacade;
        this.storeStaffQuery = storeStaffQuery;
        this.crmReferenceQuery = crmReferenceQuery;
        this.messageProvider = messageProvider;
        this.auditService = auditService;
        this.queryMapper = queryMapper;
    }

    // ---------- Rules ----------

    public List<CrmCareRule> listRules() {
        TenantContext.CurrentUser current = TenantContext.require();
        LambdaQueryWrapper<CrmCareRule> query = new LambdaQueryWrapper<CrmCareRule>()
                .eq(CrmCareRule::getTenantId, current.tenantId())
                .orderByAsc(CrmCareRule::getStoreId)
                .orderByAsc(CrmCareRule::getId);
        if (current.hasRegionScope()) {
            List<Long> storeIds = current.permittedStoreIds();
            if (storeIds.isEmpty()) {
                query.eq(CrmCareRule::getStoreId, 0L);
            } else {
                query.and(w -> w.in(CrmCareRule::getStoreId, storeIds).or().eq(CrmCareRule::getStoreId, 0L));
            }
        } else if (!current.hasAllTenantScope()) {
            query.in(CrmCareRule::getStoreId, 0L, current.currentStoreId());
        }
        return ruleMapper.selectList(query);
    }

    @Transactional
    public CrmCareRule createRule(CareRuleRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "SALES_MANAGER", "STORE_GM")) {
            throw BizException.forbidden("Current role cannot manage care rules");
        }
        if (request.careType() == null || !ALL_CARE_TYPES.contains(request.careType())) {
            throw BizException.badRequest("Unsupported careType");
        }
        long storeId = request.storeId() == null ? 0L : request.storeId();
        if (storeId != 0L && !current.hasRole("GROUP_ADMIN") && storeId != current.currentStoreId()) {
            throw BizException.forbidden("Cannot manage another store's rules");
        }
        if (storeId == 0L && !current.hasRole("GROUP_ADMIN")) {
            throw BizException.forbidden("Only GROUP_ADMIN can manage tenant-level rules");
        }
        String status = request.status() == null ? "ACTIVE" : request.status();
        if (!"ACTIVE".equals(status) && !"INACTIVE".equals(status)) {
            throw BizException.badRequest("status must be ACTIVE or INACTIVE");
        }
        if ("ACTIVE".equals(status) && !ENABLED_CARE_TYPES.contains(request.careType())) {
            throw BizException.badRequest("Care type is not enabled in phase one");
        }
        String fuelType = request.fuelType() == null ? "ALL" : request.fuelType();
        if (!FUEL_TYPES.contains(fuelType)) {
            throw BizException.badRequest("Unsupported fuelType");
        }
        CrmCareRule rule = new CrmCareRule();
        rule.setId(IdWorker.getId());
        rule.setTenantId(current.tenantId());
        rule.setStoreId(storeId);
        rule.setBrandId(request.brandId());
        rule.setFuelType(fuelType);
        rule.setCareType(request.careType());
        rule.setTriggerMonths(request.triggerMonths());
        rule.setTriggerKm(request.triggerKm());
        rule.setAdvanceDays(request.advanceDays() == null ? 0 : request.advanceDays());
        rule.setAutoTouchChannelsJson(request.autoTouchChannelsJson());
        rule.setMsgTemplateCode(request.msgTemplateCode());
        rule.setFreqLimitDays(request.freqLimitDays() == null ? 7 : request.freqLimitDays());
        rule.setStatus(status);
        rule.setCreatedAt(LocalDateTime.now());
        rule.setUpdatedAt(LocalDateTime.now());
        ruleMapper.insert(rule);
        auditService.record("WRITE", "CRM_CARE_RULE_CREATED", "CRM_CARE_RULE", rule.getId(),
                null, null, "Care rule created: " + rule.getCareType(), "SUCCESS");
        return rule;
    }

    @Transactional
    public CrmCareRule updateRule(long id, CareRuleRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        CrmCareRule rule = ruleMapper.selectById(id);
        if (rule == null || !rule.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Care rule not found");
        }
        if (rule.getStoreId() == 0L) {
            if (!current.hasRole("GROUP_ADMIN")) {
                throw BizException.forbidden("Only GROUP_ADMIN can update tenant rules");
            }
        } else if (!current.hasAnyRole("GROUP_ADMIN", "SALES_MANAGER", "STORE_GM")
                || (!current.hasRole("GROUP_ADMIN") && rule.getStoreId() != current.currentStoreId())) {
            throw BizException.forbidden("Cannot update this rule");
        }
        String beforeStatus = rule.getStatus();
        Integer beforeTriggerMonths = rule.getTriggerMonths();
        Integer beforeTriggerKm = rule.getTriggerKm();
        Integer beforeAdvanceDays = rule.getAdvanceDays();
        Integer beforeFreqLimitDays = rule.getFreqLimitDays();
        if (request.triggerMonths() != null) {
            rule.setTriggerMonths(request.triggerMonths());
        }
        if (request.triggerKm() != null) {
            rule.setTriggerKm(request.triggerKm());
        }
        if (request.advanceDays() != null) {
            rule.setAdvanceDays(request.advanceDays());
        }
        if (request.autoTouchChannelsJson() != null) {
            rule.setAutoTouchChannelsJson(request.autoTouchChannelsJson());
        }
        if (request.msgTemplateCode() != null) {
            rule.setMsgTemplateCode(request.msgTemplateCode());
        }
        if (request.freqLimitDays() != null) {
            rule.setFreqLimitDays(request.freqLimitDays());
        }
        if (request.status() != null) {
            if (!"ACTIVE".equals(request.status()) && !"INACTIVE".equals(request.status())) {
                throw BizException.badRequest("status must be ACTIVE or INACTIVE");
            }
            if ("ACTIVE".equals(request.status()) && !ENABLED_CARE_TYPES.contains(rule.getCareType())) {
                throw BizException.badRequest("Care type is not enabled in phase one");
            }
            rule.setStatus(request.status());
        }
        rule.setUpdatedAt(LocalDateTime.now());
        ruleMapper.updateById(rule);
        auditService.record("WRITE", "CRM_CARE_RULE_UPDATED", "CRM_CARE_RULE", id,
                null, null, "Care rule updated: " + rule.getCareType(), "SUCCESS", "NORMAL",
                List.of(AuditFieldDiff.of("status", "状态", beforeStatus, rule.getStatus()),
                        AuditFieldDiff.of("triggerMonths", "触发月数", beforeTriggerMonths, rule.getTriggerMonths()),
                        AuditFieldDiff.of("triggerKm", "触发里程", beforeTriggerKm, rule.getTriggerKm()),
                        AuditFieldDiff.of("advanceDays", "提前天数", beforeAdvanceDays, rule.getAdvanceDays()),
                        AuditFieldDiff.of("freqLimitDays", "频次限制天数", beforeFreqLimitDays, rule.getFreqLimitDays())));
        return rule;
    }

    // ---------- Tasks ----------

    public List<CrmCareTask> listTasks(String status, Long storeId, Long assigneeUserId) {
        return listTasks(status, storeId, assigneeUserId, null, null, null);
    }

    public List<CrmCareTask> listTasks(String status, Long storeId, Long assigneeUserId,
                                       String timeField, String startDate, String endDate) {
        TenantContext.CurrentUser current = TenantContext.require();
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve(timeField, startDate, endDate, TASK_TIME_FIELDS, "dueDate");
        LambdaQueryWrapper<CrmCareTask> query = new LambdaQueryWrapper<CrmCareTask>()
                .eq(CrmCareTask::getTenantId, current.tenantId())
                .orderByAsc(CrmCareTask::getDueDate)
                .orderByDesc(CrmCareTask::getId);
        if (current.hasRegionScope()) {
            List<Long> storeIds = current.permittedStoreIds();
            if (storeIds.isEmpty()) {
                query.eq(CrmCareTask::getStoreId, -1L);
            } else if (storeId != null) {
                query.eq(CrmCareTask::getStoreId, storeIds.contains(storeId) ? storeId : -1L);
            } else {
                query.in(CrmCareTask::getStoreId, storeIds);
            }
        } else if (!current.hasAllTenantScope()) {
            query.eq(CrmCareTask::getStoreId, current.currentStoreId());
        } else if (storeId != null) {
            query.eq(CrmCareTask::getStoreId, storeId);
        }
        if (current.hasRole("SALES_CONSULTANT")
                && !current.hasAnyRole("SALES_MANAGER", "STORE_GM", "GROUP_ADMIN", "SERVICE_ADVISOR")) {
            query.and(w -> w.eq(CrmCareTask::getAssigneeUserId, current.userId())
                    .or(x -> x.eq(CrmCareTask::getStatus, "PENDING")
                            .isNull(CrmCareTask::getAssigneeUserId)));
        } else if (current.hasRole("SERVICE_ADVISOR")
                && !current.hasAnyRole("SALES_MANAGER", "STORE_GM", "GROUP_ADMIN")) {
            query.and(w -> w.eq(CrmCareTask::getAssigneeUserId, current.userId())
                    .or(x -> x.eq(CrmCareTask::getStatus, "PENDING")
                            .isNull(CrmCareTask::getAssigneeUserId)));
        } else if (assigneeUserId != null) {
            query.eq(CrmCareTask::getAssigneeUserId, assigneeUserId);
        }
        if (status != null && !status.isBlank()) {
            query.eq(CrmCareTask::getStatus, status);
        }
        DocumentTimeQuery.Range range = resolved.range();
        if (range.hasBound()) {
            switch (resolved.timeField()) {
                case "createdAt" -> query.ge(CrmCareTask::getCreatedAt, range.startInclusive())
                        .lt(CrmCareTask::getCreatedAt, range.endExclusive());
                case "completedAt" -> query.ge(CrmCareTask::getCompletedAt, range.startInclusive())
                        .lt(CrmCareTask::getCompletedAt, range.endExclusive());
                default -> query.ge(CrmCareTask::getDueDate, range.dateStart())
                        .le(CrmCareTask::getDueDate, range.dateEnd());
            }
        }
        return taskMapper.selectList(query);
    }

    public CrmCareTask taskDetail(long taskId) {
        TenantContext.CurrentUser current = TenantContext.require();
        return requireTask(current, taskId);
    }

    @Transactional
    public CrmCareTask assignTask(long taskId, long assigneeUserId) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("SALES_MANAGER", "STORE_GM", "GROUP_ADMIN")) {
            throw BizException.forbidden("Only managers can assign care tasks");
        }
        CrmCareTask task = requireTask(current, taskId);
        requireActiveStaff(current.tenantId(), task.getStoreId(), assigneeUserId);
        task.setAssigneeUserId(assigneeUserId);
        task.setUpdatedAt(LocalDateTime.now());
        taskMapper.updateById(task);
        auditService.record("WRITE", "CRM_CARE_TASK_ASSIGNED", "CRM_CARE_TASK", task.getId(),
                task.getTaskNo(), task.getVin(), "Care task assigned to " + assigneeUserId, "SUCCESS");
        return task;
    }

    @Transactional
    public CrmCareTask registerResult(long taskId, TaskResultRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        CrmCareTask task = requireTask(current, taskId);
        requireTaskOperator(current, task);
        if (!TASK_STATUSES.contains(task.getStatus())) {
            throw BizException.conflict("Task is in an invalid state");
        }
        if (List.of("COMPLETED", "CLOSED", "SKIPPED").contains(task.getStatus())) {
            throw BizException.conflict("Task is already closed");
        }
        if (request.followResult() == null || !FOLLOW_RESULTS.contains(request.followResult())) {
            throw BizException.badRequest("Unsupported followResult");
        }
        String remark = request.remark() == null ? "" : request.remark().trim();
        task.setFollowResult(request.followResult() + (remark.isEmpty() ? "" : ": " + remark));
        if ("APPOINTED".equals(request.followResult())) {
            if (request.appointedAt() == null) {
                throw BizException.badRequest("appointedAt is required when result is APPOINTED");
            }
            CrmServiceAppointment appointment = createAppointmentInternal(task,
                    request.appointedAt(), request.serviceType(), remark, current.userId());
            task.setAppointmentId(appointment.getId());
            task.setStatus("APPOINTED");
        } else if ("NOT_NEEDED".equals(request.followResult())) {
            task.setStatus("COMPLETED");
            task.setCompletedAt(LocalDateTime.now());
        } else if ("NO_ANSWER".equals(request.followResult())) {
            task.setStatus("SKIPPED");
            task.setCompletedAt(LocalDateTime.now());
        } else {
            task.setStatus("CLOSED");
            task.setCompletedAt(LocalDateTime.now());
            task.setClosedAt(LocalDateTime.now());
        }
        task.setUpdatedAt(LocalDateTime.now());
        taskMapper.updateById(task);
        auditService.record("WRITE", "CRM_CARE_TASK_RESULT", "CRM_CARE_TASK", task.getId(),
                task.getTaskNo(), task.getVin(), "Care task result: " + request.followResult(), "SUCCESS");
        return task;
    }

    // ---------- Task generation ----------

    @Transactional
    public CrmCareTask generateTask(long tenantId, long storeId, String careType, String cycleKey,
                                    long customerId, long customerVehicleId, String vin, LocalDate dueDate) {
        CrmCareTask existing = taskMapper.selectOne(new LambdaQueryWrapper<CrmCareTask>()
                .eq(CrmCareTask::getTenantId, tenantId)
                .eq(CrmCareTask::getCustomerVehicleId, customerVehicleId)
                .eq(CrmCareTask::getCareType, careType)
                .eq(CrmCareTask::getCycleKey, cycleKey));
        if (existing != null) {
            return existing;
        }
        CrmCareTask task = new CrmCareTask();
        task.setId(IdWorker.getId());
        task.setTenantId(tenantId);
        task.setStoreId(storeId);
        task.setTaskNo("CT-" + task.getId());
        task.setCareType(careType);
        task.setCycleKey(cycleKey);
        task.setCustomerId(customerId);
        task.setCustomerVehicleId(customerVehicleId);
        task.setVin(vin);
        task.setDueDate(dueDate);
        task.setStatus("PENDING");
        task.setAssigneeUserId(pickAssignee(tenantId, storeId));
        task.setCreatedAt(LocalDateTime.now());
        task.setUpdatedAt(LocalDateTime.now());
        taskMapper.insert(task);
        return task;
    }

    @Transactional
    public int scanPeriodicTasks(LocalDate today) {
        TenantContext.CurrentUser current = TenantContext.require();
        LocalDate scanDate = today == null ? LocalDate.now() : today;
        int created = 0;
        List<CrmCareRule> rules = ruleMapper.selectList(new LambdaQueryWrapper<CrmCareRule>()
                .eq(CrmCareRule::getTenantId, current.tenantId())
                .eq(CrmCareRule::getStatus, "ACTIVE"));
        List<CustomerVehicle> vehicles = customerVehicleFacade.listAll(current.tenantId());
        for (CustomerVehicle vehicle : vehicles) {
            Customer customer = customerFacade.requireCustomer(vehicle.getCustomerId());
            for (CrmCareRule rule : rules) {
                if (!ENABLED_CARE_TYPES.contains(rule.getCareType())) {
                    continue;
                }
                if (!matchesFuelType(rule, vehicle, customer)) {
                    continue;
                }
                Long brandId = resolveBrandId(current.tenantId(), vehicle.getVehicleSkuId());
                if (rule.getBrandId() != null && !rule.getBrandId().equals(brandId)) {
                    continue;
                }
                LocalDate due = computeDueDate(rule, vehicle, customer, scanDate);
                if (due == null) {
                    continue;
                }
                String cycleKey = cycleKey(rule.getCareType(), due, rule, scanDate);
                long storeId = vehicle.getLastServiceStoreId() == null
                        ? vehicle.getSoldStoreId() : vehicle.getLastServiceStoreId();
                CrmCareTask task = generateTask(current.tenantId(), storeId, rule.getCareType(),
                        cycleKey, vehicle.getCustomerId(), vehicle.getId(), vehicle.getVin(), due);
                if (task.getCreatedAt() != null && task.getCreatedAt().toLocalDate().equals(scanDate)) {
                    created++;
                }
            }
        }
        return created;
    }

    private boolean matchesFuelType(CrmCareRule rule, CustomerVehicle vehicle, Customer customer) {
        if ("ALL".equals(rule.getFuelType()) || rule.getFuelType() == null) {
            return true;
        }
        if (vehicle.getVehicleSkuId() == null) {
            return false;
        }
        return rule.getFuelType().equals(crmReferenceQuery.fuelType(
                rule.getTenantId(), vehicle.getVehicleSkuId()));
    }

    private Long resolveBrandId(long tenantId, Long vehicleSkuId) {
        if (vehicleSkuId == null) {
            return null;
        }
        return crmReferenceQuery.brandId(tenantId, vehicleSkuId);
    }

    private LocalDate computeDueDate(CrmCareRule rule, CustomerVehicle vehicle,
                                     Customer customer, LocalDate today) {
        return switch (rule.getCareType()) {
            case "FIRST_MAINTENANCE" -> {
                LocalDate target = null;
                if (vehicle.getDeliveredAt() != null && rule.getTriggerMonths() != null) {
                    target = vehicle.getDeliveredAt().toLocalDate().plusMonths(rule.getTriggerMonths());
                }
                if (rule.getTriggerKm() != null && vehicle.getAvgDailyKm() != null
                        && vehicle.getDeliveredAt() != null) {
                    LocalDate deliveredDate = vehicle.getDeliveredAt().toLocalDate();
                    long elapsedDays = Math.max(0, ChronoUnit.DAYS.between(deliveredDate, today));
                    double estimatedKm = vehicle.getAvgDailyKm().doubleValue() * elapsedDays;
                    if (estimatedKm >= rule.getTriggerKm()) {
                        target = today;
                    }
                }
                if (target == null) {
                    yield null;
                }
                LocalDate due = target.minusDays(rule.getAdvanceDays() == null ? 0 : rule.getAdvanceDays());
                yield due.isAfter(today.plusDays(30)) ? null : due;
            }
            case "REGULAR_MAINTENANCE" -> {
                LocalDate target = null;
                if (vehicle.getLastServiceAt() != null && rule.getTriggerMonths() != null) {
                    target = vehicle.getLastServiceAt().toLocalDate().plusMonths(rule.getTriggerMonths());
                }
                if (rule.getTriggerKm() != null && vehicle.getAvgDailyKm() != null
                        && vehicle.getLastServiceAt() != null) {
                    LocalDate lastDate = vehicle.getLastServiceAt().toLocalDate();
                    long elapsedDays = Math.max(0, ChronoUnit.DAYS.between(lastDate, today));
                    double estimatedKm = vehicle.getAvgDailyKm().doubleValue() * elapsedDays;
                    if (estimatedKm >= rule.getTriggerKm()) {
                        target = today;
                    }
                }
                if (target == null) {
                    yield null;
                }
                LocalDate due = target.minusDays(rule.getAdvanceDays() == null ? 0 : rule.getAdvanceDays());
                yield due.isAfter(today.plusDays(30)) ? null : due;
            }
            case "BIRTHDAY_CARE" -> {
                if (customer.getBirthday() == null) {
                    yield null;
                }
                LocalDate birthday = customer.getBirthday().withYear(today.getYear());
                LocalDate due = birthday.minusDays(rule.getAdvanceDays() == null ? 0 : rule.getAdvanceDays());
                yield due.isAfter(today.plusDays(30)) ? null : due;
            }
            default -> null;
        };
    }

    private String cycleKey(String careType, LocalDate due, CrmCareRule rule, LocalDate scanDate) {
        if ("BIRTHDAY_CARE".equals(careType)) {
            return String.valueOf(scanDate.getYear());
        }
        if ("FIRST_MAINTENANCE".equals(careType) || "REGULAR_MAINTENANCE".equals(careType)) {
            LocalDate target = due.plusDays(rule.getAdvanceDays() == null ? 0 : rule.getAdvanceDays());
            return YearMonth.from(target).toString();
        }
        return careType + "-" + due;
    }

    // ---------- Touch ----------

    public List<CrmTouchLog> listTouchLogs(Long customerId, Long careTaskId, String channel, String sendStatus) {
        TenantContext.CurrentUser current = TenantContext.require();
        LambdaQueryWrapper<CrmTouchLog> query = new LambdaQueryWrapper<CrmTouchLog>()
                .eq(CrmTouchLog::getTenantId, current.tenantId())
                .orderByDesc(CrmTouchLog::getId);
        if (current.hasRegionScope()) {
            List<Long> storeIds = current.permittedStoreIds();
            if (storeIds.isEmpty()) {
                query.eq(CrmTouchLog::getStoreId, -1L);
            } else {
                query.in(CrmTouchLog::getStoreId, storeIds);
            }
        } else if (!current.hasAllTenantScope()) {
            query.eq(CrmTouchLog::getStoreId, current.currentStoreId());
        }
        if (customerId != null) {
            query.eq(CrmTouchLog::getCustomerId, customerId);
        }
        if (careTaskId != null) {
            query.eq(CrmTouchLog::getCareTaskId, careTaskId);
        }
        if (channel != null && !channel.isBlank()) {
            query.eq(CrmTouchLog::getChannel, channel);
        }
        if (sendStatus != null && !sendStatus.isBlank()) {
            query.eq(CrmTouchLog::getSendStatus, sendStatus);
        }
        return touchLogMapper.selectList(query);
    }

    @Transactional
    public CrmTouchLog sendTouch(long taskId, TouchRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        CrmCareTask task = requireTask(current, taskId);
        requireTaskOperator(current, task);
        if (request.channel() == null || !TOUCH_CHANNELS.contains(request.channel())) {
            throw BizException.badRequest("Unsupported touch channel");
        }
        Customer customer = customerFacade.requireCustomer(task.getCustomerId());
        CrmTouchLog log = new CrmTouchLog();
        log.setId(IdWorker.getId());
        log.setTenantId(current.tenantId());
        log.setStoreId(task.getStoreId());
        log.setCareTaskId(task.getId());
        log.setCustomerId(task.getCustomerId());
        log.setCustomerVehicleId(task.getCustomerVehicleId());
        log.setChannel(request.channel());
        log.setTemplateCode(request.templateCode());
        log.setContentSummary(request.contentSummary());
        log.setCreatedAt(LocalDateTime.now());
        if (Boolean.TRUE.equals(customer.getDoNotDisturb())) {
            log.setSendStatus("BLOCKED_DND");
            log.setFailReason("Customer has enabled do-not-disturb");
            touchLogMapper.insert(log);
            auditService.record("WRITE", "CRM_TOUCH_BLOCKED", "CRM_TOUCH_LOG", log.getId(),
                    task.getTaskNo(), task.getVin(), "Touch blocked by DND", "SUCCESS");
            return log;
        }
        int freqDays = resolveFreqLimitDays(current.tenantId(), task);
        LocalDateTime threshold = LocalDateTime.now().minusDays(freqDays);
        Long recent = touchLogMapper.selectCount(new LambdaQueryWrapper<CrmTouchLog>()
                .eq(CrmTouchLog::getTenantId, current.tenantId())
                .eq(CrmTouchLog::getCustomerId, task.getCustomerId())
                .in(CrmTouchLog::getSendStatus, List.of("SENT", "DELIVERED"))
                .ge(CrmTouchLog::getSentAt, threshold));
        if (recent != null && recent > 0) {
            log.setSendStatus("BLOCKED_FREQ");
            log.setFailReason("Frequency limit reached within " + freqDays + " days");
            touchLogMapper.insert(log);
            auditService.record("WRITE", "CRM_TOUCH_BLOCKED", "CRM_TOUCH_LOG", log.getId(),
                    task.getTaskNo(), task.getVin(), "Touch blocked by frequency limit", "SUCCESS");
            return log;
        }
        CrmMessageProvider.SendResult result = messageProvider.send(
                new CrmMessageProvider.MessageCommand(current.tenantId(), task.getStoreId(),
                        task.getCustomerId(), request.channel(), request.templateCode(),
                        request.contentSummary(), log.getId()));
        log.setSendStatus(result.status());
        log.setExtMsgId(result.extMsgId());
        log.setFailReason(result.failReason());
        if ("SENT".equals(result.status()) || "DELIVERED".equals(result.status())) {
            log.setSentAt(LocalDateTime.now());
        }
        touchLogMapper.insert(log);
        auditService.record("WRITE", "CRM_TOUCH_SENT", "CRM_TOUCH_LOG", log.getId(),
                task.getTaskNo(), task.getVin(), "Touch sent: " + result.status(), "SUCCESS");
        return log;
    }

    private int resolveFreqLimitDays(long tenantId, CrmCareTask task) {
        Integer days = queryMapper.frequencyLimitDays(tenantId, task.getCareType(), task.getStoreId());
        return days == null ? 7 : days;
    }

    // ---------- Appointments ----------

    public List<CrmServiceAppointment> listAppointments(String status) {
        return listAppointments(status, null, null, null);
    }

    public List<CrmServiceAppointment> listAppointments(String status,
                                                        String timeField, String startDate, String endDate) {
        TenantContext.CurrentUser current = TenantContext.require();
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve(timeField, startDate, endDate, APPOINTMENT_TIME_FIELDS, "appointedAt");
        LambdaQueryWrapper<CrmServiceAppointment> query = new LambdaQueryWrapper<CrmServiceAppointment>()
                .eq(CrmServiceAppointment::getTenantId, current.tenantId())
                .orderByAsc(CrmServiceAppointment::getAppointedAt)
                .orderByDesc(CrmServiceAppointment::getId);
        if (current.hasRegionScope()) {
            List<Long> storeIds = current.permittedStoreIds();
            if (storeIds.isEmpty()) {
                query.eq(CrmServiceAppointment::getStoreId, -1L);
            } else {
                query.in(CrmServiceAppointment::getStoreId, storeIds);
            }
        } else if (!current.hasAllTenantScope()) {
            query.eq(CrmServiceAppointment::getStoreId, current.currentStoreId());
        }
        if (current.hasRole("SALES_CONSULTANT")
                && !current.hasAnyRole("SALES_MANAGER", "STORE_GM", "GROUP_ADMIN", "SERVICE_ADVISOR")) {
            query.eq(CrmServiceAppointment::getServiceAdvisorId, current.userId());
        }
        if (status != null && !status.isBlank()) {
            query.eq(CrmServiceAppointment::getStatus, status);
        }
        DocumentTimeQuery.Range range = resolved.range();
        if (range.hasBound()) {
            if ("createdAt".equals(resolved.timeField())) {
                query.ge(CrmServiceAppointment::getCreatedAt, range.startInclusive())
                        .lt(CrmServiceAppointment::getCreatedAt, range.endExclusive());
            } else {
                query.ge(CrmServiceAppointment::getAppointedAt, range.startInclusive())
                        .lt(CrmServiceAppointment::getAppointedAt, range.endExclusive());
            }
        }
        return appointmentMapper.selectList(query);
    }

    public CrmServiceAppointment appointmentDetail(long id) {
        TenantContext.CurrentUser current = TenantContext.require();
        return requireAppointment(current, id);
    }

    @Transactional
    public CrmServiceAppointment createAppointment(AppointmentRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("SERVICE_ADVISOR", "SALES_MANAGER", "STORE_GM", "GROUP_ADMIN",
                "SALES_CONSULTANT")) {
            throw BizException.forbidden("Current role cannot create appointments");
        }
        if (request.careTaskId() != null) {
            CrmCareTask task = requireTask(current, request.careTaskId());
            return createAppointmentInternal(task, request.appointedAt(), request.serviceType(),
                    request.remark(), current.userId());
        }
        if (request.customerId() == null || request.customerVehicleId() == null
                || request.vin() == null || request.vin().isBlank()) {
            throw BizException.badRequest("customerId, customerVehicleId and vin are required without careTaskId");
        }
        Customer customer = customerFacade.requireCustomer(request.customerId());
        CustomerVehicle vehicle = customerVehicleFacade.requireById(request.customerVehicleId());
        if (!java.util.Objects.equals(vehicle.getCustomerId(), customer.getId())
                || !vehicle.getVin().equalsIgnoreCase(request.vin().trim())) {
            throw BizException.badRequest("Customer vehicle does not match customer or VIN");
        }
        CrmServiceAppointment appointment = new CrmServiceAppointment();
        appointment.setId(IdWorker.getId());
        appointment.setTenantId(current.tenantId());
        appointment.setStoreId(current.currentStoreId());
        appointment.setApptNo("APPT-" + appointment.getId());
        appointment.setCareTaskId(null);
        appointment.setCustomerId(customer.getId());
        appointment.setCustomerVehicleId(vehicle.getId());
        appointment.setVin(vehicle.getVin());
        appointment.setPlateNo(null);
        appointment.setServiceAdvisorId(current.userId());
        appointment.setAppointedAt(requireFutureTime(request.appointedAt()));
        appointment.setServiceType(normalizeServiceType(request.serviceType()));
        appointment.setRemark(request.remark());
        appointment.setStatus("CONFIRMED");
        appointment.setCreatedAt(LocalDateTime.now());
        appointment.setUpdatedAt(LocalDateTime.now());
        appointmentMapper.insert(appointment);
        auditService.record("WRITE", "CRM_APPOINTMENT_CREATED", "CRM_APPOINTMENT", appointment.getId(),
                appointment.getApptNo(), appointment.getVin(),
                "Appointment created for " + appointment.getAppointedAt(), "SUCCESS");
        return appointment;
    }

    private CrmServiceAppointment createAppointmentInternal(CrmCareTask task, LocalDateTime appointedAt,
                                                             String serviceType, String remark,
                                                             long advisorId) {
        LocalDateTime normalizedTime = requireFutureTime(appointedAt);
        String type = normalizeServiceType(serviceType);
        Long active = appointmentMapper.selectCount(new LambdaQueryWrapper<CrmServiceAppointment>()
                .eq(CrmServiceAppointment::getTenantId, task.getTenantId())
                .eq(CrmServiceAppointment::getCareTaskId, task.getId())
                .in(CrmServiceAppointment::getStatus, List.of("CONFIRMED", "ARRIVED")));
        if (active != null && active > 0) {
            throw BizException.conflict("Task already has an active appointment");
        }
        CrmServiceAppointment appointment = new CrmServiceAppointment();
        appointment.setId(IdWorker.getId());
        appointment.setTenantId(task.getTenantId());
        appointment.setStoreId(task.getStoreId());
        appointment.setApptNo("APPT-" + appointment.getId());
        appointment.setCareTaskId(task.getId());
        appointment.setCustomerId(task.getCustomerId());
        appointment.setCustomerVehicleId(task.getCustomerVehicleId());
        appointment.setVin(task.getVin());
        appointment.setPlateNo(null);
        appointment.setServiceAdvisorId(advisorId);
        appointment.setAppointedAt(normalizedTime);
        appointment.setServiceType(type);
        appointment.setRemark(remark);
        appointment.setStatus("CONFIRMED");
        appointment.setCreatedAt(LocalDateTime.now());
        appointment.setUpdatedAt(LocalDateTime.now());
        appointmentMapper.insert(appointment);
        auditService.record("WRITE", "CRM_APPOINTMENT_CREATED", "CRM_APPOINTMENT", appointment.getId(),
                appointment.getApptNo(), appointment.getVin(),
                "Appointment created for " + appointment.getAppointedAt(), "SUCCESS");
        return appointment;
    }

    private LocalDateTime requireFutureTime(LocalDateTime appointedAt) {
        if (appointedAt == null || appointedAt.isBefore(LocalDateTime.now())) {
            throw BizException.badRequest("appointedAt must not be in the past");
        }
        return appointedAt;
    }

    private String normalizeServiceType(String serviceType) {
        String type = serviceType == null ? "MAINTENANCE" : serviceType;
        if (!List.of("MAINTENANCE", "REPAIR", "INSURANCE").contains(type)) {
            throw BizException.badRequest("Unsupported serviceType");
        }
        return type;
    }

    @Transactional
    public CrmServiceAppointment rescheduleAppointment(long id, RescheduleRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        CrmServiceAppointment appointment = requireAppointment(current, id);
        requireAppointmentOperator(current, appointment);
        if (!"CONFIRMED".equals(appointment.getStatus())) {
            throw BizException.conflict("Only CONFIRMED appointments can be rescheduled");
        }
        if (request.appointedAt() == null || request.appointedAt().isBefore(LocalDateTime.now())) {
            throw BizException.badRequest("appointedAt must not be in the past");
        }
        LocalDateTime previousTime = appointment.getAppointedAt();
        appointment.setAppointedAt(request.appointedAt());
        appointment.setUpdatedAt(LocalDateTime.now());
        appointmentMapper.updateById(appointment);
        auditService.record("WRITE", "CRM_APPOINTMENT_RESCHEDULED", "CRM_APPOINTMENT", id,
                appointment.getApptNo(), appointment.getVin(),
                "Appointment rescheduled from " + previousTime + " to " + appointment.getAppointedAt(),
                "SUCCESS", "NORMAL",
                List.of(AuditFieldDiff.of("appointedAt", "预约时间", previousTime, appointment.getAppointedAt())));
        return appointment;
    }

    @Transactional
    public CrmServiceAppointment cancelAppointment(long id) {
        TenantContext.CurrentUser current = TenantContext.require();
        CrmServiceAppointment appointment = requireAppointment(current, id);
        requireAppointmentOperator(current, appointment);
        if (!"CONFIRMED".equals(appointment.getStatus())) {
            throw BizException.conflict("Only CONFIRMED appointments can be cancelled");
        }
        appointment.setStatus("CANCELLED");
        appointment.setCancelledAt(LocalDateTime.now());
        appointment.setUpdatedAt(LocalDateTime.now());
        appointmentMapper.updateById(appointment);
        auditService.record("WRITE", "CRM_APPOINTMENT_CANCELLED", "CRM_APPOINTMENT", id,
                appointment.getApptNo(), appointment.getVin(), "Appointment cancelled", "SUCCESS",
                "NORMAL", List.of(AuditFieldDiff.of("status", "状态", "CONFIRMED", "CANCELLED")));
        return appointment;
    }

    @Transactional
    public CrmServiceAppointment markArrived(long id) {
        TenantContext.CurrentUser current = TenantContext.require();
        CrmServiceAppointment appointment = requireAppointment(current, id);
        requireAppointmentOperator(current, appointment);
        if (!"CONFIRMED".equals(appointment.getStatus())) {
            throw BizException.conflict("Only CONFIRMED appointments can be marked arrived");
        }
        appointment.setStatus("ARRIVED");
        appointment.setArrivedAt(LocalDateTime.now());
        appointment.setUpdatedAt(LocalDateTime.now());
        appointmentMapper.updateById(appointment);
        auditService.record("WRITE", "CRM_APPOINTMENT_ARRIVED", "CRM_APPOINTMENT", id,
                appointment.getApptNo(), appointment.getVin(), "Appointment marked arrived", "SUCCESS",
                "NORMAL", List.of(AuditFieldDiff.of("status", "状态", "CONFIRMED", "ARRIVED")));
        return appointment;
    }

    @Transactional
    public CrmServiceAppointment markNoShow(long id) {
        TenantContext.CurrentUser current = TenantContext.require();
        CrmServiceAppointment appointment = requireAppointment(current, id);
        requireAppointmentOperator(current, appointment);
        if (!"CONFIRMED".equals(appointment.getStatus())) {
            throw BizException.conflict("Only CONFIRMED appointments can be marked no-show");
        }
        appointment.setStatus("NO_SHOW");
        appointment.setUpdatedAt(LocalDateTime.now());
        appointmentMapper.updateById(appointment);
        auditService.record("WRITE", "CRM_APPOINTMENT_NO_SHOW", "CRM_APPOINTMENT", id,
                appointment.getApptNo(), appointment.getVin(), "Appointment marked no-show", "SUCCESS",
                "NORMAL", List.of(AuditFieldDiff.of("status", "状态", "CONFIRMED", "NO_SHOW")));
        return appointment;
    }

    // ---------- AppointmentLookup implementation ----------

    @Transactional
    public void markAppointmentArrived(long appointmentId, long receptionId) {
        TenantContext.CurrentUser current = TenantContext.require();
        CrmServiceAppointment appointment = requireAppointment(current, appointmentId);
        if (!"CONFIRMED".equals(appointment.getStatus())) {
            throw BizException.conflict("Appointment is not CONFIRMED");
        }
        appointment.setStatus("ARRIVED");
        appointment.setReceptionId(receptionId);
        appointment.setArrivedAt(LocalDateTime.now());
        appointment.setUpdatedAt(LocalDateTime.now());
        appointmentMapper.updateById(appointment);
    }

    public CrmServiceAppointment findAppointment(long appointmentId) {
        TenantContext.CurrentUser current = TenantContext.require();
        return requireAppointment(current, appointmentId);
    }

    // ---------- Helpers ----------

    private CrmCareTask requireTask(TenantContext.CurrentUser current, long taskId) {
        CrmCareTask task = taskMapper.selectById(taskId);
        if (task == null || !task.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Care task not found");
        }
        if (current.hasRegionScope()) {
            if (!current.permittedStoreIds().contains(task.getStoreId())) {
                throw BizException.notFound("Care task not found in the current store");
            }
        } else if (!current.hasAllTenantScope() && task.getStoreId() != current.currentStoreId()) {
            throw BizException.notFound("Care task not found in the current store");
        }
        return task;
    }

    private CrmServiceAppointment requireAppointment(TenantContext.CurrentUser current, long id) {
        CrmServiceAppointment appointment = appointmentMapper.selectById(id);
        if (appointment == null || !appointment.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Appointment not found");
        }
        if (current.hasRegionScope()) {
            if (!current.permittedStoreIds().contains(appointment.getStoreId())) {
                throw BizException.notFound("Appointment not found in the current store");
            }
        } else if (!current.hasAllTenantScope() && appointment.getStoreId() != current.currentStoreId()) {
            throw BizException.notFound("Appointment not found in the current store");
        }
        return appointment;
    }

    private void requireTaskOperator(TenantContext.CurrentUser current, CrmCareTask task) {
        if (current.hasAnyRole("SALES_MANAGER", "STORE_GM", "GROUP_ADMIN")) {
            return;
        }
        if (task.getAssigneeUserId() != null && task.getAssigneeUserId() == current.userId()) {
            return;
        }
        if (task.getAssigneeUserId() == null && current.hasAnyRole("SERVICE_ADVISOR", "SALES_CONSULTANT")) {
            return;
        }
        throw BizException.forbidden("Current user cannot operate this care task");
    }

    private void requireAppointmentOperator(TenantContext.CurrentUser current, CrmServiceAppointment appointment) {
        if (current.hasAnyRole("SALES_MANAGER", "STORE_GM", "GROUP_ADMIN", "SERVICE_ADVISOR")) {
            return;
        }
        if (appointment.getServiceAdvisorId() != null
                && appointment.getServiceAdvisorId() == current.userId()) {
            return;
        }
        throw BizException.forbidden("Current user cannot operate this appointment");
    }

    private Long pickAssignee(long tenantId, long storeId) {
        List<Long> candidates = storeStaffQuery.activeUserIdsByRole(tenantId, storeId, "SERVICE_ADVISOR");
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }
        Long existingCount = taskMapper.selectCount(new LambdaQueryWrapper<CrmCareTask>()
                .eq(CrmCareTask::getTenantId, tenantId)
                .eq(CrmCareTask::getStoreId, storeId)
                .isNotNull(CrmCareTask::getAssigneeUserId));
        int index = (int) ((existingCount == null ? 0 : existingCount) % candidates.size());
        return candidates.get(index);
    }

    private void requireActiveStaff(long tenantId, long storeId, long userId) {
        if (!storeStaffQuery.isActiveStaff(tenantId, storeId, userId)) {
            throw BizException.badRequest("Assignee is not active staff of the store");
        }
    }
}
