package com.ld.cardealer.approval.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.approval.api.ApprovalFacade;
import com.ld.cardealer.approval.domain.AprRule;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class ApprovalRuleService {

    private static final ObjectMapper JSON = new ObjectMapper();

    public record RuleRequest(long storeId, String bizType, String ruleName,
                              String conditionJson, String stepsJson, Integer priority, String status) {
    }

    private final JdbcTemplate jdbcTemplate;
    private final AuditService auditService;
    private final ApprovalFacade approvalFacade;
    private final ApprovalConditionEvaluator conditionEvaluator;

    public ApprovalRuleService(JdbcTemplate jdbcTemplate, AuditService auditService,
                               ApprovalFacade approvalFacade,
                               ApprovalConditionEvaluator conditionEvaluator) {
        this.jdbcTemplate = jdbcTemplate;
        this.auditService = auditService;
        this.approvalFacade = approvalFacade;
        this.conditionEvaluator = conditionEvaluator;
    }

    public List<AprRule> listRules() {
        TenantContext.CurrentUser current = TenantContext.require();
        requireGroupAdmin(current);
        return jdbcTemplate.query("""
                        SELECT id, tenant_id, store_id, biz_type, rule_name, condition_json,
                               steps_json, priority, status, created_at
                        FROM apr_rule
                        WHERE tenant_id = ?
                        ORDER BY biz_type, store_id, priority, id
                        """,
                (rs, rowNum) -> new AprRule(rs.getLong("id"), rs.getLong("tenant_id"),
                        rs.getLong("store_id"), rs.getString("biz_type"), rs.getString("rule_name"),
                        rs.getString("condition_json"), rs.getString("steps_json"),
                        rs.getInt("priority"), rs.getString("status"),
                        rs.getTimestamp("created_at") == null ? null
                                : rs.getTimestamp("created_at").toLocalDateTime()),
                current.tenantId());
    }

    @Transactional
    public AprRule createRule(RuleRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireGroupAdmin(current);
        validateRule(current, request);
        long id = IdWorker.getId();
        LocalDateTime now = LocalDateTime.now();
        jdbcTemplate.update("""
                        INSERT INTO apr_rule
                        (id, tenant_id, store_id, biz_type, rule_name, condition_json, steps_json,
                         priority, status, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                id, current.tenantId(), request.storeId(), request.bizType(), request.ruleName(),
                blankToNull(request.conditionJson()), request.stepsJson(),
                request.priority() == null ? 0 : request.priority(),
                request.status() == null || request.status().isBlank() ? "ACTIVE" : request.status(),
                now);
        auditService.record("APPROVAL", "APPROVAL_RULE_CREATED", "APR_RULE", id,
                request.bizType(), null, "Approval rule created: " + request.ruleName(), "SUCCESS");
        return findRule(current.tenantId(), id);
    }

    @Transactional
    public AprRule updateRule(long id, RuleRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireGroupAdmin(current);
        AprRule existing = findRule(current.tenantId(), id);
        if (existing == null) {
            throw BizException.notFound("Approval rule not found");
        }
        validateRule(current, request);
        jdbcTemplate.update("""
                        UPDATE apr_rule
                        SET store_id = ?, biz_type = ?, rule_name = ?, condition_json = ?,
                            steps_json = ?, priority = ?, status = ?
                        WHERE tenant_id = ? AND id = ?
                        """,
                request.storeId(), request.bizType(), request.ruleName(),
                blankToNull(request.conditionJson()), request.stepsJson(),
                request.priority() == null ? 0 : request.priority(),
                request.status() == null || request.status().isBlank() ? existing.status() : request.status(),
                current.tenantId(), id);
        auditService.record("APPROVAL", "APPROVAL_RULE_UPDATED", "APR_RULE", id,
                request.bizType(), null, "Approval rule updated: " + request.ruleName(), "SUCCESS");
        return findRule(current.tenantId(), id);
    }

    private void validateRule(TenantContext.CurrentUser current, RuleRequest request) {
        if (request.bizType() == null || request.bizType().isBlank()) {
            throw BizException.badRequest("biz_type is required");
        }
        if (request.ruleName() == null || request.ruleName().isBlank()) {
            throw BizException.badRequest("rule_name is required");
        }
        if (request.storeId() < 0) {
            throw BizException.badRequest("store_id must be 0 or a valid store id");
        }
        if (request.storeId() > 0) {
            Long storeCount = jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM sys_store WHERE tenant_id = ? AND id = ?
                    """, Long.class, current.tenantId(), request.storeId());
            if (storeCount == null || storeCount == 0) {
                throw BizException.badRequest("store_id is not in the current tenant");
            }
        }
        if (request.priority() != null && request.priority() < 0) {
            throw BizException.badRequest("priority must be non-negative");
        }
        if (request.status() != null && !request.status().isBlank()
                && !List.of("ACTIVE", "INACTIVE").contains(request.status())) {
            throw BizException.badRequest("status must be ACTIVE or INACTIVE");
        }
        conditionEvaluator.validate(request.conditionJson());
        List<ApprovalFacade.Step> steps = approvalFacade.parseSteps(request.stepsJson());
        if (steps.isEmpty()) {
            throw BizException.badRequest("steps_json must contain at least one step");
        }
        for (ApprovalFacade.Step step : steps) {
            if (step.role() != null) {
                Long count = jdbcTemplate.queryForObject("""
                        SELECT COUNT(*) FROM sys_role WHERE tenant_id = ? AND role_code = ?
                        """, Long.class, current.tenantId(), step.role());
                if (count == null || count == 0) {
                    throw BizException.badRequest("Unknown approval role: " + step.role());
                }
            }
            if (step.userId() != null) {
                Long count = jdbcTemplate.queryForObject("""
                        SELECT COUNT(*) FROM sys_user WHERE tenant_id = ? AND id = ?
                        """, Long.class, current.tenantId(), step.userId());
                if (count == null || count == 0) {
                    throw BizException.badRequest("Unknown approval user: " + step.userId());
                }
            }
        }
    }

    private AprRule findRule(long tenantId, long id) {
        List<AprRule> rows = jdbcTemplate.query("""
                        SELECT id, tenant_id, store_id, biz_type, rule_name, condition_json,
                               steps_json, priority, status, created_at
                        FROM apr_rule WHERE tenant_id = ? AND id = ?
                        """,
                (rs, rowNum) -> new AprRule(rs.getLong("id"), rs.getLong("tenant_id"),
                        rs.getLong("store_id"), rs.getString("biz_type"), rs.getString("rule_name"),
                        rs.getString("condition_json"), rs.getString("steps_json"),
                        rs.getInt("priority"), rs.getString("status"),
                        rs.getTimestamp("created_at") == null ? null
                                : rs.getTimestamp("created_at").toLocalDateTime()),
                tenantId, id);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private void requireGroupAdmin(TenantContext.CurrentUser current) {
        if (!current.hasRole("GROUP_ADMIN")) {
            throw BizException.forbidden("Current role cannot manage approval rules");
        }
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
