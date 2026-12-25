package com.ld.cardealer.infra.audit;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Service
public class AuditService {

    private static final Set<String> HIGH_RISK_ACTIONS = Set.of(
            "IAM_USER_ROLES_UPDATED", "IAM_USER_STATUS_ACTIVE", "IAM_USER_STATUS_DISABLED",
            "IAM_USER_STATUS_RESIGNED", "IAM_USER_KICKED_OUT", "IAM_STORE_BRANDS_UPDATED",
            "SALES_ORDER_UPDATE_PRICE", "SALES_ORDER_PRICE_CHANGED", "SALES_ORDER_CHANGE_PRICE",
            "SPECIAL_DELIVERY_REQUESTED", "SPECIAL_DELIVERY_APPROVED", "SPECIAL_DELIVERY_REJECTED",
            "SALES_REFUND_APPROVED", "SALES_CANCEL_REQUESTED", "REFUND_APPROVED", "REFUND_DISBURSED",
            "REFUND_REVIEW_APPROVED", "AFT_WORK_ORDER_REVERSED", "AFT_REVERSAL_REQUESTED",
            "ACCOUNTING_PERIOD_CLOSED", "ACCOUNTING_PERIOD_REOPENED", "PERIOD_REOPENED_WRITE",
            "AFT_STOCKTAKE_COMPLETED", "VEHICLE_STOCKTAKE_COMPLETED",
            "HR_EMPLOYEE_TRANSFERRED", "HR_EMPLOYEE_RESIGNED", "HR_EMPLOYEE_STATUS_RESIGNED",
            "HR_ATTENDANCE_ADJUSTED", "HR_ATTENDANCE_PERIOD_UNLOCKED",
            "HR_PERF_GRADE_CALIBRATED", "HR_PERF_CONFIRMED",
            "ANALYTICS_MANUAL_RECALC"
    );
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public AuditService(JdbcTemplate jdbcTemplate) {
        this(jdbcTemplate, new ObjectMapper());
    }

