package com.ld.cardealer.approval.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.approval.application.ApprovalConditionEvaluator;
import com.ld.cardealer.approval.domain.AprRule;
import com.ld.cardealer.approval.infrastructure.AprInstanceMapper;
import com.ld.cardealer.approval.infrastructure.AprRuleMapper;
import com.ld.cardealer.approval.infrastructure.AprTaskMapper;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.DocumentSort;
import com.ld.cardealer.common.DocumentTimeQuery;
import com.ld.cardealer.common.PageRequest;
import com.ld.cardealer.common.PageResult;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.export.DocumentExportService;
import com.ld.cardealer.infra.port.IamApprovalReferenceQuery;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

@Service
public class ApprovalFacade {

    private static final Set<String> ALLOWED_EXCEPTIONS = Set.of("FINANCE_BALANCE", "CERT_DEFERRED");
    private static final ObjectMapper JSON = new ObjectMapper();

    public record Step(int step, String role, Long userId) {
    }

    public record ApprovalTaskView(long id, long instanceId, int stepNo, String roleCode,
                                   String roleName, String action, Long assigneeUserId,
                                   String comment) {
    }

    public record ApprovalResult(long instanceId, boolean approved, String status,
                                 List<String> exceptionTypes, List<ApprovalTaskView> tasks) {
    }

    public record ApprovalRequest(String bizType, long bizId, String bizNo, String title,
                                  String summaryJson, Map<String, Object> facts,
                                  String duplicatePolicy, Long storeId) {
        public ApprovalRequest(String bizType, long bizId, String bizNo, String title,
                               String summaryJson, Map<String, Object> facts) {
            this(bizType, bizId, bizNo, title, summaryJson, facts, "REJECT_PENDING", null);
        }
    }

    public record ApprovalInstanceView(long instanceId, String status, String bizType, long bizId,
                                       String bizNo, String title, Object summary,
                                       int currentStep, int totalSteps, long applicantId,
                                       String createdAt, String finishedAt, String cancelReason,
                                       List<ApprovalTaskView> tasks) {
    }

    public record ApprovalQuery(String scope, String bizType, String status, String keyword,
                                String timeField, String startDate, String endDate,
                                String sortField, String sortOrder, Boolean withTotal) {
        public ApprovalQuery(String scope, String bizType, String status, String keyword,
                             String timeField, String startDate, String endDate) {
            this(scope, bizType, status, keyword, timeField, startDate, endDate, null, null, null);
        }

        public ApprovalQuery(String scope, String bizType, String status, String keyword,
                             String timeField, String startDate, String endDate,
                             String sortField, String sortOrder) {
            this(scope, bizType, status, keyword, timeField, startDate, endDate, sortField, sortOrder, null);
        }
    }

    private static final Set<String> SORT_FIELDS = Set.of(
            "title", "bizType", "bizNo", "status", "currentStep", "createdAt");

    private record ResolvedFilter(String bizType, Set<String> statuses, String keywordPattern,
                                  String timeColumn, LocalDateTime startInclusive,
                                  LocalDateTime endInclusive) {
    }

    private static final Set<String> APPROVAL_STATUSES =
            Set.of("PENDING", "APPROVED", "REJECTED", "CANCELLED");

    private final AprInstanceMapper instanceMapper;
    private final AprTaskMapper taskMapper;
    private final AprRuleMapper ruleMapper;
    private final IamApprovalReferenceQuery iamReferenceQuery;
    private final AuditService auditService;
    private final ApplicationEventPublisher eventPublisher;
    private final ApprovalConditionEvaluator conditionEvaluator;
    private final DocumentExportService exportService;
    private final Map<String, ApprovalGuard> guards;

    public ApprovalFacade(AprInstanceMapper instanceMapper, AprTaskMapper taskMapper,
                          AprRuleMapper ruleMapper, IamApprovalReferenceQuery iamReferenceQuery,
                          AuditService auditService,
                          ApplicationEventPublisher eventPublisher,
                          ApprovalConditionEvaluator conditionEvaluator,
                          List<ApprovalGuard> approvalGuards,
                          DocumentExportService exportService) {
        this.instanceMapper = instanceMapper;
        this.taskMapper = taskMapper;
        this.ruleMapper = ruleMapper;
        this.iamReferenceQuery = iamReferenceQuery;
        this.auditService = auditService;
        this.eventPublisher = eventPublisher;
        this.conditionEvaluator = conditionEvaluator;
        this.exportService = exportService;
        this.guards = (approvalGuards == null ? List.<ApprovalGuard>of() : approvalGuards)
                .stream()
                .collect(Collectors.toMap(ApprovalGuard::bizType, guard -> guard,
                        (first, ignored) -> first, LinkedHashMap::new));
    }

