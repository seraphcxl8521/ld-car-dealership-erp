package com.ld.cardealer.infra.approval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class ApprovalFacade {

    private static final Set<String> ALLOWED_EXCEPTIONS = Set.of("FINANCE_BALANCE", "CERT_DEFERRED");
    private static final ObjectMapper JSON = new ObjectMapper();

    public record Step(int step, String role) {
    }

    public record ApprovalTaskView(long id, long instanceId, int stepNo, String roleCode,
                                   String roleName, String action, Long assigneeUserId,
                                   String comment) {
    }

    public record ApprovalResult(long instanceId, boolean approved, String status,
                                 List<String> exceptionTypes, List<ApprovalTaskView> tasks) {
    }

    private final JdbcTemplate jdbcTemplate;
    private final AuditService auditService;
    private final ApplicationEventPublisher eventPublisher;

    public ApprovalFacade(JdbcTemplate jdbcTemplate, AuditService auditService,
                          ApplicationEventPublisher eventPublisher) {
        this.jdbcTemplate = jdbcTemplate;
        this.auditService = auditService;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public ApprovalResult requestSpecialDelivery(long storeId, long orderId, String bizNo,
                                                 String vin, List<String> exceptionTypes) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (exceptionTypes == null || exceptionTypes.isEmpty()) {
            throw BizException.badRequest("At least one exception type is required");
        }
        if (!ALLOWED_EXCEPTIONS.containsAll(exceptionTypes)) {
            throw BizException.badRequest("Unsupported special delivery exception type");
        }
        List<String> requested = new ArrayList<>(new LinkedHashSet<>(exceptionTypes));

        List<Map<String, Object>> rules = jdbcTemplate.queryForList("""
                SELECT id, steps_json
                FROM apr_rule
                WHERE tenant_id = ? AND biz_type = 'SPECIAL_DELIVERY' AND status = 'ACTIVE'
                  AND (store_id = ? OR store_id = 0)
                ORDER BY CASE WHEN store_id = ? THEN 0 ELSE 1 END, priority ASC
                LIMIT 1
                """, current.tenantId(), storeId, storeId);
        if (rules.isEmpty()) {
            throw BizException.conflict("SPECIAL_DELIVERY approval rule is not configured");
        }
        Map<String, Object> rule = rules.getFirst();
        List<Step> steps = parseSteps(rule.get("steps_json"));
        if (steps.size() < 2
                || !"STORE_GM".equals(steps.getFirst().role())
                || !isFinanceRole(steps.get(1).role())) {
            throw BizException.conflict(
                    "SPECIAL_DELIVERY rule must require STORE_GM and a finance role");
        }

        List<Map<String, Object>> existing = jdbcTemplate.queryForList("""
                SELECT id, status
                FROM apr_instance
                WHERE tenant_id = ? AND store_id = ? AND biz_type = 'SPECIAL_DELIVERY'
                  AND biz_id = ?
                ORDER BY created_at DESC, id DESC
                LIMIT 1
                """, current.tenantId(), storeId, orderId);
        if (!existing.isEmpty()) {
            String status = text(existing.getFirst().get("status"));
            if ("PENDING".equals(status)) {
                throw BizException.conflict("SPECIAL_DELIVERY approval is already pending");
            }
            if ("APPROVED".equals(status)) {
                throw BizException.conflict("SPECIAL_DELIVERY approval is already approved");
            }
        }

        long instanceId = IdWorker.getId();
        String summary = writeSummary(requested, vin);
        jdbcTemplate.update("""
                        INSERT INTO apr_instance
                        (id, tenant_id, store_id, biz_type, biz_id, biz_no, rule_id, applicant_id,
                         title, summary_json, current_step, total_steps, status, created_at)
                        VALUES (?, ?, ?, 'SPECIAL_DELIVERY', ?, ?, ?, ?, ?, ?, 0, ?, 'PENDING', ?)
                        """,
                instanceId, current.tenantId(), storeId, orderId, bizNo,
                ((Number) rule.get("id")).longValue(), current.userId(),
                "交车特批 " + bizNo, summary, steps.size(), LocalDateTime.now());
        for (Step step : steps) {
            long roleId = requireRoleId(current.tenantId(), step.role());
            jdbcTemplate.update("""
                            INSERT INTO apr_task
                            (id, tenant_id, store_id, instance_id, step_no, assignee_role_id,
                             action, created_at)
                            VALUES (?, ?, ?, ?, ?, ?, 'PENDING', ?)
                            """,
                    IdWorker.getId(), current.tenantId(), storeId, instanceId, step.step(),
                    roleId, LocalDateTime.now());
        }
        auditService.record("APPROVAL", "SPECIAL_DELIVERY_REQUESTED", "APR_INSTANCE", instanceId,
                bizNo, vin, "Requested special delivery approval: " + requested, "SUCCESS");
        return new ApprovalResult(instanceId, false, "PENDING", requested,
                tasksInternal(instanceId));
    }

    public List<ApprovalTaskView> tasks(long instanceId) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> instance = requireInstance(current, instanceId);
        long instanceStoreId = ((Number) instance.get("store_id")).longValue();
        if (instanceStoreId != current.currentStoreId()) {
            throw BizException.notFound("Approval instance is not in the current store");
        }
        return tasksInternal(instanceId);
    }

    public List<ApprovalTaskView> pendingTasks(long instanceId) {
        return tasks(instanceId);
    }

    @Transactional
    public void act(long instanceId, boolean approve, String comment) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> instance = requireInstance(current, instanceId);
        long instanceStoreId = ((Number) instance.get("store_id")).longValue();
        if (instanceStoreId != current.currentStoreId()) {
            throw BizException.notFound("Approval instance is not in the current store");
        }
        if (!"PENDING".equals(text(instance.get("status")))) {
            throw BizException.conflict("Approval instance is not pending");
        }
        int currentStep = ((Number) instance.get("current_step")).intValue();
        int nextStep = currentStep + 1;
        List<Map<String, Object>> tasks = jdbcTemplate.queryForList("""
                SELECT t.id, t.step_no, r.role_code
                FROM apr_task t
                LEFT JOIN sys_role r ON r.id = t.assignee_role_id AND r.tenant_id = t.tenant_id
                WHERE t.tenant_id = ? AND t.instance_id = ? AND t.step_no = ?
                  AND t.action = 'PENDING'
                """, current.tenantId(), instanceId, nextStep);
        if (tasks.isEmpty()) {
            throw BizException.conflict("Approval task is not pending");
        }
        Map<String, Object> task = tasks.getFirst();
        String requiredRole = text(task.get("role_code"));
        if (requiredRole == null || requiredRole.isBlank()) {
            throw BizException.conflict("Approval task has no configured role");
        }
        requireEligibleRole(current, requiredRole, instanceStoreId);
        jdbcTemplate.update("""
                        UPDATE apr_task SET action = ?, comment = ?, assignee_user_id = ?, acted_at = ?
                        WHERE id = ?
                        """,
                approve ? "APPROVE" : "REJECT", comment, current.userId(), LocalDateTime.now(),
                ((Number) task.get("id")).longValue());
        int totalSteps = ((Number) instance.get("total_steps")).intValue();
        boolean finished = !approve || nextStep >= totalSteps;
        jdbcTemplate.update("""
                        UPDATE apr_instance
                        SET current_step = ?, status = ?, finished_at = ?
                        WHERE id = ?
                        """,
                nextStep, approve ? (finished ? "APPROVED" : "PENDING") : "REJECTED",
                finished ? LocalDateTime.now() : null, instanceId);
        long orderId = ((Number) instance.get("biz_id")).longValue();
        String bizNo = text(instance.get("biz_no"));
        String vin = summaryText(instance.get("summary_json"), "vin");
        String bizType = text(instance.get("biz_type"));
        if (approve && finished) {
            eventPublisher.publishEvent(new ApprovalCompletedEvent(
                    current.tenantId(), instanceStoreId, bizType, orderId, instanceId, bizNo, true));
        } else if (!approve) {
            eventPublisher.publishEvent(new ApprovalCompletedEvent(
                    current.tenantId(), instanceStoreId, bizType, orderId, instanceId, bizNo, false));
        }
        String auditAction = "SPECIAL_DELIVERY".equals(bizType)
                ? (approve ? "SPECIAL_DELIVERY_APPROVED" : "SPECIAL_DELIVERY_REJECTED")
                : ((bizType == null ? "APPROVAL" : bizType) + (approve ? "_APPROVED" : "_REJECTED"));
        auditService.record("APPROVAL", auditAction,
                "APR_INSTANCE", instanceId, bizNo, vin,
                "Approval step " + nextStep + (approve ? " approved" : " rejected"),
                "SUCCESS");
    }

    @Transactional
    public ApprovalResult requestDiscount(long storeId, long woId, String woNo, long discountCents,
                                          String reason, String vin) {
        TenantContext.CurrentUser current = TenantContext.require();
        List<Map<String, Object>> rules = jdbcTemplate.queryForList("""
                SELECT id, steps_json
                FROM apr_rule
                WHERE tenant_id = ? AND biz_type = 'AFTER_DISCOUNT' AND status = 'ACTIVE'
                  AND (store_id = ? OR store_id = 0)
                ORDER BY CASE WHEN store_id = ? THEN 0 ELSE 1 END, priority ASC
                LIMIT 1
                """, current.tenantId(), storeId, storeId);
        if (rules.isEmpty()) {
            throw BizException.conflict("AFTER_DISCOUNT approval rule is not configured");
        }
        Map<String, Object> rule = rules.getFirst();
        List<Step> steps = parseSteps(rule.get("steps_json"));
        if (steps.isEmpty()) {
            throw BizException.conflict("AFTER_DISCOUNT rule has no approval steps");
        }
        List<Map<String, Object>> existing = jdbcTemplate.queryForList("""
                SELECT id, status
                FROM apr_instance
                WHERE tenant_id = ? AND store_id = ? AND biz_type = 'AFTER_DISCOUNT' AND biz_id = ?
                ORDER BY created_at DESC, id DESC
                LIMIT 1
                """, current.tenantId(), storeId, woId);
        if (!existing.isEmpty() && "PENDING".equals(text(existing.getFirst().get("status")))) {
            throw BizException.conflict("AFTER_DISCOUNT approval is already pending");
        }
        long instanceId = IdWorker.getId();
        String summary;
        try {
            summary = JSON.writeValueAsString(Map.of(
                    "discount_cents", discountCents,
                    "reason", reason == null ? "" : reason,
                    "vin", vin == null ? "" : vin));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize discount summary", ex);
        }
        jdbcTemplate.update("""
                        INSERT INTO apr_instance
                        (id, tenant_id, store_id, biz_type, biz_id, biz_no, rule_id, applicant_id,
                         title, summary_json, current_step, total_steps, status, created_at)
                        VALUES (?, ?, ?, 'AFTER_DISCOUNT', ?, ?, ?, ?, ?, ?, 0, ?, 'PENDING', ?)
                        """,
                instanceId, current.tenantId(), storeId, woId, woNo,
                ((Number) rule.get("id")).longValue(), current.userId(),
                "售后折让 " + woNo, summary, steps.size(), LocalDateTime.now());
        for (Step step : steps) {
            long roleId = requireRoleId(current.tenantId(), step.role());
            jdbcTemplate.update("""
                            INSERT INTO apr_task
                            (id, tenant_id, store_id, instance_id, step_no, assignee_role_id,
                             action, created_at)
                            VALUES (?, ?, ?, ?, ?, ?, 'PENDING', ?)
                            """,
                    IdWorker.getId(), current.tenantId(), storeId, instanceId, step.step(),
                    roleId, LocalDateTime.now());
        }
        auditService.record("APPROVAL", "AFTER_DISCOUNT_REQUESTED", "APR_INSTANCE", instanceId,
                woNo, vin, "Requested after-sales discount approval: " + discountCents, "SUCCESS");
        return new ApprovalResult(instanceId, false, "PENDING", List.of(), tasksInternal(instanceId));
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
        return new ApprovalResult(id, "APPROVED".equals(status), status, List.of(), tasksInternal(id));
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
                summaryList(row.get("summary_json"), "exception_types"), tasksInternal(id));
    }

    private Map<String, Object> requireInstance(TenantContext.CurrentUser current, long instanceId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT id, tenant_id, store_id, biz_type, biz_id, biz_no, status, current_step, total_steps,
                       summary_json
                FROM apr_instance
                WHERE tenant_id = ? AND id = ?
                """, current.tenantId(), instanceId);
        if (rows.isEmpty()) {
            throw BizException.notFound("Approval instance not found");
        }
        return rows.getFirst();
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

    private void requireEligibleRole(TenantContext.CurrentUser current, String requiredRole,
                                     long storeId) {
        List<String> eligibleRoleCodes = "STORE_FINANCE".equals(requiredRole)
                ? List.of("STORE_FINANCE", "GROUP_FINANCE")
                : List.of(requiredRole);
        String placeholders = String.join(",", eligibleRoleCodes.stream().map(role -> "?").toList());
        List<Object> args = new ArrayList<>();
        args.add(current.tenantId());
        args.add(current.userId());
        args.addAll(eligibleRoleCodes);
        args.add(storeId);
        Long roleCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM sys_user_role ur
                JOIN sys_role r ON r.id = ur.role_id AND r.tenant_id = ur.tenant_id
                WHERE ur.tenant_id = ? AND ur.user_id = ?
                  AND r.role_code IN (%s)
                  AND (ur.scope_store_id = 0 OR ur.scope_store_id = ?)
                """.formatted(placeholders), Long.class, args.toArray());
        if (roleCount == null || roleCount == 0) {
            throw BizException.forbidden("Current step requires " + requiredRole);
        }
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

    private List<Step> parseSteps(Object raw) {
        String normalized = jsonText(raw);
        if (normalized == null || normalized.isBlank()) {
            return List.of();
        }
        try {
            JsonNode root = JSON.readTree(normalized);
            if (!root.isArray()) {
                return List.of();
            }
            List<Step> steps = new ArrayList<>();
            for (JsonNode node : root) {
                int step = node.path("step").asInt(0);
                String role = node.path("role").asText("");
                if (step > 0 && !role.isBlank()) {
                    steps.add(new Step(step, role));
                }
            }
            steps.sort(Comparator.comparingInt(Step::step));
            return steps;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to parse approval steps", ex);
        }
    }

    private String writeSummary(List<String> exceptionTypes, String vin) {
        try {
            return JSON.writeValueAsString(Map.of(
                    "exception_types", exceptionTypes,
                    "vin", vin == null ? "" : vin));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize approval summary", ex);
        }
    }

    private List<String> summaryList(Object raw, String field) {
        String normalized = jsonText(raw);
        if (normalized == null || normalized.isBlank()) {
            return List.of();
        }
        try {
            JsonNode node = JSON.readTree(normalized).path(field);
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
            throw new IllegalStateException("Failed to parse approval summary", ex);
        }
    }

    private String summaryText(Object raw, String field) {
        String normalized = jsonText(raw);
        if (normalized == null || normalized.isBlank()) {
            return null;
        }
        try {
            String value = JSON.readTree(normalized).path(field).asText("");
            return value.isBlank() ? null : value;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to parse approval summary", ex);
        }
    }

    private String jsonText(Object value) {
        String text = text(value);
        if (text == null) {
            return null;
        }
        String normalized = text.trim();
        if (normalized.startsWith("\"") && normalized.endsWith("\"")) {
            try {
                normalized = JSON.readValue(normalized, String.class);
            } catch (Exception ignored) {
                // H2/MySQL drivers may already return plain JSON text.
            }
        }
        return normalized;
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

    private boolean isFinanceRole(String role) {
        return "STORE_FINANCE".equals(role) || "GROUP_FINANCE".equals(role);
    }
}