    @Autowired
    public AuditService(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    public void record(String category, String action, String targetType, Long targetId,
                       String bizNo, String vin, String summary, String result) {
        TenantContext.CurrentUser user = TenantContext.require();
        insert(category, action, targetType, targetId, bizNo, vin, summary, result,
                user.tenantId(), user.currentStoreId(), user.userId(), user.userName(),
                user.actorType(), user.delegatedByUserId(), null, null);
    }

    public void record(String category, String action, String targetType, Long targetId,
                       String bizNo, String vin, String summary, String result,
                       String riskLevel, List<AuditFieldDiff> changedFields) {
        TenantContext.CurrentUser user = TenantContext.require();
        insert(category, action, targetType, targetId, bizNo, vin, summary, result,
                user.tenantId(), user.currentStoreId(), user.userId(), user.userName(),
                user.actorType(), user.delegatedByUserId(), riskLevel, changedFields);
    }

    public void record(String category, String action, String targetType, Long targetId,
                       String bizNo, String vin, String summary, String result,
                       String riskLevel, List<AuditFieldDiff> changedFields,
                       TenantContext.CurrentUser user) {
        insert(category, action, targetType, targetId, bizNo, vin, summary, result,
                user.tenantId(), user.currentStoreId(), user.userId(), user.userName(),
                user.actorType(), user.delegatedByUserId(), riskLevel, changedFields);
    }

    public void recordAuth(long tenantId, long storeId, long operatorId, String operatorName,
                           String action, String bizNo, String summary, String result) {
        TenantContext.CurrentUser user = TenantContext.peek();
        long effectiveTenant = tenantId > 0 ? tenantId : (user == null ? 0 : user.tenantId());
        long effectiveStore = storeId > 0 ? storeId : (user == null ? 0 : user.currentStoreId());
        long effectiveOperator = operatorId > 0 ? operatorId : (user == null ? 0 : user.userId());
        String effectiveName = operatorName != null && !operatorName.isBlank() ? operatorName
                : (user == null ? "UNKNOWN" : user.userName());
        insert("AUTH", action, "AUTH", effectiveOperator > 0 ? effectiveOperator : null,
                bizNo, null, summary, result, effectiveTenant, effectiveStore, effectiveOperator,
                effectiveName, user == null ? "HUMAN" : user.actorType(),
                user == null ? null : user.delegatedByUserId(), null, null);
    }

    public void recordAuthFailure(long tenantId, String username, String action, String summary) {
        insert("AUTH", action, "AUTH", null, null, null, summary, "FAIL",
                tenantId, 0L, 0L, username == null || username.isBlank() ? "UNKNOWN" : username,
                "HUMAN", null, "HIGH", null);
    }

    public void recordLoginSuccess(TenantContext.CurrentUser current, String action, String summary) {
        insert("AUTH", action, "AUTH", current.userId(), String.valueOf(current.userId()), null,
                summary, "SUCCESS", current.tenantId(), current.currentStoreId(), current.userId(),
                current.userName(), current.actorType(), current.delegatedByUserId(), "NORMAL", null);
    }

    public void recordSystem(String category, String action, String targetType, Long targetId,
                             String bizNo, String vin, String summary, String result,
                             String riskLevel, long tenantId, long storeId, long operatorId,
                             String operatorName, String clientIp, String traceId,
                             List<AuditFieldDiff> changedFields) {
        String effectiveCategory = category == null || category.isBlank() ? "WRITE" : category;
        String effectiveResult = result == null || result.isBlank() ? "SUCCESS" : result;
        String resolvedRisk = resolveRiskLevel(effectiveCategory, action, riskLevel, effectiveResult);
        String changedJson = AuditSanitizer.sanitizeChangedFields(objectMapper, changedFields);
        jdbcTemplate.update("""
                        INSERT INTO sys_audit_log
                        (id, tenant_id, store_id, category, risk_level, operator_id, operator_name,
                         action, target_type, target_id, biz_no, vin, summary, result,
                         actor_type, delegated_by_user_id, client_ip, trace_id,
                         changed_fields_json, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'SYSTEM', NULL, ?, ?, ?, ?)
                        """,
                IdWorker.getId(), tenantId, storeId, effectiveCategory, resolvedRisk, operatorId,
                truncate(operatorName == null || operatorName.isBlank() ? "SYSTEM" : operatorName, 128),
                truncate(action, 128), truncate(targetType, 64), targetId, truncate(bizNo, 64),
                truncate(vin, 32), truncate(AuditSanitizer.sanitizeSummary(summary), 512),
                effectiveResult, truncate(clientIp, 64), truncate(traceId, 64), changedJson,
                LocalDateTime.now());
    }

    public boolean canViewAuditLogs(TenantContext.CurrentUser current) {
        if (current == null) {
            return false;
        }
        if (current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE", "REGION_MANAGER",
                "STORE_GM", "STORE_FINANCE")) {
            return true;
        }
        Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM sys_user_role ur
                JOIN sys_role r ON r.id = ur.role_id AND r.tenant_id = ur.tenant_id
                JOIN sys_permission p ON p.tenant_id = ur.tenant_id
                WHERE ur.tenant_id = ? AND ur.user_id = ? AND p.perm_code = 'audit:log:view'
                  AND r.role_code IN (?, ?, ?, ?, ?)
                """, Long.class, current.tenantId(), current.userId(),
                "GROUP_ADMIN", "GROUP_FINANCE", "REGION_MANAGER", "STORE_GM", "STORE_FINANCE");
        return count != null && count > 0;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordRequiresNew(String category, String action, String targetType, Long targetId,
                                  String bizNo, String vin, String summary, String result,
                                  String riskLevel, List<AuditFieldDiff> changedFields) {
        TenantContext.CurrentUser user = TenantContext.require();
        insert(category, action, targetType, targetId, bizNo, vin, summary, result,
                user.tenantId(), user.currentStoreId(), user.userId(), user.userName(),
                user.actorType(), user.delegatedByUserId(), riskLevel, changedFields);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordRequiresNew(String category, String action, String targetType, Long targetId,
                                  String bizNo, String vin, String summary, String result) {
        recordRequiresNew(category, action, targetType, targetId, bizNo, vin, summary, result,
                null, null);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordRequiresNew(String category, String action, String targetType, Long targetId,
                                  String bizNo, String vin, String summary, String result,
                                  String riskLevel, List<AuditFieldDiff> changedFields,
                                  TenantContext.CurrentUser user) {
        insert(category, action, targetType, targetId, bizNo, vin, summary, result,
                user.tenantId(), user.currentStoreId(), user.userId(), user.userName(),
                user.actorType(), user.delegatedByUserId(), riskLevel, changedFields);
    }

    private void insert(String category, String action, String targetType, Long targetId,
                        String bizNo, String vin, String summary, String result,
                        long tenantId, long storeId, long operatorId, String operatorName,
                        String actorType, Long delegatedByUserId,
                        String explicitRiskLevel, List<AuditFieldDiff> changedFields) {
        String effectiveCategory = category == null || category.isBlank() ? "WRITE" : category;
        String effectiveResult = result == null || result.isBlank() ? "SUCCESS" : result;
        String riskLevel = resolveRiskLevel(effectiveCategory, action, explicitRiskLevel, effectiveResult);
        String safeSummary = AuditSanitizer.sanitizeSummary(summary);
        String changedJson = AuditSanitizer.sanitizeChangedFields(objectMapper, changedFields);
        jdbcTemplate.update("""
                        INSERT INTO sys_audit_log
                        (id, tenant_id, store_id, category, risk_level, operator_id, operator_name,
                         action, target_type, target_id, biz_no, vin, summary, result,
                         actor_type, delegated_by_user_id, client_ip, trace_id,
                         changed_fields_json, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                IdWorker.getId(),
                tenantId,
                storeId,
                effectiveCategory,
                riskLevel,
                operatorId,
                truncate(operatorName == null || operatorName.isBlank() ? "UNKNOWN" : operatorName, 128),
                truncate(action, 128),
                truncate(targetType, 64),
                targetId,
                truncate(bizNo, 64),
                truncate(vin, 32),
                truncate(safeSummary, 512),
                effectiveResult,
                truncate(actorType == null || actorType.isBlank() ? "HUMAN" : actorType, 16),
                delegatedByUserId,
                truncate(AuditRequestContext.clientIp(), 64),
                truncate(AuditRequestContext.traceId(), 64),
                changedJson,
                LocalDateTime.now()
        );
        if ("FAIL".equalsIgnoreCase(effectiveResult)) {
            AuditRequestContext.markFailureRecorded();
        }
    }