    @Transactional
    public ApprovalResult requestSpecialDelivery(long storeId, long orderId, String bizNo,
                                                 String vin, List<String> exceptionTypes) {
        if (exceptionTypes == null || exceptionTypes.isEmpty()) {
            throw BizException.badRequest("At least one exception type is required");
        }
        if (!ALLOWED_EXCEPTIONS.containsAll(exceptionTypes)) {
            throw BizException.badRequest("Unsupported special delivery exception type");
        }
        List<String> requested = new ArrayList<>(new LinkedHashSet<>(exceptionTypes));
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("exception_types", requested);
        summary.put("vin", vin == null ? "" : vin);
        ApprovalRequest request = new ApprovalRequest(
                "SPECIAL_DELIVERY", orderId, bizNo, "交车特批 " + bizNo,
                toJson(summary),
                Map.of("exception_types", requested, "vin", vin == null ? "" : vin),
                "REJECT_PENDING_OR_APPROVED", storeId);
        return requestInternal(request, steps -> {
            if (steps.size() < 2
                    || steps.getFirst().role() == null
                    || !"STORE_GM".equals(steps.getFirst().role())
                    || steps.get(1).role() == null
                    || !isFinanceRole(steps.get(1).role())) {
                throw BizException.conflict(
                        "SPECIAL_DELIVERY rule must require STORE_GM and a finance role");
            }
        });
    }

