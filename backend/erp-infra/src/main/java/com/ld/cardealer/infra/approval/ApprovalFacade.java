package com.ld.cardealer.infra.approval;

import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ApprovalFacade {

    private static final Set<String> ALLOWED_EXCEPTIONS = Set.of("FINANCE_BALANCE", "CERT_DEFERRED");
    private static final Pattern ROLE_PATTERN = Pattern.compile("\"role\"\\s*:\\s*\"([^\"]+)\"");

    public record Step(int step, String role) {
    }

    public record ApprovalResult(long instanceId, boolean approved, List<String> exceptionTypes) {
    }

    private final JdbcTemplate jdbcTemplate;
    private final AuditService auditService;

    public ApprovalFacade(JdbcTemplate jdbcTemplate, AuditService auditService) {
        this.jdbcTemplate = jdbcTemplate;
        this.auditService = auditService;
    }

    public ApprovalResult requestSpecialDelivery(long storeId, long orderId, String bizNo, String vin,
                                                 List<String> exceptionTypes) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (exceptionTypes == null || exceptionTypes.isEmpty()) {
            throw BizException.badRequest("At least one exception type is required");
        }
        if (!ALLOWED_EXCEPTIONS.containsAll(exceptionTypes)) {
            throw BizException.badRequest("Unsupported special delivery exception type");
        }
        Map<String, Object> rule = jdbcTemplate.queryForMap("""
                SELECT id, steps_json
                FROM apr_rule
                WHERE tenant_id = ? AND biz_type = 'SPECIAL_DELIVERY' AND status = 'ACTIVE'
                  AND (store_id = ? OR store_id = 0)
                ORDER BY CASE WHEN store_id = ? THEN 0 ELSE 1 END, priority ASC
                LIMIT 1
                """, current.tenantId(), storeId, storeId);
        long ruleId = ((Number) rule.get("id")).longValue();
        List<String> roles = parseRoles(rule.get("steps_json"));
        if (roles.size() < 2 || !roles.contains("STORE_GM") || !roles.contains("STORE_FINANCE")) {
            throw BizException.conflict("SPECIAL_DELIVERY rule must require STORE_GM and STORE_FINANCE");
        }
        long instanceId = com.baomidou.mybatisplus.core.toolkit.IdWorker.getId();
        String summary = "{\"exception_types\":[\"" + String.join("\",\"", exceptionTypes) + "\"]}";
        jdbcTemplate.update("""
                        INSERT INTO apr_instance
                        (id, tenant_id, store_id, biz_type, biz_id, biz_no, rule_id, applicant_id,
                         title, summary_json, current_step, total_steps, status, created_at)
                        VALUES (?, ?, ?, 'SPECIAL_DELIVERY', ?, ?, ?, ?, ?, ?, 0, ?, 'PENDING', ?)
                        """,
                instanceId, current.tenantId(), storeId, orderId, bizNo, ruleId, current.userId(),
                "交车特批 " + bizNo, summary, roles.size(), LocalDateTime.now());
        for (int i = 0; i < roles.size(); i++) {
            jdbcTemplate.update("""
                            INSERT INTO apr_task
                            (id, tenant_id, store_id, instance_id, step_no, action, created_at)
                            VALUES (?, ?, ?, ?, ?, 'PENDING', ?)
                            """,
                    com.baomidou.mybatisplus.core.toolkit.IdWorker.getId(), current.tenantId(),
                    storeId, instanceId, i + 1, LocalDateTime.now());
        }
        auditService.record("APPROVAL", "SPECIAL_DELIVERY_REQUESTED", "APR_INSTANCE", instanceId,
                bizNo, vin, "Requested special delivery approval: " + exceptionTypes, "SUCCESS");
        return new ApprovalResult(instanceId, false, exceptionTypes);
    }

    public List<ApprovalTaskView> pendingTasks(long instanceId) {
        TenantContext.CurrentUser current = TenantContext.require();
        return jdbcTemplate.query("""
                        SELECT id, instance_id, step_no, action, assignee_user_id, comment
                        FROM apr_task
                        WHERE tenant_id = ? AND instance_id = ?
                        ORDER BY step_no
                        """,
                (rs, rowNum) -> new ApprovalTaskView(
                        rs.getLong("id"), rs.getLong("instance_id"), rs.getInt("step_no"),
                        rs.getString("action"), rs.getObject("assignee_user_id", Long.class),
                        rs.getString("comment")),
                current.tenantId(), instanceId);
    }

    public record ApprovalTaskView(long id, long instanceId, int stepNo, String action,
                                   Long assigneeUserId, String comment) {
    }

    public void act(long instanceId, boolean approve, String comment) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> instance = jdbcTemplate.queryForMap("""
                SELECT id, tenant_id, store_id, status, current_step, total_steps, biz_id, biz_no
                FROM apr_instance WHERE id = ?
                """, instanceId);
        long instanceTenantId = ((Number) instance.get("tenant_id")).longValue();
        long instanceStoreId = ((Number) instance.get("store_id")).longValue();
        if (instanceTenantId != current.tenantId() || instanceStoreId != current.currentStoreId()) {
            throw BizException.notFound("Approval instance is not in the current store");
        }
        if (!"PENDING".equals(instance.get("status"))) {
            throw BizException.conflict("Approval instance is not pending");
        }
        int currentStep = ((Number) instance.get("current_step")).intValue();
        int nextStep = currentStep + 1;
        Map<String, Object> task = jdbcTemplate.queryForMap("""
                SELECT id, step_no FROM apr_task
                WHERE tenant_id = ? AND instance_id = ? AND step_no = ? AND action = 'PENDING'
                """, current.tenantId(), instanceId, nextStep);
        long orderId = ((Number) instance.get("biz_id")).longValue();
        String vin = jdbcTemplate.queryForObject(
                "SELECT vin FROM sal_order WHERE id = ?", String.class, orderId);
        String requiredRole = nextStep == 1 ? "STORE_GM" : "STORE_FINANCE";
        if (approve) {
            Long roleCount;
            if (nextStep == 1) {
                roleCount = jdbcTemplate.queryForObject("""
                        SELECT COUNT(*)
                        FROM sys_user_role ur
                        JOIN sys_role r ON r.id = ur.role_id AND r.tenant_id = ur.tenant_id
                        WHERE ur.tenant_id = ? AND ur.user_id = ? AND r.role_code = 'STORE_GM'
                          AND (ur.scope_store_id = 0 OR ur.scope_store_id = ?)
                        """, Long.class, current.tenantId(), current.userId(), instanceStoreId);
            } else {
                roleCount = jdbcTemplate.queryForObject("""
                        SELECT COUNT(*)
                        FROM sys_user_role ur
                        JOIN sys_role r ON r.id = ur.role_id AND r.tenant_id = ur.tenant_id
                        WHERE ur.tenant_id = ? AND ur.user_id = ?
                          AND r.role_code IN ('STORE_FINANCE', 'GROUP_FINANCE')
                          AND (ur.scope_store_id = 0 OR ur.scope_store_id = ?)
                        """, Long.class, current.tenantId(), current.userId(), instanceStoreId);
            }
            if (roleCount == null || roleCount == 0) {
                throw BizException.forbidden("Current step requires " + requiredRole);
            }
        }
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
        if (approve && finished) {
            jdbcTemplate.update("""
                    UPDATE sal_order SET status = 'DELIVERY_APPROVED'
                    WHERE tenant_id = ? AND id = ?
                      AND status IN ('SIGNED', 'DEPOSIT_PAID', 'FULL_PAID')
                    """, current.tenantId(), orderId);
        }
        auditService.record("APPROVAL", approve ? "SPECIAL_DELIVERY_APPROVED" : "SPECIAL_DELIVERY_REJECTED",
                "APR_INSTANCE", instanceId, String.valueOf(instance.get("biz_no")), vin,
                "Special delivery approval step " + nextStep, "SUCCESS");
    }

    public ApprovalResult findSpecialDelivery(long storeId, long orderId) {
        TenantContext.CurrentUser current = TenantContext.require();
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT id, status, summary_json
                FROM apr_instance
                WHERE tenant_id = ? AND store_id = ? AND biz_type = 'SPECIAL_DELIVERY' AND biz_id = ?
                ORDER BY created_at DESC
                """, current.tenantId(), storeId, orderId);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> row = rows.getFirst();
        String summary = text(row.get("summary_json"));
        List<String> exceptionTypes = new ArrayList<>();
        if (summary != null && summary.contains("FINANCE_BALANCE")) {
            exceptionTypes.add("FINANCE_BALANCE");
        }
        if (summary != null && summary.contains("CERT_DEFERRED")) {
            exceptionTypes.add("CERT_DEFERRED");
        }
        return new ApprovalResult(((Number) row.get("id")).longValue(),
                "APPROVED".equals(row.get("status")), exceptionTypes);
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

    private List<String> parseRoles(Object rawJson) {
        String normalized = text(rawJson);
        if (normalized == null) {
            return List.of();
        }
        normalized = normalized.trim();
        while (normalized.length() >= 2 && normalized.startsWith("\"") && normalized.endsWith("\"")) {
            normalized = normalized.substring(1, normalized.length() - 1)
                    .replace("\\\"", "\"").replace("\"\"", "\"");
        }
        normalized = normalized.replace("\\\"", "\"").replace("\"\"", "\"");
        List<String> roles = new ArrayList<>();
        Matcher matcher = ROLE_PATTERN.matcher(normalized);
        while (matcher.find()) {
            roles.add(matcher.group(1));
        }
        return roles;
    }
}