    public String resolveRiskLevel(String category, String action, String explicitRiskLevel, String result) {
        if (explicitRiskLevel != null && !explicitRiskLevel.isBlank()) {
            return explicitRiskLevel.trim().toUpperCase();
        }
        if ("SENSITIVE_READ".equals(category)) {
            return "SENSITIVE_READ";
        }
        if ("FAIL".equalsIgnoreCase(result) || isHighRiskAction(action)) {
            return "HIGH";
        }
        return "NORMAL";
    }

    public boolean isHighRiskAction(String action) {
        if (action == null || action.isBlank()) {
            return false;
        }
        String normalized = action.trim().toUpperCase();
        return HIGH_RISK_ACTIONS.contains(normalized)
                || normalized.contains("PRICE_CHANGE")
                || normalized.contains("UPDATE_PRICE")
                || normalized.contains("DISCOUNT")
                || normalized.contains("ROLE")
                || normalized.contains("KICK_OUT")
                || normalized.contains("UNLOCK")
                || normalized.contains("CALIBRAT")
                || normalized.contains("REOPEN")
                || normalized.contains("REFUND")
                || normalized.contains("REVERSAL")
                || normalized.contains("RESIGN")
                || normalized.contains("TRANSFER")
                || normalized.contains("ADJUST");
    }

    private String truncate(String value, int maxLength) {
        return value == null || value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
