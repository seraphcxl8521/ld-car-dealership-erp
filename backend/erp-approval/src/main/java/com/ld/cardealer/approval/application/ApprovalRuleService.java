package com.ld.cardealer.approval.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.approval.api.ApprovalFacade;
import com.ld.cardealer.approval.domain.AprRule;
import com.ld.cardealer.approval.infrastructure.AprRuleMapper;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.port.IamApprovalReferenceQuery;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Service
public class ApprovalRuleService {

    private static final ObjectMapper JSON = new ObjectMapper();

    public record RuleRequest(long storeId, String bizType, String ruleName,
                              String conditionJson, String stepsJson, Integer priority, String status) {
    }

    private final AprRuleMapper ruleMapper;
    private final IamApprovalReferenceQuery iamReferenceQuery;
    private final AuditService auditService;
    private final ApprovalFacade approvalFacade;
    private final ApprovalConditionEvaluator conditionEvaluator;

    public ApprovalRuleService(AprRuleMapper ruleMapper, IamApprovalReferenceQuery iamReferenceQuery,
                               AuditService auditService,
                               ApprovalFacade approvalFacade,
                               ApprovalConditionEvaluator conditionEvaluator) {
        this.ruleMapper = ruleMapper;
        this.iamReferenceQuery = iamReferenceQuery;
        this.auditService = auditService;
        this.approvalFacade = approvalFacade;
        this.conditionEvaluator = conditionEvaluator;
    }

    public List<AprRule> listRules() {
        TenantContext.CurrentUser current = TenantContext.require();
        requireGroupAdmin(current);
        return ruleMapper.list(current.tenantId()).stream().map(this::toRule).toList();
    }

    @Transactional
    public AprRule createRule(RuleRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireGroupAdmin(current);
        validateRule(current, request);
        long id = IdWorker.getId();
        LocalDateTime now = LocalDateTime.now();
        ruleMapper.insert(id, current.tenantId(), request.storeId(), request.bizType(),
                request.ruleName(), blankToNull(request.conditionJson()), request.stepsJson(),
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
        ruleMapper.update(current.tenantId(), id, request.storeId(), request.bizType(),
                request.ruleName(), blankToNull(request.conditionJson()), request.stepsJson(),
                request.priority() == null ? 0 : request.priority(),
                request.status() == null || request.status().isBlank() ? existing.status() : request.status(),
                LocalDateTime.now());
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
            if (!iamReferenceQuery.storeExists(current.tenantId(), request.storeId())) {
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
                if (!iamReferenceQuery.roleExists(current.tenantId(), step.role())) {
                    throw BizException.badRequest("Unknown approval role: " + step.role());
                }
            }
            if (step.userId() != null) {
                if (!iamReferenceQuery.userExists(current.tenantId(), step.userId())) {
                    throw BizException.badRequest("Unknown approval user: " + step.userId());
                }
            }
        }
    }

    private AprRule findRule(long tenantId, long id) {
        Map<String, Object> row = ruleMapper.findById(tenantId, id);
        return row == null ? null : toRule(row);
    }

    private AprRule toRule(Map<String, Object> row) {
        return new AprRule(((Number) row.get("id")).longValue(),
                ((Number) row.get("tenant_id")).longValue(),
                ((Number) row.get("store_id")).longValue(),
                String.valueOf(row.get("biz_type")),
                String.valueOf(row.get("rule_name")),
                row.get("condition_json") == null ? null : String.valueOf(row.get("condition_json")),
                row.get("steps_json") == null ? null : String.valueOf(row.get("steps_json")),
                row.get("priority") == null ? 0 : ((Number) row.get("priority")).intValue(),
                String.valueOf(row.get("status")),
                row.get("created_at") == null ? null : toDateTime(row.get("created_at")));
    }

    private LocalDateTime toDateTime(Object value) {
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toLocalDateTime();
        }
        if (value instanceof LocalDateTime dateTime) {
            return dateTime;
        }
        return LocalDateTime.parse(String.valueOf(value).replace(' ', 'T'));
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
