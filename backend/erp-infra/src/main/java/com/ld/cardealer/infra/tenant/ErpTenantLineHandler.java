package com.ld.cardealer.infra.tenant;

import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;

import java.util.Set;

public class ErpTenantLineHandler implements TenantLineHandler {

    private static final Set<String> PLATFORM_TABLES = Set.of(
            "plt_tenant", "plt_tenant_plan", "plt_support_grant",
            "plt_platform_user", "plt_platform_session", "plt_support_session", "plt_audit_log",
            "agt_oauth_client");

    @Override
    public Expression getTenantId() {
        return new LongValue(TenantContext.tenantId());
    }

    @Override
    public String getTenantIdColumn() {
        return "tenant_id";
    }

    @Override
    public boolean ignoreTable(String tableName) {
        String normalized = tableName.toLowerCase();
        if (PLATFORM_TABLES.contains(normalized)) {
            return true;
        }
        return "agt_oauth_grant".equals(normalized) && TenantContext.peek() == null;
    }
}
