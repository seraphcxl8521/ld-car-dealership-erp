package com.ld.cardealer.hr.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.approval.api.ApprovalFacade;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.DocumentSort;
import com.ld.cardealer.common.DocumentTimeQuery;
import com.ld.cardealer.common.PageRequest;
import com.ld.cardealer.common.PageResult;
import com.ld.cardealer.hr.domain.HrEmployee;
import com.ld.cardealer.hr.domain.HrPerfPlan;
import com.ld.cardealer.hr.domain.HrPerfPlanItem;
import com.ld.cardealer.hr.domain.HrPerfReview;
import com.ld.cardealer.hr.domain.HrPerfReviewItem;
import com.ld.cardealer.hr.infrastructure.HrEmployeeMapper;
import com.ld.cardealer.hr.infrastructure.HrPerfPlanItemMapper;
import com.ld.cardealer.hr.infrastructure.HrPerfPlanMapper;
import com.ld.cardealer.hr.infrastructure.HrPerfReviewItemMapper;
import com.ld.cardealer.hr.infrastructure.HrPerfReviewMapper;
import com.ld.cardealer.hr.infrastructure.HrQueryMapper;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.audit.AuditFieldDiff;
import com.ld.cardealer.infra.export.DocumentExportService;
import com.ld.cardealer.infra.port.PerformanceMetricProvider;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class HrPerformanceService {

    public record PlanItemRequest(Long id, String itemCode, String itemName, String sourceType,
                                  String scoringMode, String direction, BigDecimal weight,
                                  BigDecimal defaultTarget, BigDecimal capScore,
                                  String deductionRuleJson, Integer sortOrder) {
    }

    public record PlanRequest(Long storeId, Long departmentId, String jobTitle, String planCode,
                              String planName, String periodType, Boolean enableSelfEval,
                              String gradeRulesJson, String status, List<PlanItemRequest> items) {
    }

    public record GenerateRequest(long planId, String periodKey, List<Long> employeeIds) {
    }

    public record SelfEvalRequest(BigDecimal selfEvalScore, String selfEvalComment) {
    }

    public record ManagerScoreRequest(List<ManualScore> manualScores) {
    }

    public record ManualScore(String itemCode, BigDecimal score, String comment) {
    }

    public record CalibrationRequest(String finalGrade, String reason) {
    }

    public record PlanView(HrPerfPlan plan, List<HrPerfPlanItem> items) {
    }

    public record ReviewView(HrPerfReview review, List<HrPerfReviewItem> items, HrEmployee employee,
                             HrPerfPlan plan) {
    }

    public record ReviewQuery(String periodKey, Long employeeId, String status, String keyword,
                              String timeField, String startDate, String endDate,
                              String sortField, String sortOrder, Boolean withTotal) {
        public ReviewQuery(String periodKey, Long employeeId, String status, String keyword,
                           String timeField, String startDate, String endDate) {
            this(periodKey, employeeId, status, keyword, timeField, startDate, endDate, null, null, null);
        }

        public ReviewQuery(String periodKey, Long employeeId, String status, String keyword,
                           String timeField, String startDate, String endDate,
                           String sortField, String sortOrder) {
            this(periodKey, employeeId, status, keyword, timeField, startDate, endDate,
                    sortField, sortOrder, null);
        }
    }

    private static final Map<String, SFunction<HrPerfReview, ?>> REVIEW_SORT_COLUMNS = Map.of(
            "review.reviewNo", HrPerfReview::getReviewNo,
            "review.periodKey", HrPerfReview::getPeriodKey,
            "review.storeId", HrPerfReview::getStoreId,
            "review.systemTotalScore", HrPerfReview::getSystemTotalScore,
            "review.systemGrade", HrPerfReview::getSystemGrade,
            "review.status", HrPerfReview::getStatus,
            "review.snapshotFrozen", HrPerfReview::getSnapshotFrozen);

    private record ReviewExportRow(HrPerfReview review, String employeeName) {
    }

    private static final Set<String> REVIEW_STATUSES =
            Set.of("DRAFT", "SELF_EVAL", "MANAGER_EVAL", "PENDING_APPROVAL", "CONFIRMED");

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String DEFAULT_GRADE_RULES =
            "[{\"grade\":\"S\",\"min\":95},{\"grade\":\"A\",\"min\":85},"
                    + "{\"grade\":\"B\",\"min\":75},{\"grade\":\"C\",\"min\":60},{\"grade\":\"D\",\"min\":0}]";

    private final HrPerfPlanMapper planMapper;
    private final HrPerfPlanItemMapper planItemMapper;
    private final HrPerfReviewMapper reviewMapper;
    private final HrPerfReviewItemMapper reviewItemMapper;
    private final HrEmployeeMapper employeeMapper;
    private final HrAttendanceService attendanceService;
    private final List<PerformanceMetricProvider> metricProviders;
    private final ApprovalFacade approvalFacade;
    private final AuditService auditService;
    private final HrAccessSupport accessSupport;
    private final HrQueryMapper queryMapper;
    private final DocumentExportService exportService;

    public HrPerformanceService(HrPerfPlanMapper planMapper, HrPerfPlanItemMapper planItemMapper,
                                HrPerfReviewMapper reviewMapper, HrPerfReviewItemMapper reviewItemMapper,
                                HrEmployeeMapper employeeMapper,
                                HrAttendanceService attendanceService,
                                List<PerformanceMetricProvider> metricProviders,
                                ApprovalFacade approvalFacade, AuditService auditService,
                                HrAccessSupport accessSupport, HrQueryMapper queryMapper,
                                DocumentExportService exportService) {
        this.planMapper = planMapper;
        this.planItemMapper = planItemMapper;
        this.reviewMapper = reviewMapper;
        this.reviewItemMapper = reviewItemMapper;
        this.employeeMapper = employeeMapper;
        this.attendanceService = attendanceService;
        this.metricProviders = metricProviders;
        this.approvalFacade = approvalFacade;
        this.auditService = auditService;
        this.accessSupport = accessSupport;
        this.queryMapper = queryMapper;
        this.exportService = exportService;
    }

    public List<PlanView> listPlans() {
        List<HrPerfPlan> plans = planMapper.selectList(new LambdaQueryWrapper<HrPerfPlan>()
                .orderByAsc(HrPerfPlan::getStoreId)
                .orderByAsc(HrPerfPlan::getId));
        List<PlanView> views = new ArrayList<>();
        for (HrPerfPlan plan : plans) {
            views.add(new PlanView(plan, itemsOf(plan.getId())));
        }
        return views;
    }

    public PlanView planDetail(long planId) {
        TenantContext.CurrentUser current = TenantContext.require();
        HrPerfPlan plan = requirePlan(current, planId);
        return new PlanView(plan, itemsOf(planId));
    }

    @Transactional
    public PlanView createPlan(PlanRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        accessSupport.requireHrAdmin(current);
        validatePlanRequest(request);
        long storeId = request.storeId() == null ? 0L : request.storeId();
        HrPerfPlan plan = new HrPerfPlan();
        plan.setId(IdWorker.getId());
        plan.setTenantId(current.tenantId());
        plan.setStoreId(storeId);
        plan.setDepartmentId(request.departmentId());
        plan.setJobTitle(blankToNull(request.jobTitle()));
        plan.setPlanCode(request.planCode().trim());
        plan.setPlanName(request.planName().trim());
        plan.setPeriodType(request.periodType().trim().toUpperCase());
        plan.setEnableSelfEval(Boolean.TRUE.equals(request.enableSelfEval()));
        plan.setGradeRulesJson(request.gradeRulesJson() == null || request.gradeRulesJson().isBlank()
                ? DEFAULT_GRADE_RULES : request.gradeRulesJson());
        plan.setStatus(request.status() == null || request.status().isBlank()
                ? "ACTIVE" : request.status().toUpperCase());
        plan.setCreatedBy(current.userId());
        planMapper.insert(plan);
        saveItems(current, plan, request.items());
        auditService.record("WRITE", "HR_PERF_PLAN_CREATED", "HR_PERF_PLAN", plan.getId(),
                plan.getPlanCode(), null, "Performance plan created: " + plan.getPlanName(), "SUCCESS");
        return new PlanView(plan, itemsOf(plan.getId()));
    }

    @Transactional
    public PlanView updatePlan(long planId, PlanRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        accessSupport.requireHrAdmin(current);
        HrPerfPlan plan = requirePlan(current, planId);
        validatePlanRequest(request);
        plan.setStoreId(request.storeId() == null ? plan.getStoreId() : request.storeId());
        plan.setDepartmentId(request.departmentId());
        plan.setJobTitle(blankToNull(request.jobTitle()));
        plan.setPlanName(request.planName().trim());
        plan.setPeriodType(request.periodType().trim().toUpperCase());
        plan.setEnableSelfEval(Boolean.TRUE.equals(request.enableSelfEval()));
        if (request.gradeRulesJson() != null && !request.gradeRulesJson().isBlank()) {
            plan.setGradeRulesJson(request.gradeRulesJson());
        }
        if (request.status() != null && !request.status().isBlank()) {
            plan.setStatus(request.status().toUpperCase());
        }
        planMapper.updateById(plan);
        planItemMapper.delete(new LambdaQueryWrapper<HrPerfPlanItem>()
                .eq(HrPerfPlanItem::getTenantId, current.tenantId())
                .eq(HrPerfPlanItem::getPlanId, planId));
        saveItems(current, plan, request.items());
        auditService.record("WRITE", "HR_PERF_PLAN_UPDATED", "HR_PERF_PLAN", plan.getId(),
                plan.getPlanCode(), null, "Performance plan updated", "SUCCESS");
        return new PlanView(plan, itemsOf(planId));
    }

    @Transactional
    public void deletePlan(long planId) {
        TenantContext.CurrentUser current = TenantContext.require();
        accessSupport.requireHrAdmin(current);
        HrPerfPlan plan = requirePlan(current, planId);
        Long reviewCount = reviewMapper.selectCount(new LambdaQueryWrapper<HrPerfReview>()
                .eq(HrPerfReview::getTenantId, current.tenantId())
                .eq(HrPerfReview::getPlanId, planId));
        if (reviewCount != null && reviewCount > 0) {
            plan.setStatus("INACTIVE");
            planMapper.updateById(plan);
        } else {
            planItemMapper.delete(new LambdaQueryWrapper<HrPerfPlanItem>()
                    .eq(HrPerfPlanItem::getTenantId, current.tenantId())
                    .eq(HrPerfPlanItem::getPlanId, planId));
            planMapper.deleteById(planId);
        }
        auditService.record("WRITE", "HR_PERF_PLAN_DELETED", "HR_PERF_PLAN", planId,
                plan.getPlanCode(), null,
                reviewCount != null && reviewCount > 0 ? "Plan deactivated due to existing reviews"
                        : "Performance plan deleted", "SUCCESS");
    }

    @Transactional
    public List<ReviewView> generateReviews(GenerateRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        accessSupport.requireHrManager(current);
        HrPerfPlan plan = requirePlan(current, request.planId());
        if (!"ACTIVE".equals(plan.getStatus())) {
            throw BizException.conflict("Performance plan is inactive");
        }
        DateRange range = periodRange(plan.getPeriodType(), request.periodKey());
        LambdaQueryWrapper<HrEmployee> query = new LambdaQueryWrapper<HrEmployee>()
                .eq(HrEmployee::getTenantId, current.tenantId())
                .ne(HrEmployee::getEmploymentStatus, "RESIGNED")
                .orderByAsc(HrEmployee::getId);
        if (plan.getStoreId() != 0L) {
            query.eq(HrEmployee::getStoreId, plan.getStoreId());
        }
        if (plan.getDepartmentId() != null) {
            query.eq(HrEmployee::getDepartmentId, plan.getDepartmentId());
        }
        if (plan.getJobTitle() != null && !plan.getJobTitle().isBlank()) {
            query.eq(HrEmployee::getJobTitle, plan.getJobTitle());
        }
        if (request.employeeIds() != null && !request.employeeIds().isEmpty()) {
            query.in(HrEmployee::getId, request.employeeIds());
        }
        List<HrEmployee> employees = employeeMapper.selectList(query);
        if (employees.isEmpty()) {
            throw BizException.conflict("No employees match the performance plan scope");
        }
        List<ReviewView> results = new ArrayList<>();
        for (HrEmployee employee : employees) {
            HrPerfReview existing = reviewMapper.selectOne(new LambdaQueryWrapper<HrPerfReview>()
                    .eq(HrPerfReview::getTenantId, current.tenantId())
                    .eq(HrPerfReview::getEmployeeId, employee.getId())
                    .eq(HrPerfReview::getPlanId, plan.getId())
                    .eq(HrPerfReview::getPeriodKey, request.periodKey()));
            if (existing != null) {
                results.add(reviewView(existing));
                continue;
            }
            if (!current.hasAllTenantScope()) {
                accessSupport.requireStoreInScope(current, employee.getStoreId());
            }
            HrPerfReview review = new HrPerfReview();
            long reviewId = IdWorker.getId();
            review.setId(reviewId);
            review.setTenantId(current.tenantId());
            review.setStoreId(employee.getStoreId());
            review.setDepartmentId(employee.getDepartmentId());
            review.setPlanId(plan.getId());
            review.setPeriodType(plan.getPeriodType());
            review.setPeriodKey(request.periodKey());
            review.setEmployeeId(employee.getId());
            review.setReviewNo("PR-" + reviewId);
            review.setStatus(Boolean.TRUE.equals(plan.getEnableSelfEval()) ? "SELF_EVAL" : "DRAFT");
            review.setSystemTotalScore(BigDecimal.ZERO);
            review.setSnapshotFrozen(false);
            reviewMapper.insert(review);
            createReviewItems(current, review, plan, employee, range);
            recalculate(review, plan);
            results.add(reviewView(review));
        }
        auditService.record("WRITE", "HR_PERF_REVIEWS_GENERATED", "HR_PERF_PLAN", plan.getId(),
                request.periodKey(), null, "Generated " + results.size() + " reviews", "SUCCESS");
        return results;
    }

    public static final java.util.Map<String, DocumentTimeQuery.Field> TIME_FIELDS = java.util.Map.of(
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME),
            "confirmedAt", new DocumentTimeQuery.Field("confirmedAt", "confirmed_at", DocumentTimeQuery.Kind.DATETIME));

    public PageResult<ReviewView> listReviews(PageRequest pageRequest, ReviewQuery filter) {
        TenantContext.CurrentUser current = TenantContext.require();
        DocumentTimeQuery.Resolved resolved = DocumentTimeQuery.resolve(
                filter.timeField(), filter.startDate(), filter.endDate(), TIME_FIELDS);
        boolean withTotal = filter.withTotal() == null || filter.withTotal();
        long total = 0L;
        if (withTotal) {
            LambdaQueryWrapper<HrPerfReview> countQuery = reviewQuery(current, filter, resolved);
            if (countQuery == null) {
                return PageResult.of(List.of(), 0L, pageRequest.page(), pageRequest.size());
            }
            total = nvl(reviewMapper.selectCount(countQuery));
        }
        List<ReviewView> views = new ArrayList<>();
        if (!withTotal || (total > 0 && pageRequest.offset() < total)) {
            LambdaQueryWrapper<HrPerfReview> pageQuery = reviewQuery(current, filter, resolved);
            if (pageQuery != null) {
                applyReviewSort(pageQuery, filter);
                List<HrPerfReview> reviews = reviewMapper.selectList(pageQuery
                        .last("LIMIT " + pageRequest.size() + " OFFSET " + pageRequest.offset()));
                for (HrPerfReview review : reviews) {
                    views.add(reviewView(review));
                }
            }
        }
        return PageResult.of(views, total, pageRequest.page(), pageRequest.size());
    }

    public ResponseEntity<StreamingResponseBody> exportReviews(ReviewQuery filter) {
        TenantContext.CurrentUser current = TenantContext.require();
        DocumentTimeQuery.Resolved resolved = DocumentTimeQuery.resolve(
                filter.timeField(), filter.startDate(), filter.endDate(), TIME_FIELDS);
        Map<String, Object> auditFilters = new LinkedHashMap<>();
        auditFilters.put("periodKey", filter.periodKey());
        auditFilters.put("employeeId", filter.employeeId());
        auditFilters.put("status", filter.status());
        auditFilters.put("keyword", filter.keyword());
        auditFilters.put("timeField", filter.timeField());
        auditFilters.put("startDate", filter.startDate());
        auditFilters.put("endDate", filter.endDate());
        return exportService.export("HR", "HR_PERF_REVIEW", "hr_performance_reviews", auditFilters,
                List.of("考核单号", "员工姓名", "周期类型", "周期键", "状态", "总分",
                        "系统定档", "最终定档", "创建时间", "确认时间"),
                (ReviewExportRow row) -> {
                    HrPerfReview review = row.review();
                    return List.of(
                            review.getReviewNo(),
                            row.employeeName() == null ? "" : row.employeeName(),
                            review.getPeriodType(),
                            review.getPeriodKey(),
                            review.getStatus(),
                            review.getSystemTotalScore() == null ? "" : review.getSystemTotalScore(),
                            review.getSystemGrade() == null ? "" : review.getSystemGrade(),
                            review.getFinalGrade() == null ? "" : review.getFinalGrade(),
                            review.getCreatedAt() == null ? "" : review.getCreatedAt(),
                            review.getConfirmedAt() == null ? "" : review.getConfirmedAt());
                },
                () -> {
                    LambdaQueryWrapper<HrPerfReview> query = reviewQuery(current, filter, resolved);
                    return query == null ? 0L : nvl(reviewMapper.selectCount(query));
                },
                (page, size) -> {
                    LambdaQueryWrapper<HrPerfReview> query = reviewQuery(current, filter, resolved);
                    if (query == null) {
                        return List.of();
                    }
                    applyReviewSort(query, filter);
                    List<HrPerfReview> reviews = reviewMapper.selectList(query
                            .last("LIMIT " + size + " OFFSET " + (long) (page - 1) * size));
                    List<Long> employeeIds = reviews.stream().map(HrPerfReview::getEmployeeId)
                            .distinct().toList();
                    Map<Long, String> names = new HashMap<>();
                    if (!employeeIds.isEmpty()) {
                        for (HrEmployee employee : employeeMapper.selectBatchIds(employeeIds)) {
                            names.put(employee.getId(), employee.getEmployeeName());
                        }
                    }
                    List<ReviewExportRow> rows = new ArrayList<>();
                    for (HrPerfReview review : reviews) {
                        rows.add(new ReviewExportRow(review, names.get(review.getEmployeeId())));
                    }
                    return rows;
                });
    }

    private static void applyReviewSort(LambdaQueryWrapper<HrPerfReview> wrapper, ReviewQuery filter) {
        DocumentSort.Spec sort = DocumentSort.resolve(filter.sortField(), filter.sortOrder(),
                REVIEW_SORT_COLUMNS.keySet());
        if (sort == null) {
            wrapper.orderByDesc(HrPerfReview::getCreatedAt).orderByDesc(HrPerfReview::getId);
        } else {
            wrapper.orderBy(true, sort.asc(), REVIEW_SORT_COLUMNS.get(sort.field()))
                    .orderBy(true, sort.asc(), HrPerfReview::getId);
        }
    }

    private LambdaQueryWrapper<HrPerfReview> reviewQuery(TenantContext.CurrentUser current,
                                                         ReviewQuery filter,
                                                         DocumentTimeQuery.Resolved resolved) {
        Set<String> statuses = PageRequest.parseStatuses(filter.status(), REVIEW_STATUSES);
        LambdaQueryWrapper<HrPerfReview> query = new LambdaQueryWrapper<HrPerfReview>()
                .eq(HrPerfReview::getTenantId, current.tenantId());
        if (filter.periodKey() != null && !filter.periodKey().isBlank()) {
            query.eq(HrPerfReview::getPeriodKey, filter.periodKey().trim());
        }
        if (statuses.size() == 1) {
            query.eq(HrPerfReview::getStatus, statuses.iterator().next());
        } else if (statuses.size() > 1) {
            query.in(HrPerfReview::getStatus, statuses);
        }
        DocumentTimeQuery.Range range = resolved.range();
        if (range.hasBound()) {
            if ("confirmedAt".equals(resolved.timeField())) {
                query.ge(HrPerfReview::getConfirmedAt, range.startInclusive())
                        .lt(HrPerfReview::getConfirmedAt, range.endExclusive());
            } else {
                query.ge(HrPerfReview::getCreatedAt, range.startInclusive())
                        .lt(HrPerfReview::getCreatedAt, range.endExclusive());
            }
        }
        if (filter.employeeId() != null) {
            if (accessSupport.isEmployeeSelf(current)) {
                HrEmployee self = selfEmployee(current);
                if (self == null || !self.getId().equals(filter.employeeId())) {
                    auditService.record("SENSITIVE_READ", "HR_ACCESS_DENIED", "HR_PERF_REVIEW", null,
                            String.valueOf(filter.employeeId()), null,
                            "Employee attempted to list another employee performance reviews", "FAIL");
                    throw BizException.forbidden("Employees can only view their own performance");
                }
            }
            query.eq(HrPerfReview::getEmployeeId, filter.employeeId());
        } else if (accessSupport.isEmployeeSelf(current)) {
            HrEmployee self = selfEmployee(current);
            if (self == null) {
                return null;
            }
            query.eq(HrPerfReview::getEmployeeId, self.getId());
        }
        if (filter.keyword() != null && !filter.keyword().isBlank()) {
            String pattern = "%" + filter.keyword().trim() + "%";
            List<Long> employeeIds = queryMapper.findEmployeeIdsByName(current.tenantId(), pattern);
            if (employeeIds.isEmpty()) {
                return null;
            }
            query.in(HrPerfReview::getEmployeeId, employeeIds);
        }
        return query;
    }

    private long nvl(Long value) {
        return value == null ? 0L : value;
    }

    public ReviewView reviewDetail(long reviewId) {
        TenantContext.CurrentUser current = TenantContext.require();
        HrPerfReview review = requireReview(current, reviewId);
        if (accessSupport.isEmployeeSelf(current)) {
            HrEmployee employee = employeeMapper.selectById(review.getEmployeeId());
            if (employee == null || !Long.valueOf(current.userId()).equals(employee.getUserId())) {
                auditService.record("SENSITIVE_READ", "HR_ACCESS_DENIED", "HR_PERF_REVIEW", reviewId,
                        review.getReviewNo(), null,
                        "Employee attempted to read another employee performance review", "FAIL");
                throw BizException.forbidden("Employees can only view their own performance");
            }
        } else {
            accessSupport.requireStoreInScope(current, review.getStoreId());
        }
        return reviewView(review);
    }

    @Transactional
    public ReviewView refreshMetrics(long reviewId) {
        TenantContext.CurrentUser current = TenantContext.require();
        accessSupport.requireHrManager(current);
        HrPerfReview review = requireReview(current, reviewId);
        accessSupport.requireStoreInScope(current, review.getStoreId());
        if (Boolean.TRUE.equals(review.getSnapshotFrozen())
                || List.of("PENDING_APPROVAL", "CONFIRMED").contains(review.getStatus())) {
            throw BizException.conflict("Submitted or confirmed performance review is frozen");
        }
        if (!List.of("DRAFT", "MANAGER_EVAL").contains(review.getStatus())) {
            throw BizException.conflict("Metrics can only be refreshed in DRAFT or MANAGER_EVAL");
        }
        HrPerfPlan plan = requirePlan(current, review.getPlanId());
        DateRange range = periodRange(review.getPeriodType(), review.getPeriodKey());
        HrEmployee employee = employeeMapper.selectById(review.getEmployeeId());
        List<HrPerfReviewItem> items = reviewItems(review.getId());
        Map<PerformanceMetricProvider.MetricCode, PerformanceMetricProvider.MetricValue> metrics =
                fetchBizMetrics(current.tenantId(), employee, review.getStoreId(), range, items);
        HrAttendanceService.AttendanceSummary summary = attendanceService.summarize(
                current.tenantId(), employee.getId(), range.start(), range.end());
        for (HrPerfReviewItem item : items) {
            if ("BIZ_AUTO".equals(item.getSourceType())) {
                applyBizMetric(item, metrics);
            } else if ("ATTENDANCE_AUTO".equals(item.getSourceType())) {
                applyAttendanceMetric(item, summary);
            }
            if (!"MANUAL".equals(item.getSourceType())) {
                computeItemScore(item);
            }
        }
        recalculate(review, plan);
        auditService.record("WRITE", "HR_PERF_METRICS_REFRESHED", "HR_PERF_REVIEW", reviewId,
                review.getReviewNo(), null, "Metrics refreshed", "SUCCESS");
        return reviewView(review);
    }

    @Transactional
    public ReviewView submitSelfEval(long reviewId, SelfEvalRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        HrPerfReview review = requireReview(current, reviewId);
        HrEmployee employee = employeeMapper.selectById(review.getEmployeeId());
        if (employee == null || !Long.valueOf(current.userId()).equals(employee.getUserId())) {
            throw BizException.forbidden("Only the employee can submit self evaluation");
        }
        HrPerfPlan plan = requirePlan(current, review.getPlanId());
        if (!Boolean.TRUE.equals(plan.getEnableSelfEval())) {
            throw BizException.conflict("Self evaluation is disabled for this plan");
        }
        if (!"SELF_EVAL".equals(review.getStatus())) {
            throw BizException.conflict("Review is not waiting for self evaluation");
        }
        if (request.selfEvalScore() != null) {
            if (request.selfEvalScore().compareTo(BigDecimal.ZERO) < 0
                    || request.selfEvalScore().compareTo(BigDecimal.valueOf(100)) > 0) {
                throw BizException.badRequest("selfEvalScore must be between 0 and 100");
            }
            review.setSelfEvalScore(request.selfEvalScore());
        }
        review.setSelfEvalComment(request.selfEvalComment());
        review.setStatus("MANAGER_EVAL");
        reviewMapper.updateById(review);
        auditService.record("WRITE", "HR_PERF_SELF_EVAL_SUBMITTED", "HR_PERF_REVIEW", reviewId,
                review.getReviewNo(), null, "Self evaluation submitted", "SUCCESS");
        return reviewView(review);
    }

    @Transactional
    public ReviewView managerScore(long reviewId, ManagerScoreRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "HR_ADMIN", "STORE_HR", "STORE_GM",
                "SALES_MANAGER", "AFTERSALES_MANAGER")) {
            throw BizException.forbidden("Current role cannot score performance reviews");
        }
        HrPerfReview review = requireReview(current, reviewId);
        accessSupport.requireStoreInScope(current, review.getStoreId());
        if (Boolean.TRUE.equals(review.getSnapshotFrozen())) {
            throw BizException.conflict("Performance review is frozen");
        }
        if (!List.of("DRAFT", "MANAGER_EVAL").contains(review.getStatus())) {
            throw BizException.conflict("Review is not in manager evaluation status");
        }
        HrPerfPlan plan = requirePlan(current, review.getPlanId());
        if ("DRAFT".equals(review.getStatus())) {
            review.setStatus("MANAGER_EVAL");
        }
        List<HrPerfReviewItem> items = reviewItems(review.getId());
        Map<String, ManualScore> scores = new LinkedHashMap<>();
        if (request.manualScores() != null) {
            for (ManualScore score : request.manualScores()) {
                if (score.itemCode() != null) {
                    scores.put(score.itemCode(), score);
                }
            }
        }
        for (HrPerfReviewItem item : items) {
            if ("MANUAL".equals(item.getSourceType())) {
                ManualScore manual = scores.get(item.getItemCode());
                if (manual != null) {
                    BigDecimal score = manual.score();
                    if (score == null || score.compareTo(BigDecimal.ZERO) < 0
                            || score.compareTo(BigDecimal.valueOf(100)) > 0) {
                        throw BizException.badRequest("Manual score must be between 0 and 100");
                    }
                    item.setActualValue(score);
                    item.setManualComment(manual.comment());
                    computeItemScore(item);
                }
            }
        }
        recalculate(review, plan);
        reviewMapper.updateById(review);
        auditService.record("WRITE", "HR_PERF_MANAGER_SCORED", "HR_PERF_REVIEW", reviewId,
                review.getReviewNo(), null,
                "Manager scored; total=" + review.getSystemTotalScore(), "SUCCESS");
        return reviewView(review);
    }

    @Transactional
    public ReviewView submitForApproval(long reviewId) {
        TenantContext.CurrentUser current = TenantContext.require();
        accessSupport.requireHrManager(current);
        HrPerfReview review = requireReview(current, reviewId);
        accessSupport.requireStoreInScope(current, review.getStoreId());
        if (!"MANAGER_EVAL".equals(review.getStatus())) {
            throw BizException.conflict("Only MANAGER_EVAL review can be submitted for approval");
        }
        List<HrPerfReviewItem> items = reviewItems(review.getId());
        boolean hasUnscoredManual = items.stream()
                .anyMatch(item -> "MANUAL".equals(item.getSourceType())
                        && (item.getActualValue() == null || item.getScore() == null));
        if (hasUnscoredManual && !current.hasAnyRole("GROUP_ADMIN", "HR_ADMIN")) {
            throw BizException.conflict("Manual score items must be scored before submitting");
        }
        HrPerfPlan plan = requirePlan(current, review.getPlanId());
        if (hasUnscoredManual) {
            for (HrPerfReviewItem item : items) {
                if ("MANUAL".equals(item.getSourceType()) && item.getScore() == null) {
                    item.setActualValue(BigDecimal.valueOf(100));
                    computeItemScore(item);
                }
            }
            recalculate(review, plan);
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("reviewNo", review.getReviewNo());
        summary.put("employeeId", review.getEmployeeId());
        summary.put("periodKey", review.getPeriodKey());
        summary.put("systemTotalScore", review.getSystemTotalScore());
        summary.put("systemGrade", review.getSystemGrade());
        summary.put("finalGrade", review.getFinalGrade() == null ? review.getSystemGrade() : review.getFinalGrade());
        ApprovalFacade.ApprovalResult approval = approvalFacade.request(
                new ApprovalFacade.ApprovalRequest(
                        "HR_PERFORMANCE", review.getId(), review.getReviewNo(),
                        "绩效定档审批 " + review.getReviewNo(), toJson(summary),
                        new LinkedHashMap<>(summary), "REJECT_PENDING", review.getStoreId()));
        review.setStatus("PENDING_APPROVAL");
        review.setApprovalInstanceId(approval.instanceId());
        review.setSnapshotFrozen(true);
        for (HrPerfReviewItem item : items) {
            item.setSnapshotFlag(true);
            reviewItemMapper.updateById(item);
        }
        reviewMapper.updateById(review);
        auditService.record("WRITE", "HR_PERF_APPROVAL_SUBMITTED", "HR_PERF_REVIEW", reviewId,
                review.getReviewNo(), null,
                "Submitted for approval; instance=" + approval.instanceId(), "SUCCESS");
        return reviewView(review);
    }

    @Transactional
    public ReviewView calibrate(long reviewId, CalibrationRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "HR_ADMIN", "STORE_GM")) {
            throw BizException.forbidden("Only HR_ADMIN or STORE_GM can calibrate grades");
        }
        HrPerfReview review = requireReview(current, reviewId);
        accessSupport.requireStoreInScope(current, review.getStoreId());
        if (!"PENDING_APPROVAL".equals(review.getStatus())) {
            throw BizException.conflict("Grade can only be calibrated while PENDING_APPROVAL");
        }
        if (request.finalGrade() == null || request.finalGrade().isBlank()
                || request.reason() == null || request.reason().isBlank()) {
            throw BizException.badRequest("finalGrade and reason are required");
        }
        String beforeGrade = review.getFinalGrade() == null ? review.getSystemGrade() : review.getFinalGrade();
        review.setFinalGrade(request.finalGrade().trim().toUpperCase());
        review.setCalibrationReason(request.reason().trim());
        reviewMapper.updateById(review);
        auditService.record("APPROVAL", "HR_PERF_GRADE_CALIBRATED", "HR_PERF_REVIEW", reviewId,
                review.getReviewNo(), null,
                "Calibrated to " + review.getFinalGrade() + "; reason=" + request.reason().trim(),
                "SUCCESS", "HIGH",
                List.of(AuditFieldDiff.of("finalGrade", "最终定档", beforeGrade, review.getFinalGrade()),
                        AuditFieldDiff.of("calibrationReason", "校准原因", null, request.reason().trim())));
        return reviewView(review);
    }

    @Transactional
    public void onApprovalCompleted(long tenantId, long reviewId, boolean approved) {
        TenantContext.CurrentUser current = TenantContext.require();
        HrPerfReview review = reviewMapper.selectById(reviewId);
        if (review == null || !review.getTenantId().equals(current.tenantId())) {
            return;
        }
        if (!"PENDING_APPROVAL".equals(review.getStatus())) {
            return;
        }
        if (approved) {
            review.setStatus("CONFIRMED");
            review.setSnapshotFrozen(true);
            if (review.getFinalGrade() == null || review.getFinalGrade().isBlank()) {
                review.setFinalGrade(review.getSystemGrade());
            }
            review.setConfirmedAt(LocalDateTime.now());
            review.setConfirmedBy(current.userId());
            for (HrPerfReviewItem item : reviewItems(reviewId)) {
                item.setSnapshotFlag(true);
                reviewItemMapper.updateById(item);
            }
            reviewMapper.updateById(review);
            auditService.record("APPROVAL", "HR_PERF_CONFIRMED", "HR_PERF_REVIEW", reviewId,
                    review.getReviewNo(), null,
                    "Performance review confirmed; finalGrade=" + review.getFinalGrade(), "SUCCESS");
        } else {
            review.setStatus("MANAGER_EVAL");
            review.setSnapshotFrozen(false);
            review.setApprovalInstanceId(null);
            reviewMapper.updateById(review);
            for (HrPerfReviewItem item : reviewItems(reviewId)) {
                item.setSnapshotFlag(false);
                reviewItemMapper.updateById(item);
            }
            auditService.record("APPROVAL", "HR_PERF_REJECTED", "HR_PERF_REVIEW", reviewId,
                    review.getReviewNo(), null,
                    "Performance review rejected; returned to MANAGER_EVAL", "SUCCESS");
        }
    }

    private void createReviewItems(TenantContext.CurrentUser current, HrPerfReview review,
                                   HrPerfPlan plan, HrEmployee employee, DateRange range) {
        List<HrPerfPlanItem> planItems = itemsOf(plan.getId());
        Map<PerformanceMetricProvider.MetricCode, PerformanceMetricProvider.MetricValue> metrics =
                fetchBizMetrics(current.tenantId(), employee, review.getStoreId(), range, List.of());
        HrAttendanceService.AttendanceSummary summary = attendanceService.summarize(
                current.tenantId(), employee.getId(), range.start(), range.end());
        for (HrPerfPlanItem planItem : planItems) {
            HrPerfReviewItem item = new HrPerfReviewItem();
            item.setId(IdWorker.getId());
            item.setTenantId(review.getTenantId());
            item.setStoreId(review.getStoreId());
            item.setReviewId(review.getId());
            item.setPlanItemId(planItem.getId());
            item.setItemCode(planItem.getItemCode());
            item.setItemName(planItem.getItemName());
            item.setSourceType(planItem.getSourceType());
            item.setScoringMode(planItem.getScoringMode());
            item.setDirection(planItem.getDirection());
            item.setWeight(planItem.getWeight());
            item.setTargetValue(planItem.getDefaultTarget());
            item.setCapScore(planItem.getCapScore());
            item.setSnapshotFlag(false);
            if ("BIZ_AUTO".equals(planItem.getSourceType())) {
                applyBizMetric(item, metrics);
            } else if ("ATTENDANCE_AUTO".equals(planItem.getSourceType())) {
                applyAttendanceMetric(item, summary);
            } else {
                item.setActualValue(BigDecimal.ZERO);
            }
            if (!"MANUAL".equals(planItem.getSourceType())) {
                computeItemScore(item);
            }
            reviewItemMapper.insert(item);
        }
    }

    private void applyBizMetric(HrPerfReviewItem item,
                                Map<PerformanceMetricProvider.MetricCode, PerformanceMetricProvider.MetricValue> metrics) {
        PerformanceMetricProvider.MetricCode code;
        try {
            code = PerformanceMetricProvider.MetricCode.valueOf(item.getItemCode());
        } catch (Exception ex) {
            item.setActualValue(BigDecimal.ZERO);
            item.setManualComment("Unsupported metric code");
            return;
        }
        PerformanceMetricProvider.MetricValue value = metrics.get(code);
        if (value == null) {
            item.setActualValue(BigDecimal.ZERO);
            item.setManualComment("No metric provider available");
        } else {
            item.setActualValue(value.value());
            item.setManualComment(value.note());
        }
    }

    private void applyAttendanceMetric(HrPerfReviewItem item,
                                       HrAttendanceService.AttendanceSummary summary) {
        switch (item.getItemCode().toUpperCase()) {
            case "ATTENDANCE_RATE" -> item.setActualValue(summary.attendanceRate());
            case "ATTENDANCE_LATE", "LATE_COUNT" -> item.setActualValue(BigDecimal.valueOf(summary.lateCount()));
            case "ATTENDANCE_EARLY_MISSING", "EARLY_LEAVE_MISSING_COUNT" ->
                    item.setActualValue(BigDecimal.valueOf(summary.earlyOrMissingCount()));
            case "ATTENDANCE_ABSENT", "ABSENT_DAYS" ->
                    item.setActualValue(BigDecimal.valueOf(summary.absentDays()));
            case "ATTENDANCE_SICK_LEAVE", "SICK_LEAVE_DAYS" -> item.setActualValue(summary.sickLeaveDays());
            default -> item.setActualValue(summary.attendanceRate());
        }
    }

    private void computeItemScore(HrPerfReviewItem item) {
        BigDecimal weight = item.getWeight() == null ? BigDecimal.ZERO : item.getWeight();
        BigDecimal actual = item.getActualValue() == null ? BigDecimal.ZERO : item.getActualValue();
        BigDecimal target = item.getTargetValue() == null ? BigDecimal.ZERO : item.getTargetValue();
        BigDecimal cap = item.getCapScore() == null ? new BigDecimal("120") : item.getCapScore();
        if ("DEDUCTION".equals(item.getScoringMode())) {
            BigDecimal perUnit = deductionPerUnit(item);
            BigDecimal deductionCap = deductionCap(item);
            BigDecimal deduction = perUnit.multiply(actual).min(deductionCap)
                    .max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
            item.setScore(BigDecimal.ZERO);
            item.setWeightedScore(BigDecimal.ZERO);
            item.setDeductionScore(deduction);
            return;
        }
        BigDecimal score;
        if ("MANUAL".equals(item.getSourceType())) {
            score = actual;
        } else if (target.compareTo(BigDecimal.ZERO) <= 0) {
            score = actual.compareTo(BigDecimal.ZERO) > 0 ? cap : BigDecimal.ZERO;
        } else if ("NEGATIVE".equals(item.getDirection())) {
            if (actual.compareTo(target) <= 0) {
                score = BigDecimal.valueOf(100);
            } else {
                BigDecimal excessRatio = actual.subtract(target)
                        .multiply(BigDecimal.valueOf(100))
                        .divide(target, 2, RoundingMode.HALF_UP);
                score = BigDecimal.valueOf(100).subtract(excessRatio).max(BigDecimal.ZERO);
            }
        } else {
            score = actual.multiply(BigDecimal.valueOf(100))
                    .divide(target, 2, RoundingMode.HALF_UP);
        }
        score = score.min(cap).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        item.setScore(score);
        item.setWeightedScore(score.multiply(weight)
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP));
        item.setDeductionScore(BigDecimal.ZERO);
    }

    private void recalculate(HrPerfReview review, HrPerfPlan plan) {
        List<HrPerfReviewItem> items = reviewItems(review.getId());
        BigDecimal weighted = items.stream()
                .map(item -> item.getWeightedScore() == null ? BigDecimal.ZERO : item.getWeightedScore())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal deductions = items.stream()
                .map(item -> item.getDeductionScore() == null ? BigDecimal.ZERO : item.getDeductionScore())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal total = weighted.subtract(deductions).max(BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);
        review.setSystemTotalScore(total);
        review.setSystemGrade(resolveGrade(plan.getGradeRulesJson(), total));
        if (review.getFinalGrade() == null || review.getFinalGrade().isBlank()) {
            review.setFinalGrade(review.getSystemGrade());
        }
        reviewMapper.updateById(review);
    }

    private Map<PerformanceMetricProvider.MetricCode, PerformanceMetricProvider.MetricValue> fetchBizMetrics(
            long tenantId, HrEmployee employee, long storeId, DateRange range,
            List<HrPerfReviewItem> items) {
        List<PerformanceMetricProvider.MetricCode> requested = new ArrayList<>();
        if (items.isEmpty()) {
            for (PerformanceMetricProvider provider : metricProviders) {
                requested.addAll(provider.supportedMetrics());
            }
        } else {
            for (HrPerfReviewItem item : items) {
                if (!"BIZ_AUTO".equals(item.getSourceType())) {
                    continue;
                }
                try {
                    requested.add(PerformanceMetricProvider.MetricCode.valueOf(item.getItemCode()));
                } catch (IllegalArgumentException ignored) {
                    // Unsupported code is reported on the review item.
                }
            }
        }
        Map<PerformanceMetricProvider.MetricCode, PerformanceMetricProvider.MetricValue> values = new LinkedHashMap<>();
        PerformanceMetricProvider.MetricQuery query = new PerformanceMetricProvider.MetricQuery(
                tenantId, employee.getId(), employee.getUserId(), storeId,
                range.start(), range.end(), range.periodKey());
        for (PerformanceMetricProvider provider : metricProviders) {
            List<PerformanceMetricProvider.MetricCode> supported = requested.stream()
                    .filter(provider.supportedMetrics()::contains)
                    .distinct().toList();
            if (supported.isEmpty()) {
                continue;
            }
            for (PerformanceMetricProvider.MetricValue value : provider.fetch(query, supported)) {
                values.put(value.code(), value);
            }
        }
        for (PerformanceMetricProvider.MetricCode code : requested) {
            values.putIfAbsent(code, PerformanceMetricProvider.MetricValue.zero(code, "No data"));
        }
        return values;
    }

    private void saveItems(TenantContext.CurrentUser current, HrPerfPlan plan,
                           List<PlanItemRequest> items) {
        int order = 1;
        for (PlanItemRequest request : items) {
            HrPerfPlanItem item = new HrPerfPlanItem();
            item.setId(IdWorker.getId());
            item.setTenantId(current.tenantId());
            item.setStoreId(plan.getStoreId());
            item.setPlanId(plan.getId());
            item.setItemCode(request.itemCode().trim());
            item.setItemName(request.itemName().trim());
            item.setSourceType(request.sourceType().trim().toUpperCase());
            item.setScoringMode(request.scoringMode() == null || request.scoringMode().isBlank()
                    ? "WEIGHTED" : request.scoringMode().trim().toUpperCase());
            item.setDirection(request.direction() == null || request.direction().isBlank()
                    ? "POSITIVE" : request.direction().trim().toUpperCase());
            item.setWeight(request.weight() == null ? BigDecimal.ZERO : request.weight());
            item.setDefaultTarget(request.defaultTarget());
            item.setCapScore(request.capScore() == null ? new BigDecimal("120") : request.capScore());
            item.setDeductionRuleJson(request.deductionRuleJson());
            item.setSortOrder(request.sortOrder() == null ? order : request.sortOrder());
            planItemMapper.insert(item);
            order++;
        }
    }

    private void validatePlanRequest(PlanRequest request) {
        if (request.planCode() == null || request.planCode().isBlank()
                || request.planName() == null || request.planName().isBlank()) {
            throw BizException.badRequest("planCode and planName are required");
        }
        if (!List.of("MONTHLY", "QUARTERLY").contains(
                request.periodType() == null ? "" : request.periodType().trim().toUpperCase())) {
            throw BizException.badRequest("periodType must be MONTHLY or QUARTERLY");
        }
        if (request.items() == null || request.items().isEmpty()) {
            throw BizException.badRequest("At least one plan item is required");
        }
        BigDecimal weightedSum = BigDecimal.ZERO;
        boolean hasWeighted = false;
        for (PlanItemRequest item : request.items()) {
            if (item.itemCode() == null || item.itemCode().isBlank()
                    || item.itemName() == null || item.itemName().isBlank()) {
                throw BizException.badRequest("Each plan item requires itemCode and itemName");
            }
            String source = item.sourceType() == null ? "" : item.sourceType().trim().toUpperCase();
            if (!List.of("BIZ_AUTO", "ATTENDANCE_AUTO", "MANUAL").contains(source)) {
                throw BizException.badRequest("Unsupported item sourceType: " + item.sourceType());
            }
            String mode = item.scoringMode() == null || item.scoringMode().isBlank()
                    ? "WEIGHTED" : item.scoringMode().trim().toUpperCase();
            if (!List.of("WEIGHTED", "DEDUCTION").contains(mode)) {
                throw BizException.badRequest("scoringMode must be WEIGHTED or DEDUCTION");
            }
            BigDecimal weight = item.weight() == null ? BigDecimal.ZERO : item.weight();
            if (weight.compareTo(BigDecimal.ZERO) < 0 || weight.compareTo(BigDecimal.valueOf(100)) > 0) {
                throw BizException.badRequest("weight must be between 0 and 100");
            }
            if ("WEIGHTED".equals(mode)) {
                hasWeighted = true;
                weightedSum = weightedSum.add(weight);
            } else if (weight.compareTo(BigDecimal.ZERO) != 0) {
                throw BizException.badRequest("DEDUCTION item weight must be 0");
            }
        }
        if (!hasWeighted || weightedSum.compareTo(BigDecimal.valueOf(100)) != 0) {
            throw BizException.badRequest("Weighted item weights must sum to 100");
        }
    }

    private String resolveGrade(String gradeRulesJson, BigDecimal total) {
        String json = gradeRulesJson == null || gradeRulesJson.isBlank() ? DEFAULT_GRADE_RULES : gradeRulesJson;
        try {
            JsonNode root = parseJson(json);
            String best = "D";
            BigDecimal bestMin = BigDecimal.valueOf(-1);
            for (JsonNode node : root) {
                BigDecimal min = new BigDecimal(node.path("min").asText("0"));
                if (total.compareTo(min) >= 0 && min.compareTo(bestMin) > 0) {
                    bestMin = min;
                    best = node.path("grade").asText("D");
                }
            }
            return best;
        } catch (Exception ex) {
            throw BizException.badRequest("gradeRulesJson is invalid");
        }
    }

    private BigDecimal deductionPerUnit(HrPerfReviewItem item) {
        HrPerfPlanItem planItem = planItemMapper.selectById(item.getPlanItemId());
        String rule = planItem == null ? null : planItem.getDeductionRuleJson();
        if (rule == null || rule.isBlank()) {
            return BigDecimal.ONE;
        }
        try {
            JsonNode node = parseJson(rule);
            return new BigDecimal(node.path("per_unit").asText("1"));
        } catch (Exception ex) {
            return BigDecimal.ONE;
        }
    }

    private BigDecimal deductionCap(HrPerfReviewItem item) {
        HrPerfPlanItem planItem = planItemMapper.selectById(item.getPlanItemId());
        String rule = planItem == null ? null : planItem.getDeductionRuleJson();
        if (rule == null || rule.isBlank()) {
            return new BigDecimal("20");
        }
        try {
            JsonNode node = parseJson(rule);
            return new BigDecimal(node.path("cap").asText("20"));
        } catch (Exception ex) {
            return new BigDecimal("20");
        }
    }

    private DateRange periodRange(String periodType, String periodKey) {
        if (periodKey == null || periodKey.isBlank()) {
            throw BizException.badRequest("periodKey is required");
        }
        if ("MONTHLY".equals(periodType)) {
            try {
                YearMonth month = YearMonth.parse(periodKey);
                return new DateRange(month.atDay(1), month.atEndOfMonth(), periodKey);
            } catch (Exception ex) {
                throw BizException.badRequest("Monthly periodKey must be YYYY-MM");
            }
        }
        if ("QUARTERLY".equals(periodType)) {
            if (!periodKey.matches("\\d{4}-Q[1-4]")) {
                throw BizException.badRequest("Quarterly periodKey must be YYYY-Qn");
            }
            int year = Integer.parseInt(periodKey.substring(0, 4));
            int quarter = Integer.parseInt(periodKey.substring(6));
            YearMonth start = YearMonth.of(year, (quarter - 1) * 3 + 1);
            YearMonth end = start.plusMonths(2);
            return new DateRange(start.atDay(1), end.atEndOfMonth(), periodKey);
        }
        throw BizException.badRequest("Unsupported periodType");
    }

    private List<HrPerfPlanItem> itemsOf(long planId) {
        return planItemMapper.selectList(new LambdaQueryWrapper<HrPerfPlanItem>()
                .eq(HrPerfPlanItem::getPlanId, planId)
                .orderByAsc(HrPerfPlanItem::getSortOrder)
                .orderByAsc(HrPerfPlanItem::getId));
    }

    private List<HrPerfReviewItem> reviewItems(long reviewId) {
        return reviewItemMapper.selectList(new LambdaQueryWrapper<HrPerfReviewItem>()
                .eq(HrPerfReviewItem::getReviewId, reviewId)
                .orderByAsc(HrPerfReviewItem::getCreatedAt)
                .orderByAsc(HrPerfReviewItem::getId));
    }

    private HrPerfPlan requirePlan(TenantContext.CurrentUser current, long planId) {
        HrPerfPlan plan = planMapper.selectById(planId);
        if (plan == null || !plan.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Performance plan not found");
        }
        if (!current.hasAllTenantScope() && plan.getStoreId() != 0L) {
            accessSupport.requireStoreInScope(current, plan.getStoreId());
        }
        return plan;
    }

    private HrPerfReview requireReview(TenantContext.CurrentUser current, long reviewId) {
        HrPerfReview review = accessSupport.withAllTenantScope(current,
                () -> reviewMapper.selectById(reviewId));
        if (review == null) {
            if (accessSupport.isEmployeeSelf(current)
                    && queryMapper.countPerfReview(current.tenantId(), reviewId) > 0) {
                auditService.record("SENSITIVE_READ", "HR_ACCESS_DENIED", "HR_PERF_REVIEW", reviewId,
                        null, null, "Employee attempted to read another employee performance review", "FAIL");
            }
            throw BizException.notFound("Performance review not found");
        }
        if (!review.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Performance review not found");
        }
        return review;
    }

    private ReviewView reviewView(HrPerfReview review) {
        HrEmployee employee = employeeMapper.selectById(review.getEmployeeId());
        HrPerfPlan plan = planMapper.selectById(review.getPlanId());
        return new ReviewView(review, reviewItems(review.getId()), employee, plan);
    }

    private HrEmployee selfEmployee(TenantContext.CurrentUser current) {
        return employeeMapper.selectOne(new LambdaQueryWrapper<HrEmployee>()
                .eq(HrEmployee::getTenantId, current.tenantId())
                .eq(HrEmployee::getUserId, current.userId())
                .last("LIMIT 1"));
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private JsonNode parseJson(String raw) throws Exception {
        JsonNode node = JSON.readTree(raw);
        while (node != null && node.isTextual()) {
            node = JSON.readTree(node.asText());
        }
        return node;
    }

    private String toJson(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize approval summary", ex);
        }
    }

    private record DateRange(LocalDate start, LocalDate end, String periodKey) {
    }
}
