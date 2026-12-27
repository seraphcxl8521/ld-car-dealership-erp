package com.ld.cardealer.agent.spi;

import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.AiAuditSink;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 将 kit 审计事件写入 ERP sys_audit_log，保持 AGENT_TOOL_* 与 AGENT_GRANT_REVOKED 口径。
 */
@Component
public class ErpAiAuditSink implements AiAuditSink {

    private static final String ACTION_GRANT_REVOKED = "AGENT_GRANT_REVOKED";
    private static final String TARGET_OAUTH_GRANT = "OAUTH_GRANT";
    private static final String TARGET_AGT_OAUTH_GRANT = "AGT_OAUTH_GRANT";

    private final AuditService auditService;

    public ErpAiAuditSink(AuditService auditService) {
        this.auditService = auditService;
    }

    @Override
    public void record(PrincipalContext principal, String action, String target, boolean success,
                       long latencyMs, Map<String, Object> metadata) {
        String result = success ? "SUCCESS" : "FAIL";
        Map<String, Object> safeMetadata = metadata == null ? Map.of() : metadata;
        boolean grantAction = ACTION_GRANT_REVOKED.equals(action) || TARGET_OAUTH_GRANT.equals(target);
        String category = grantAction ? "WRITE" : "SENSITIVE_READ";
        String targetType = grantAction ? TARGET_AGT_OAUTH_GRANT : target;
        Long grantId = grantAction ? parseLongObject(safeMetadata.get("grantId")) : null;
        String clientId = safeMetadata.get("clientId") == null
                ? null : String.valueOf(safeMetadata.get("clientId"));
        String bizNo = grantAction ? clientId : null;
        String summary = grantAction
                ? grantSummary(grantId, clientId, result, latencyMs)
                : toolSummary(clientId, result, latencyMs, safeMetadata.get("args"));

        TenantContext.CurrentUser previous = TenantContext.peek();
        TenantContext.set(auditUser(principal, previous));
        try {
            auditService.record(category, action, targetType, grantId, bizNo, null, summary, result);
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }

    private TenantContext.CurrentUser auditUser(PrincipalContext principal, TenantContext.CurrentUser current) {
        long tenantId = parseLong(principal == null ? null : principal.tenantId(), 0L);
        long userId = parseLong(principal == null ? null : principal.userId(), 0L);
        if (current != null && current.tenantId() == tenantId && current.userId() == userId) {
            return current;
        }
        long storeId = 0L;
        if (principal != null) {
            for (String value : principal.scopeValues("store")) {
                long parsed = parseLong(value, -1L);
                if (parsed > 0) {
                    storeId = parsed;
                    break;
                }
            }
        }
        boolean agent = principal != null && principal.actorType() == PrincipalContext.ActorType.AGENT;
        String actorType = agent ? "AGENT" : "HUMAN";
        String userName = agent ? "AGENT" : "HUMAN";
        Long delegatedByUserId = agent ? userId : null;
        List<String> roles = principal == null ? List.of() : List.copyOf(principal.authorities());
        String dataScope = principal != null && principal.superScope() ? "ALL_TENANT" : "STORE";
        return new TenantContext.CurrentUser(tenantId, userId, userName, storeId, roles, dataScope,
                actorType, delegatedByUserId, List.of(), false);
    }

    private String toolSummary(String clientId, String result, long latencyMs, Object args) {
        StringBuilder summary = new StringBuilder();
        summary.append("clientId=").append(clientId == null ? "" : clientId)
                .append(" result=").append(result)
                .append(" latencyMs=").append(latencyMs);
        if (args != null) {
            summary.append(" args=").append(args);
        }
        return summary.toString();
    }

    private String grantSummary(Long grantId, String clientId, String result, long latencyMs) {
        if (grantId != null) {
            return "Revoked agent grant " + grantId + " for client "
                    + (clientId == null ? "" : clientId);
        }
        return toolSummary(clientId, result, latencyMs, null);
    }

    private Long parseLongObject(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value == null) {
            return null;
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private long parseLong(String value, long fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }
}
