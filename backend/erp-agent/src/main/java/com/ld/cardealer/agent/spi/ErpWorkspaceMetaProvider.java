package com.ld.cardealer.agent.spi;

import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.oauth.scope.WorkspaceMetaProvider;
import com.ld.cardealer.infra.tenant.TenantBrandingQuery;
import org.springframework.stereotype.Component;

/**
 * 将授权页工作区名称映射为当前租户名称（plt_tenant.tenant_name）。
 */
@Component
public class ErpWorkspaceMetaProvider implements WorkspaceMetaProvider {

    private final TenantBrandingQuery tenantBrandingQuery;

    public ErpWorkspaceMetaProvider(TenantBrandingQuery tenantBrandingQuery) {
        this.tenantBrandingQuery = tenantBrandingQuery;
    }

    @Override
    public WorkspaceMeta workspace(PrincipalContext principal) {
        if (principal == null) {
            return new WorkspaceMeta("");
        }
        long tenantId = parseLong(principal.tenantId(), -1L);
        if (tenantId <= 0) {
            return new WorkspaceMeta(principal.tenantId());
        }
        TenantBrandingQuery.TenantBranding branding = tenantBrandingQuery.branding(tenantId);
        String tenantName = branding == null ? null : branding.tenantName();
        return new WorkspaceMeta(tenantName == null || tenantName.isBlank()
                ? principal.tenantId() : tenantName);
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
