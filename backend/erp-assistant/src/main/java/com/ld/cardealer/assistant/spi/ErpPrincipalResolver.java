package com.ld.cardealer.assistant.spi;

import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.principal.PrincipalResolver;
import com.ld.cardealer.infra.tenant.TenantContext;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 将 ERP {@link TenantContext} 桥接为 kit 通用 {@link PrincipalContext}。
 */
public class ErpPrincipalResolver implements PrincipalResolver {

    public static final String SCOPE_STORE = "store";

    @Override
    public Optional<PrincipalContext> resolveCurrent() {
        return Optional.ofNullable(toPrincipal(TenantContext.peek()));
    }

    public static PrincipalContext toPrincipal(TenantContext.CurrentUser user) {
        if (user == null) {
            return null;
        }
        Set<String> authorities = user.roleCodes() == null
                ? Set.of() : new LinkedHashSet<>(user.roleCodes());
        Map<String, Set<String>> resourceScopes = new LinkedHashMap<>();
        Set<String> stores = new LinkedHashSet<>();
        if (user.permittedStoreIds() != null) {
            for (Long storeId : user.permittedStoreIds()) {
                if (storeId != null) {
                    stores.add(String.valueOf(storeId));
                }
            }
        }
        if (user.currentStoreId() > 0) {
            stores.add(String.valueOf(user.currentStoreId()));
        }
        if (!stores.isEmpty()) {
            resourceScopes.put(SCOPE_STORE, Set.copyOf(stores));
        }
        PrincipalContext.ActorType actorType = "AGENT".equals(user.actorType())
                ? PrincipalContext.ActorType.AGENT : PrincipalContext.ActorType.HUMAN;
        return new PrincipalContext(
                String.valueOf(user.tenantId()),
                String.valueOf(user.userId()),
                PrincipalContext.DEFAULT_AUDIENCE,
                authorities,
                resourceScopes,
                user.hasAllTenantScope(),
                actorType
        );
    }
}
