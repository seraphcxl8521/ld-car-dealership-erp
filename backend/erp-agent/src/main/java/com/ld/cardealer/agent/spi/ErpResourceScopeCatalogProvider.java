package com.ld.cardealer.agent.spi;

import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.oauth.scope.ResourceScopeCatalogProvider;
import com.ld.cardealer.infra.port.AgentStoreDirectory;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 以 ERP 门店作为授权页的资源范围维度，返回当前用户在租户内可授权的门店选项。
 */
@Component
public class ErpResourceScopeCatalogProvider implements ResourceScopeCatalogProvider {

    public static final String DIMENSION_STORE = "store";

    private final AgentStoreDirectory agentStoreDirectory;

    public ErpResourceScopeCatalogProvider(AgentStoreDirectory agentStoreDirectory) {
        this.agentStoreDirectory = agentStoreDirectory;
    }

    @Override
    public Map<String, List<ResourceScopeOption>> availableScopes(PrincipalContext principal) {
        if (principal == null) {
            return Map.of();
        }
        long tenantId = parseLong(principal.tenantId(), 0L);
        long userId = parseLong(principal.userId(), 0L);
        if (tenantId <= 0 || userId <= 0) {
            return Map.of(DIMENSION_STORE, List.of());
        }
        String dataScope = principal.superScope() ? "ALL_TENANT" : "STORE";
        List<AgentStoreDirectory.StoreOption> stores = withTenantContext(tenantId,
                () -> agentStoreDirectory.permittedStores(tenantId, userId, dataScope));
        List<ResourceScopeOption> options = stores == null ? List.of() : stores.stream()
                .map(store -> new ResourceScopeOption(DIMENSION_STORE,
                        String.valueOf(store.id()), store.storeName()))
                .toList();
        return Map.of(DIMENSION_STORE, options);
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

    private <T> T withTenantContext(long tenantId, Supplier<T> action) {
        TenantContext.CurrentUser previous = TenantContext.peek();
        if (previous != null && previous.tenantId() == tenantId) {
            return action.get();
        }
        TenantContext.set(new TenantContext.CurrentUser(tenantId, 0L, "SYSTEM", 0L,
                List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
        try {
            return action.get();
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }
}
