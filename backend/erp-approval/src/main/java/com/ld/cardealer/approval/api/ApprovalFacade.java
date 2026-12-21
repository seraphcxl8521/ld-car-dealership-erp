package com.ld.cardealer.approval.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.approval.application.ApprovalConditionEvaluator;
import com.ld.cardealer.approval.domain.AprRule;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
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

    public record PageResult<T>(List<T> items, long total, int page, int size) {
    }

    private final JdbcTemplate jdbcTemplate;
    private final AuditService auditService;
    private final ApplicationEventPublisher eventPublisher;
    private final ApprovalConditionEvaluator conditionEvaluator;
    private final Map<String, ApprovalGuard> guards;

    public ApprovalFacade(JdbcTemplate jdbcTemplate, AuditService auditService,
                          ApplicationEventPublisher eventPublisher,
                          ApprovalConditionEvaluator conditionEvaluator,
                          List<ApprovalGuard> approvalGuards) {
        this.jdbcTemplate = jdbcTemplate;
        this.auditService = auditService;
        this.eventPublisher = eventPublisher;
        this.conditionEvaluator = conditionEvaluator;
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
        List<Map<String, Object>> existing = jdbcTemplate.queryForList("""
                SELECT id, status
                FROM apr_instance
                WHERE tenant_id = ? AND store_id = ? AND biz_type = ? AND biz_id = ?
                ORDER BY created_at DESC, id DESC
                LIMIT 1
                """, current.tenantId(), storeId, request.bizType(), request.bizId());
        if (!existing.isEmpty()) {
            String status = text(existing.getFirst().get("status"));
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
        jdbcTemplate.update("""
                        INSERT INTO apr_instance
                        (id, tenant_id, store_id, biz_type, biz_id, biz_no, rule_id, applicant_id,
                         title, summary_json, current_step, total_steps, status, created_at, updated_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, 'PENDING', ?, ?)
                        """,
                instanceId, current.tenantId(), storeId, request.bizType(), request.bizId(),
                request.bizNo(), rule.id(), current.userId(), title, summaryJson, steps.size(),
                now, now);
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
            jdbcTemplate.update("""
                            INSERT INTO apr_task
                            (id, tenant_id, store_id, instance_id, step_no, assignee_role_id,
                             assignee_user_id, action, created_at, updated_at)
                            VALUES (?, ?, ?, ?, ?, ?, ?, 'PENDING', ?, ?)
                            """,
                    IdWorker.getId(), current.tenantId(), storeId, instanceId, step.step(),
                    roleId, targetUserId, now, now);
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
        List<Map<String, Object>> tasks = jdbcTemplate.queryForList("""
                SELECT t.id, t.step_no, t.assignee_role_id, t.assignee_user_id, r.role_code
                FROM apr_task t
                LEFT JOIN sys_role r ON r.id = t.assignee_role_id AND r.tenant_id = t.tenant_id
                WHERE t.tenant_id = ? AND t.instance_id = ? AND t.step_no = ?
                  AND t.action = 'PENDING'
                """, current.tenantId(), instanceId, nextStep);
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
            String requiredRole = text(task.get("role_code"));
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
        jdbcTemplate.update("""
                        UPDATE apr_task SET action = ?, comment = ?, assignee_user_id = ?,
                               acted_at = ?, updated_at = ?
                        WHERE tenant_id = ? AND id = ?
                        """,
                approve ? "APPROVE" : "REJECT", comment, current.userId(), now, now,
                current.tenantId(), ((Number) task.get("id")).longValue());
        int totalSteps = ((Number) instance.get("total_steps")).intValue();
        boolean finished = !approve || nextStep >= totalSteps;
        String status = approve ? (finished ? "APPROVED" : "PENDING") : "REJECTED";
        jdbcTemplate.update("""
                        UPDATE apr_instance
                        SET current_step = ?, status = ?, finished_at = ?, cancel_reason = ?,
                            cancelled_by = ?, updated_at = ?
                        WHERE tenant_id = ? AND id = ?
                        """,
                nextStep, status, finished ? now : null,
                approve ? null : "REJECTED",
                approve ? null : current.userId(), now, current.tenantId(), instanceId);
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
            Long approvedCount = jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM apr_task
                    WHERE tenant_id = ? AND instance_id = ? AND action IN ('APPROVE', 'REJECT')
                    """, Long.class, current.tenantId(), instanceId);
            if (approvedCount != null && approvedCount > 0) {
                throw BizException.conflict("Approval has already started and cannot be withdrawn");
            }
        }
        LocalDateTime now = LocalDateTime.now();
        jdbcTemplate.update("""
                        UPDATE apr_task SET action = 'CANCELLED', updated_at = ?
                        WHERE tenant_id = ? AND instance_id = ? AND action = 'PENDING'
                        """, now, current.tenantId(), instanceId);
        jdbcTemplate.update("""
                        UPDATE apr_instance
                        SET status = 'CANCELLED', cancel_reason = ?, cancelled_by = ?,
                            finished_at = ?, updated_at = ?
                        WHERE tenant_id = ? AND id = ?
                        """, reasonCode + (reason == null || reason.isBlank() ? "" : ":" + reason),
                current.userId(), now, now, current.tenantId(), instanceId);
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
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT id, status, summary_json
                FROM apr_instance
                WHERE tenant_id = ? AND store_id = ? AND biz_type = ? AND biz_id = ?
                ORDER BY created_at DESC, id DESC
                LIMIT 1
                """, current.tenantId(), current.currentStoreId(), bizType, bizId);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> row = rows.getFirst();
        long id = ((Number) row.get("id")).longValue();
        String status = text(row.get("status"));
        return new ApprovalResult(id, "APPROVED".equals(status), status,
                summaryList(text(row.get("summary_json")), "exception_types"), tasksInternal(id));
    }

    public ApprovalResult findSpecialDelivery(long storeId, long orderId) {
        TenantContext.CurrentUser current = TenantContext.require();
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT id, status, summary_json
                FROM apr_instance
                WHERE tenant_id = ? AND store_id = ? AND biz_type = 'SPECIAL_DELIVERY' AND biz_id = ?
                ORDER BY created_at DESC, id DESC
                """, current.tenantId(), storeId, orderId);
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

    public PageResult<ApprovalInstanceView> todo(int page, int size) {
        TenantContext.CurrentUser current = TenantContext.require();
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, Math.min(100, size));
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT i.id, i.store_id, i.tenant_id, i.biz_type, i.biz_id, i.biz_no,
                       i.rule_id, i.applicant_id, i.title, i.summary_json, i.current_step,
                       i.total_steps, i.status, i.cancel_reason, i.cancelled_by, i.finished_at,
                       i.created_at, i.updated_at,
                       t.id AS task_id, t.step_no, t.assignee_role_id, t.assignee_user_id,
                       r.role_code
                FROM apr_instance i
                JOIN apr_task t ON t.instance_id = i.id AND t.tenant_id = i.tenant_id
                LEFT JOIN sys_role r ON r.id = t.assignee_role_id AND r.tenant_id = t.tenant_id
                WHERE i.tenant_id = ? AND i.status = 'PENDING' AND t.action = 'PENDING'
                  AND t.step_no = i.current_step + 1
                ORDER BY i.created_at DESC, i.id DESC
                """, current.tenantId());
        Map<Long, List<Map<String, Object>>> grouped = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            long instanceStore = ((Number) row.get("store_id")).longValue();
            if (!canAccessStore(current, instanceStore)) {
                continue;
            }
            Long assigneeRoleId = row.get("assignee_role_id") == null ? null
                    : ((Number) row.get("assignee_role_id")).longValue();
            Long targetUserId = row.get("assignee_user_id") == null ? null
                    : ((Number) row.get("assignee_user_id")).longValue();
            boolean eligible;
            if (assigneeRoleId != null) {
                eligible = isEligibleRole(current, text(row.get("role_code")), instanceStore);
            } else {
                eligible = targetUserId != null && targetUserId == current.userId();
            }
            if (eligible) {
                grouped.computeIfAbsent(((Number) row.get("id")).longValue(), k -> new ArrayList<>()).add(row);
            }
        }
        List<ApprovalInstanceView> views = new ArrayList<>();
        for (Map.Entry<Long, List<Map<String, Object>>> entry : grouped.entrySet()) {
            Map<String, Object> row = entry.getValue().getFirst();
            views.add(toView(row, tasksInternal(entry.getKey())));
        }
        return page(views, safePage, safeSize);
    }

    public PageResult<ApprovalInstanceView> mine(int page, int size) {
        TenantContext.CurrentUser current = TenantContext.require();
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, Math.min(100, size));
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT id, store_id, tenant_id, biz_type, biz_id, biz_no, rule_id, applicant_id,
                       title, summary_json, current_step, total_steps, status, cancel_reason,
                       cancelled_by, finished_at, created_at, updated_at
                FROM apr_instance
                WHERE tenant_id = ? AND applicant_id = ?
                ORDER BY created_at DESC, id DESC
                """, current.tenantId(), current.userId());
        List<ApprovalInstanceView> views = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            long storeId = ((Number) row.get("store_id")).longValue();
            if (!canAccessStore(current, storeId)) {
                continue;
            }
            long id = ((Number) row.get("id")).longValue();
            views.add(toView(row, tasksInternal(id)));
        }
        return page(views, safePage, safeSize);
    }

    private PageResult<ApprovalInstanceView> page(List<ApprovalInstanceView> all, int page, int size) {
        int from = Math.min(all.size(), (page - 1) * size);
        int to = Math.min(all.size(), from + size);
        return new PageResult<>(all.subList(from, to), all.size(), page, size);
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
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT id, tenant_id, store_id, biz_type, rule_name, condition_json, steps_json,
                       priority, status, created_at
                FROM apr_rule
                WHERE tenant_id = ? AND biz_type = ? AND status = 'ACTIVE'
                  AND (store_id = ? OR store_id = 0)
                ORDER BY CASE WHEN store_id = ? THEN 0 ELSE 1 END, priority ASC, id ASC
                """, tenantId, bizType, storeId, storeId);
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
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT id, tenant_id, store_id, biz_type, biz_id, biz_no, rule_id, applicant_id,
                       title, summary_json, current_step, total_steps, status, cancel_reason,
                       cancelled_by, finished_at, created_at, updated_at
                FROM apr_instance
                WHERE tenant_id = ? AND id = ?
                """, current.tenantId(), instanceId);
        if (rows.isEmpty()) {
            throw BizException.notFound("Approval instance not found");
        }
        return rows.getFirst();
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
        return jdbcTemplate.query("""
                        SELECT t.id, t.instance_id, t.step_no, r.role_code, r.role_name,
                               t.action, t.assignee_user_id, t.comment
                        FROM apr_task t
                        LEFT JOIN sys_role r ON r.id = t.assignee_role_id AND r.tenant_id = t.tenant_id
                        WHERE t.tenant_id = ? AND t.instance_id = ?
                        ORDER BY t.step_no
                        """,
                (rs, rowNum) -> new ApprovalTaskView(
                        rs.getLong("id"), rs.getLong("instance_id"), rs.getInt("step_no"),
                        rs.getString("role_code"), rs.getString("role_name"),
                        rs.getString("action"),
                        rs.getObject("assignee_user_id", Long.class),
                        rs.getString("comment")),
                current.tenantId(), instanceId);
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
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT r.role_code, ur.scope_store_id
                FROM sys_user_role ur
                JOIN sys_role r ON r.id = ur.role_id AND r.tenant_id = ur.tenant_id
                WHERE ur.tenant_id = ? AND ur.user_id = ?
                """, current.tenantId(), current.userId());
        for (Map<String, Object> row : rows) {
            String code = text(row.get("role_code"));
            long scope = row.get("scope_store_id") == null ? 0
                    : ((Number) row.get("scope_store_id")).longValue();
            if (eligibleRoleCodes.contains(code) && (scope == 0 || scope == storeId)) {
                return true;
            }
        }
        return false;
    }

    private long requireRoleId(long tenantId, String roleCode) {
        List<Long> ids = jdbcTemplate.queryForList("""
                SELECT id FROM sys_role WHERE tenant_id = ? AND role_code = ? ORDER BY id LIMIT 1
                """, Long.class, tenantId, roleCode);
        if (ids.isEmpty()) {
            throw BizException.conflict("Approval role is not configured: " + roleCode);
        }
        return ids.getFirst();
    }

    private long requireUserId(long tenantId, long userId) {
        Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_user WHERE tenant_id = ? AND id = ?
                """, Long.class, tenantId, userId);
        if (count == null || count == 0) {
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