    @Transactional
    public ApprovalResult requestDiscount(long storeId, long woId, String woNo, long discountCents,
                                          String reason, String vin) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("discount_cents", discountCents);
        summary.put("reason", reason == null ? "" : reason);
        summary.put("vin", vin == null ? "" : vin);
        ApprovalRequest request = new ApprovalRequest(
                "AFTER_DISCOUNT", woId, woNo, "售后折让 " + woNo,
                toJson(summary),
                Map.of("amount_cents", discountCents),
                "REJECT_PENDING", storeId);
        return requestInternal(request, steps -> {
            if (steps.isEmpty()) {
                throw BizException.conflict("AFTER_DISCOUNT rule has no approval steps");
            }
        });
    }

    @Transactional
    public ApprovalResult request(ApprovalRequest request) {
        return requestInternal(request, steps -> {
        });
    }

    private ApprovalResult requestInternal(ApprovalRequest request, Consumer<List<Step>> validator) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (request.bizType() == null || request.bizType().isBlank()) {
            throw BizException.badRequest("bizType is required");
        }
        if (request.bizId() <= 0) {
            throw BizException.badRequest("bizId is required");
        }
        long storeId = request.storeId() == null ? current.currentStoreId() : request.storeId();
        String summaryJson = request.summaryJson() == null || request.summaryJson().isBlank()
                ? "{}" : request.summaryJson();
        validateJsonObject(summaryJson, "summaryJson");
        Map<String, Object> facts = new LinkedHashMap<>();
        if (request.facts() != null) {
            facts.putAll(request.facts());
        }
        facts.putIfAbsent("store_id", storeId);

        AprRule rule = matchRule(current.tenantId(), storeId, request.bizType(), facts);
        List<Step> steps = parseSteps(rule.stepsJson());
        if (steps.isEmpty()) {
            throw BizException.conflict(rule.bizType() + " approval rule has no approval steps");
        }
        validator.accept(steps);

        String policy = request.duplicatePolicy() == null ? "REJECT_PENDING" : request.duplicatePolicy();
        Map<String, Object> existing = instanceMapper.findLatestByBiz(
                current.tenantId(), storeId, request.bizType(), request.bizId());
        if (existing != null) {
            String status = text(existing.get("status"));
            if ("PENDING".equals(status) && !"ALLOW".equals(policy)) {
                throw BizException.conflict(request.bizType() + " approval is already pending");
            }
            if ("APPROVED".equals(status) && "REJECT_PENDING_OR_APPROVED".equals(policy)) {
                throw BizException.conflict(request.bizType() + " approval is already approved");
            }
        }

        long instanceId = IdWorker.getId();
        String title = request.title() == null || request.title().isBlank()
                ? request.bizType() + " " + (request.bizNo() == null ? "" : request.bizNo()) : request.title();
        LocalDateTime now = LocalDateTime.now();
        instanceMapper.insert(instanceId, current.tenantId(), storeId, request.bizType(),
                request.bizId(), request.bizNo(), rule.id(), current.userId(), title, summaryJson,
                steps.size(), now);
        for (Step step : steps) {
            Long roleId = null;
            Long targetUserId = null;
            if (step.role() != null && !step.role().isBlank()) {
                roleId = requireRoleId(current.tenantId(), step.role());
            } else if (step.userId() != null) {
                targetUserId = requireUserId(current.tenantId(), step.userId());
            } else {
                throw BizException.conflict("Approval step requires role or user_id");
            }
            taskMapper.insert(IdWorker.getId(), current.tenantId(), storeId, instanceId,
                    step.step(), roleId, targetUserId, now);
        }
        auditService.record("APPROVAL", "APPROVAL_REQUESTED", "APR_INSTANCE", instanceId,
                request.bizNo(), summaryText(summaryJson, "vin"),
                "Requested " + request.bizType() + " approval", "SUCCESS");
        return new ApprovalResult(instanceId, false, "PENDING",
                summaryList(summaryJson, "exception_types"), tasksInternal(instanceId));
    }

    public List<ApprovalTaskView> tasks(long instanceId) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> instance = requireInstance(current, instanceId);
        ensureVisible(current, instance);
        return tasksInternal(instanceId);
    }

    public List<ApprovalTaskView> pendingTasks(long instanceId) {
        return tasks(instanceId);
    }

    @Transactional
    public void act(long instanceId, boolean approve, String comment) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> instance = requireInstance(current, instanceId);
        ensureVisible(current, instance);
        if (!"PENDING".equals(text(instance.get("status")))) {
            throw BizException.conflict("Approval instance is not pending");
        }
        int currentStep = ((Number) instance.get("current_step")).intValue();
        int nextStep = currentStep + 1;
        List<Map<String, Object>> tasks = taskMapper.findPendingStep(
                current.tenantId(), instanceId, nextStep);
        if (tasks.isEmpty()) {
            throw BizException.conflict("Approval task is not pending");
        }
        Map<String, Object> task = tasks.getFirst();
        Long assigneeRoleId = task.get("assignee_role_id") == null ? null
                : ((Number) task.get("assignee_role_id")).longValue();
        Long targetUserId = task.get("assignee_user_id") == null ? null
                : ((Number) task.get("assignee_user_id")).longValue();
        long instanceStoreId = ((Number) instance.get("store_id")).longValue();
        if (assigneeRoleId != null) {
            IamApprovalReferenceQuery.RoleInfo role = iamReferenceQuery.role(
                    current.tenantId(), assigneeRoleId);
            String requiredRole = role == null ? null : role.roleCode();
            if (requiredRole == null || requiredRole.isBlank()) {
                throw BizException.conflict("Approval task has no configured role");
            }
            requireEligibleRole(current, requiredRole, instanceStoreId);
        } else if (targetUserId != null) {
            if (current.userId() != targetUserId) {
                throw BizException.forbidden("Approval task is assigned to another user");
            }
        } else {
            throw BizException.conflict("Approval task has no assignee");
        }
        if (approve) {
            long bizIdForGuard = ((Number) instance.get("biz_id")).longValue();
            ApprovalGuard guard = guards.get(text(instance.get("biz_type")));
            if (guard != null) {
                guard.beforeApprove(current.tenantId(), instanceStoreId,
                        text(instance.get("biz_type")), bizIdForGuard, instanceId);
            }
        }
        LocalDateTime now = LocalDateTime.now();
        taskMapper.updateAction(current.tenantId(), ((Number) task.get("id")).longValue(),
                approve ? "APPROVE" : "REJECT", comment, current.userId(), now);
        int totalSteps = ((Number) instance.get("total_steps")).intValue();
        boolean finished = !approve || nextStep >= totalSteps;
        String status = approve ? (finished ? "APPROVED" : "PENDING") : "REJECTED";
        instanceMapper.updateAfterAction(current.tenantId(), instanceId, nextStep, status,
                finished ? now : null, approve ? null : "REJECTED",
                approve ? null : current.userId(), now);
        long bizId = ((Number) instance.get("biz_id")).longValue();
        String bizNo = text(instance.get("biz_no"));
        String bizType = text(instance.get("biz_type"));
        String summary = text(instance.get("summary_json"));
        String vin = summaryText(summary, "vin");
        auditService.record("APPROVAL",
                approve ? "APPROVAL_STEP_APPROVED" : "APPROVAL_STEP_REJECTED",
                "APR_INSTANCE", instanceId, bizNo, vin,
                "Approval step " + nextStep + (approve ? " approved" : " rejected"), "SUCCESS");
        if (finished) {
            auditService.record("APPROVAL",
                    approve ? "APPROVAL_COMPLETED" : "APPROVAL_REJECTED",
                    "APR_INSTANCE", instanceId, bizNo, vin,
                    approve ? "Approval completed" : "Approval rejected", "SUCCESS");
            eventPublisher.publishEvent(new ApprovalCompletedEvent(
                    current.tenantId(), instanceStoreId, bizType, bizId, instanceId, bizNo, approve));
        }
    }

    @Transactional
    public ApprovalResult withdraw(long instanceId, String reason) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> instance = requireInstance(current, instanceId);
        ensureVisible(current, instance);
        if (((Number) instance.get("applicant_id")).longValue() != current.userId()) {
            throw BizException.forbidden("Only the applicant can withdraw this approval");
        }
        cancelInternal(current, instanceId, instance, "WITHDRAWN", reason, "APPROVAL_WITHDRAWN", true);
        return findByInstance(instanceId);
    }

    @Transactional
    public ApprovalResult cancel(long instanceId, String reason) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> instance = requireInstance(current, instanceId);
        ensureVisible(current, instance);
        if (((Number) instance.get("applicant_id")).longValue() != current.userId()
                && !current.hasRole("GROUP_ADMIN")) {
            throw BizException.forbidden("Current role cannot cancel this approval");
        }
        cancelInternal(current, instanceId, instance, "CANCELLED", reason, "APPROVAL_CANCELLED", false);
        return findByInstance(instanceId);
    }

    private void cancelInternal(TenantContext.CurrentUser current, long instanceId,
                                Map<String, Object> instance, String reasonCode, String reason,
                                String auditAction, boolean requireNoAction) {
        if (!"PENDING".equals(text(instance.get("status")))) {
            throw BizException.conflict("Approval instance is not pending");
        }
        if (requireNoAction) {
            Long approvedCount = taskMapper.countActed(current.tenantId(), instanceId);
            if (approvedCount != null && approvedCount > 0) {
                throw BizException.conflict("Approval has already started and cannot be withdrawn");
            }
        }
        LocalDateTime now = LocalDateTime.now();
        taskMapper.cancelPending(current.tenantId(), instanceId, now);
        instanceMapper.cancel(current.tenantId(), instanceId,
                reasonCode + (reason == null || reason.isBlank() ? "" : ":" + reason),
                current.userId(), now);
        auditService.record("APPROVAL", auditAction, "APR_INSTANCE", instanceId,
                text(instance.get("biz_no")), summaryText(text(instance.get("summary_json")), "vin"),
                "Approval " + reasonCode.toLowerCase() + " by " + current.userName(), "SUCCESS");
        eventPublisher.publishEvent(new ApprovalCompletedEvent(
                current.tenantId(), ((Number) instance.get("store_id")).longValue(),
                text(instance.get("biz_type")), ((Number) instance.get("biz_id")).longValue(),
                instanceId, text(instance.get("biz_no")), false));
    }

    public ApprovalResult findByBiz(String bizType, long bizId) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> row = instanceMapper.findLatestByBiz(
                current.tenantId(), current.currentStoreId(), bizType, bizId);
        if (row == null) {
            return null;
        }
        long id = ((Number) row.get("id")).longValue();
        String status = text(row.get("status"));
        return new ApprovalResult(id, "APPROVED".equals(status), status,
                summaryList(text(row.get("summary_json")), "exception_types"), tasksInternal(id));
    }

    public ApprovalResult findSpecialDelivery(long storeId, long orderId) {
        TenantContext.CurrentUser current = TenantContext.require();
        List<Map<String, Object>> rows = instanceMapper.findAllByBiz(
                current.tenantId(), storeId, "SPECIAL_DELIVERY", orderId);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> row = rows.getFirst();
        long id = ((Number) row.get("id")).longValue();
        String status = text(row.get("status"));
        return new ApprovalResult(id, "APPROVED".equals(status), status,
                summaryList(text(row.get("summary_json")), "exception_types"), tasksInternal(id));
    }

    public ApprovalInstanceView detail(long instanceId) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> instance = requireInstance(current, instanceId);
        ensureVisible(current, instance);
        return toView(instance, tasksInternal(instanceId));
    }

    public static final java.util.Map<String, DocumentTimeQuery.Field> TIME_FIELDS = java.util.Map.of(
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME),
            "finishedAt", new DocumentTimeQuery.Field("finishedAt", "finished_at", DocumentTimeQuery.Kind.DATETIME));

    public PageResult<ApprovalInstanceView> todo(PageRequest pageRequest, ApprovalQuery query) {
        TenantContext.CurrentUser current = TenantContext.require();
        ResolvedFilter filter = resolveFilter(query);
        if (!filter.statuses().isEmpty() && !filter.statuses().contains("PENDING")) {
            return PageResult.of(List.of(), 0L, pageRequest.page(), pageRequest.size());
        }
        List<AprInstanceMapper.RoleScopeParam> roleScopes = resolveTodoRoleScopes(current.tenantId(), current.userId());
        DocumentSort.Spec sort = DocumentSort.resolve(query.sortField(), query.sortOrder(), SORT_FIELDS);
        String sortField = DocumentSort.field(sort);
        boolean sortAsc = DocumentSort.asc(sort);
        boolean withTotal = query.withTotal() == null || query.withTotal();
        long total = withTotal
                ? nvl(instanceMapper.countTodo(current.tenantId(), current.userId(), roleScopes,
                        filter.bizType(), filter.keywordPattern(), filter.timeColumn(),
                        filter.startInclusive(), filter.endInclusive()))
                : 0L;
        List<ApprovalInstanceView> views = new ArrayList<>();
        if (!withTotal || (total > 0 && pageRequest.offset() < total)) {
            List<Map<String, Object>> rows = instanceMapper.pageTodo(current.tenantId(), current.userId(), roleScopes,
                    filter.bizType(), filter.keywordPattern(), filter.timeColumn(),
                    filter.startInclusive(), filter.endInclusive(),
                    pageRequest.size(), pageRequest.offset(), sortField, sortAsc);
            for (Map<String, Object> row : rows) {
                long id = ((Number) row.get("id")).longValue();
                views.add(toView(row, tasksInternal(id)));
            }
        }
        return PageResult.of(views, total, pageRequest.page(), pageRequest.size());
    }

    public PageResult<ApprovalInstanceView> mine(PageRequest pageRequest, ApprovalQuery query) {
        TenantContext.CurrentUser current = TenantContext.require();
        ResolvedFilter filter = resolveFilter(query);
        DocumentSort.Spec sort = DocumentSort.resolve(query.sortField(), query.sortOrder(), SORT_FIELDS);
        String sortField = DocumentSort.field(sort);
        boolean sortAsc = DocumentSort.asc(sort);
        boolean withTotal = query.withTotal() == null || query.withTotal();
        long total = withTotal
                ? nvl(instanceMapper.countMine(current.tenantId(), current.userId(),
                        filter.bizType(), filter.statuses(), filter.keywordPattern(), filter.timeColumn(),
                        filter.startInclusive(), filter.endInclusive()))
                : 0L;
        List<ApprovalInstanceView> views = new ArrayList<>();
        if (!withTotal || (total > 0 && pageRequest.offset() < total)) {
            List<Map<String, Object>> rows = instanceMapper.pageMine(current.tenantId(), current.userId(),
                    filter.bizType(), filter.statuses(), filter.keywordPattern(), filter.timeColumn(),
                    filter.startInclusive(), filter.endInclusive(),
                    pageRequest.size(), pageRequest.offset(), sortField, sortAsc);
            for (Map<String, Object> row : rows) {
                long id = ((Number) row.get("id")).longValue();
                views.add(toView(row, tasksInternal(id)));
            }
        }
        return PageResult.of(views, total, pageRequest.page(), pageRequest.size());
    }

    public ResponseEntity<StreamingResponseBody> export(ApprovalQuery query) {
        TenantContext.CurrentUser current = TenantContext.require();
        ResolvedFilter filter = resolveFilter(query);
        String scope = query.scope() == null ? "" : query.scope().trim().toLowerCase();
        DocumentSort.Spec sort = DocumentSort.resolve(query.sortField(), query.sortOrder(), SORT_FIELDS);
        String sortField = DocumentSort.field(sort);
        boolean sortAsc = DocumentSort.asc(sort);
        Map<String, Object> auditFilters = new LinkedHashMap<>();
        auditFilters.put("scope", scope.isEmpty() ? "all" : scope);
        auditFilters.put("bizType", filter.bizType());
        auditFilters.put("status", filter.statuses().isEmpty() ? null : String.join(",", filter.statuses()));
        auditFilters.put("keyword", query.keyword());
        auditFilters.put("timeField", query.timeField());
        auditFilters.put("startDate", query.startDate());
        auditFilters.put("endDate", query.endDate());
        List<String> headers = List.of("业务单号", "业务类型", "标题", "状态", "申请人ID",
                "当前步骤", "总步骤", "创建时间", "完成时间");
        if ("todo".equals(scope)) {
            boolean excludesPending = !filter.statuses().isEmpty() && !filter.statuses().contains("PENDING");
            List<AprInstanceMapper.RoleScopeParam> roleScopes = resolveTodoRoleScopes(current.tenantId(), current.userId());
            return exportService.export("APPROVAL", "APR_INSTANCE", "approvals", auditFilters, headers,
                    this::exportRow,
                    () -> excludesPending ? 0L : nvl(instanceMapper.countTodo(current.tenantId(),
                            current.userId(), roleScopes, filter.bizType(), filter.keywordPattern(),
                            filter.timeColumn(), filter.startInclusive(), filter.endInclusive())),
                    (page, size) -> excludesPending ? List.of() : instanceMapper.pageTodo(
                            current.tenantId(), current.userId(), roleScopes, filter.bizType(),
                            filter.keywordPattern(), filter.timeColumn(), filter.startInclusive(),
                            filter.endInclusive(), size, (long) (page - 1) * size, sortField, sortAsc));
        }
        if ("mine".equals(scope)) {
            return exportService.export("APPROVAL", "APR_INSTANCE", "approvals", auditFilters, headers,
                    this::exportRow,
                    () -> nvl(instanceMapper.countMine(current.tenantId(), current.userId(),
                            filter.bizType(), filter.statuses(), filter.keywordPattern(),
                            filter.timeColumn(), filter.startInclusive(), filter.endInclusive())),
                    (page, size) -> instanceMapper.pageMine(current.tenantId(), current.userId(),
                            filter.bizType(), filter.statuses(), filter.keywordPattern(),
                            filter.timeColumn(), filter.startInclusive(), filter.endInclusive(),
                            size, (long) (page - 1) * size, sortField, sortAsc));
        }
        return exportService.export("APPROVAL", "APR_INSTANCE", "approvals", auditFilters, headers,
                this::exportRow,
                () -> nvl(instanceMapper.countVisible(current.tenantId(), filter.bizType(),
                        filter.statuses(), filter.keywordPattern(), filter.timeColumn(),
                        filter.startInclusive(), filter.endInclusive())),
                (page, size) -> instanceMapper.pageVisible(current.tenantId(), filter.bizType(),
                        filter.statuses(), filter.keywordPattern(), filter.timeColumn(),
                        filter.startInclusive(), filter.endInclusive(), size, (long) (page - 1) * size,
                        sortField, sortAsc));
    }

    private List<?> exportRow(Map<String, Object> row) {
        return Arrays.asList(
                text(row.get("biz_no")),
                text(row.get("biz_type")),
                text(row.get("title")),
                text(row.get("status")),
                row.get("applicant_id") == null ? "" : row.get("applicant_id"),
                row.get("current_step") == null ? "" : row.get("current_step"),
                row.get("total_steps") == null ? "" : row.get("total_steps"),
                text(row.get("created_at")),
                text(row.get("finished_at")));
    }

    private ResolvedFilter resolveFilter(ApprovalQuery query) {
        DocumentTimeQuery.Resolved resolved = DocumentTimeQuery.resolve(
                query.timeField(), query.startDate(), query.endDate(), TIME_FIELDS);
        Set<String> statuses = PageRequest.parseStatuses(query.status(), APPROVAL_STATUSES);
        String bizType = query.bizType() == null || query.bizType().isBlank()
                ? null : query.bizType().trim();
        String keyword = query.keyword() == null || query.keyword().isBlank()
                ? null : "%" + query.keyword().trim() + "%";
        DocumentTimeQuery.Range range = resolved.range();
        String timeColumn = range.hasBound() ? resolved.field().column() : null;
        return new ResolvedFilter(bizType, statuses, keyword, timeColumn,
                range.startInclusive(), range.endExclusive());
    }

    private List<AprInstanceMapper.RoleScopeParam> resolveTodoRoleScopes(long tenantId, long userId) {
        List<IamApprovalReferenceQuery.UserRoleScope> userRoles = iamReferenceQuery.userRoles(tenantId, userId);
        if (userRoles == null || userRoles.isEmpty()) {
            return List.of();
        }
        Long storeFinanceRoleId = null;
        Set<AprInstanceMapper.RoleScopeParam> scopes = new LinkedHashSet<>();
        for (IamApprovalReferenceQuery.UserRoleScope ur : userRoles) {
            scopes.add(new AprInstanceMapper.RoleScopeParam(ur.roleId(), ur.scopeStoreId()));
            if ("GROUP_FINANCE".equals(ur.roleCode())) {
                if (storeFinanceRoleId == null) {
                    storeFinanceRoleId = iamReferenceQuery.roleIdByCode(tenantId, "STORE_FINANCE");
                }
                if (storeFinanceRoleId != null) {
                    scopes.add(new AprInstanceMapper.RoleScopeParam(storeFinanceRoleId, ur.scopeStoreId()));
                }
            }
        }
        return new ArrayList<>(scopes);
    }

    private long nvl(Long value) {
        return value == null ? 0L : value;
    }

    private ApprovalResult findByInstance(long instanceId) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> instance = requireInstance(current, instanceId);
        String status = text(instance.get("status"));
        return new ApprovalResult(instanceId, "APPROVED".equals(status), status,
                summaryList(text(instance.get("summary_json")), "exception_types"),
                tasksInternal(instanceId));
    }

    private ApprovalInstanceView toView(Map<String, Object> row, List<ApprovalTaskView> tasks) {
        return new ApprovalInstanceView(
                ((Number) row.get("id")).longValue(), text(row.get("status")),
                text(row.get("biz_type")), ((Number) row.get("biz_id")).longValue(),
                text(row.get("biz_no")), text(row.get("title")),
                parseJson(text(row.get("summary_json"))),
                row.get("current_step") == null ? 0 : ((Number) row.get("current_step")).intValue(),
                row.get("total_steps") == null ? 0 : ((Number) row.get("total_steps")).intValue(),
                ((Number) row.get("applicant_id")).longValue(),
                text(row.get("created_at")), text(row.get("finished_at")),
                text(row.get("cancel_reason")), tasks);
    }

    private AprRule matchRule(long tenantId, long storeId, String bizType, Map<String, Object> facts) {
        List<Map<String, Object>> rows = ruleMapper.match(tenantId, bizType, storeId);
        for (Map<String, Object> row : rows) {
            String condition = text(row.get("condition_json"));
            if (conditionEvaluator.matches(condition, facts)) {
                return new AprRule(((Number) row.get("id")).longValue(),
                        ((Number) row.get("tenant_id")).longValue(),
                        ((Number) row.get("store_id")).longValue(),
                        text(row.get("biz_type")), text(row.get("rule_name")), condition,
                        text(row.get("steps_json")), ((Number) row.get("priority")).intValue(),
                        text(row.get("status")), null);
            }
        }
        throw BizException.conflict(bizType + " approval rule is not configured for the current conditions");
    }

    private Map<String, Object> requireInstance(TenantContext.CurrentUser current, long instanceId) {
        Map<String, Object> row = instanceMapper.findById(current.tenantId(), instanceId);
        if (row == null) {
            throw BizException.notFound("Approval instance not found");
        }
        return row;
    }

    private void ensureVisible(TenantContext.CurrentUser current, Map<String, Object> instance) {
        long instanceStoreId = ((Number) instance.get("store_id")).longValue();
        if (!canAccessStore(current, instanceStoreId)) {
            throw BizException.notFound("Approval instance is not in the current store");
        }
    }

    private boolean canAccessStore(TenantContext.CurrentUser current, long storeId) {
        if (current.hasAllTenantScope()) {
            return true;
        }
        if (current.hasRegionScope()) {
            return current.permittedStoreIds().contains(storeId);
        }
        return storeId == current.currentStoreId();
    }

    private List<ApprovalTaskView> tasksInternal(long instanceId) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<Long, IamApprovalReferenceQuery.RoleInfo> roles = new java.util.HashMap<>();
        for (Map<String, Object> row : taskMapper.listViews(current.tenantId(), instanceId)) {
            Object roleId = row.get("assignee_role_id");
            if (roleId instanceof Number number) {
                roles.computeIfAbsent(number.longValue(),
                        id -> iamReferenceQuery.role(current.tenantId(), id));
            }
        }
        return taskMapper.listViews(current.tenantId(), instanceId).stream()
                .map(row -> {
                    IamApprovalReferenceQuery.RoleInfo role = row.get("assignee_role_id") instanceof Number number
                            ? roles.get(number.longValue()) : null;
                    return new ApprovalTaskView(
                            ((Number) row.get("id")).longValue(),
                            ((Number) row.get("instance_id")).longValue(),
                            ((Number) row.get("step_no")).intValue(),
                            role == null ? null : role.roleCode(),
                            role == null ? null : role.roleName(),
                            text(row.get("action")),
                            row.get("assignee_user_id") == null ? null
                                    : ((Number) row.get("assignee_user_id")).longValue(),
                            text(row.get("comment")));
                })
                .toList();
    }

    private void requireEligibleRole(TenantContext.CurrentUser current, String requiredRole, long storeId) {
        if (!isEligibleRole(current, requiredRole, storeId)) {
            throw BizException.forbidden("Current step requires " + requiredRole);
        }
    }

    private boolean isEligibleRole(TenantContext.CurrentUser current, String requiredRole, long storeId) {
        if (requiredRole == null || requiredRole.isBlank()) {
            return false;
        }
        List<String> eligibleRoleCodes = "STORE_FINANCE".equals(requiredRole)
                ? List.of("STORE_FINANCE", "GROUP_FINANCE")
                : List.of(requiredRole);
        for (IamApprovalReferenceQuery.UserRoleScope row
                : iamReferenceQuery.userRoles(current.tenantId(), current.userId())) {
            String code = row.roleCode();
            long scope = row.scopeStoreId();
            if (eligibleRoleCodes.contains(code) && (scope == 0 || scope == storeId)) {
                return true;
            }
        }
        return false;
    }

    private long requireRoleId(long tenantId, String roleCode) {
        Long id = iamReferenceQuery.roleIdByCode(tenantId, roleCode);
        if (id == null) {
            throw BizException.conflict("Approval role is not configured: " + roleCode);
        }
        return id;
    }

    private long requireUserId(long tenantId, long userId) {
        if (!iamReferenceQuery.userExists(tenantId, userId)) {
            throw BizException.conflict("Approval user is not configured: " + userId);
        }
        return userId;
    }

    public List<Step> parseSteps(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        try {
            JsonNode root = JSON.readTree(jsonText(raw));
            if (!root.isArray()) {
                throw BizException.badRequest("steps_json must be an array");
            }
            List<Step> steps = new ArrayList<>();
            for (JsonNode node : root) {
                int step = node.path("step").asInt(0);
                String role = node.hasNonNull("role") ? node.get("role").asText("") : null;
                Long userId = null;
                if (node.hasNonNull("user_id")) {
                    userId = node.get("user_id").asLong();
                } else if (node.hasNonNull("userId")) {
                    userId = node.get("userId").asLong();
                }
                if (step <= 0 || ((role == null || role.isBlank()) && userId == null)) {
                    throw BizException.badRequest("Each approval step requires step and role or user_id");
                }
                if (role != null && role.isBlank()) {
                    role = null;
                }
                if (role != null && userId != null) {
                    throw BizException.badRequest("Approval step cannot set both role and user_id");
                }
                steps.add(new Step(step, role, userId));
            }
            steps.sort(Comparator.comparingInt(Step::step));
            return steps;
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            throw BizException.badRequest("steps_json must be valid JSON");
        }
    }

    private void validateJsonObject(String raw, String field) {
        try {
            JsonNode node = JSON.readTree(jsonText(raw));
            if (node == null || !node.isObject()) {
                throw BizException.badRequest(field + " must be a JSON object");
            }
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            throw BizException.badRequest(field + " must be valid JSON");
        }
    }

    private String toJson(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize approval summary", ex);
        }
    }

    private Object parseJson(String raw) {
        if (raw == null || raw.isBlank()) {
            return Map.of();
        }
        try {
            return JSON.readTree(jsonText(raw));
        } catch (Exception ex) {
            return raw;
        }
    }

    private List<String> summaryList(String raw, String field) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        try {
            JsonNode node = JSON.readTree(jsonText(raw)).path(field);
            if (!node.isArray()) {
                return List.of();
            }
            List<String> values = new ArrayList<>();
            node.forEach(item -> {
                if (!item.asText("").isBlank()) {
                    values.add(item.asText());
                }
            });
            return values;
        } catch (Exception ex) {
            return List.of();
        }
    }

    private String summaryText(String raw, String field) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            String value = JSON.readTree(jsonText(raw)).path(field).asText("");
            return value.isBlank() ? null : value;
        } catch (Exception ex) {
            return null;
        }
    }

    private String text(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof byte[] bytes) {
            return new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
        }
        return value.toString();
    }

    private String jsonText(String raw) {
        String text = raw == null ? null : raw.trim();
        if (text == null) {
            return null;
        }
        if (text.startsWith("\"") && text.endsWith("\"")) {
            try {
                return JSON.readValue(text, String.class);
            } catch (Exception ignored) {
                return text;
            }
        }
        return text;
    }

    private boolean isFinanceRole(String role) {
        return "STORE_FINANCE".equals(role) || "GROUP_FINANCE".equals(role);
    }
}
