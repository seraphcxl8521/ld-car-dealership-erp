package com.ld.cardealer.agent.oauth;

import com.ld.cardealer.infra.tenant.TenantContext;

import java.util.List;

public final class AgentAuthContext {

    private static final ThreadLocal<AgentAuthContext> CURRENT = new ThreadLocal<>();

    private final String clientId;
    private final Long grantId;
    private final List<Long> allowedStoreIds;
    private final List<String> scopes;

    public AgentAuthContext(String clientId, Long grantId, List<Long> allowedStoreIds, List<String> scopes) {
        this.clientId = clientId;
        this.grantId = grantId;
        this.allowedStoreIds = allowedStoreIds == null ? List.of() : List.copyOf(allowedStoreIds);
        this.scopes = scopes == null ? List.of() : List.copyOf(scopes);
    }

    public String clientId() {
        return clientId;
    }

    public Long grantId() {
        return grantId;
    }

    public List<Long> allowedStoreIds() {
        return allowedStoreIds;
    }

    public List<String> scopes() {
        return scopes;
    }

    public boolean hasScope(String required) {
        return scopes.contains(required);
    }

    public void requireStore(long storeId) {
        if (!allowedStoreIds.contains(storeId)) {
            throw com.ld.cardealer.common.BizException.forbidden(
                    "Store is outside the authorized Agent store subset");
        }
    }

    public static void set(AgentAuthContext context) {
        CURRENT.set(context);
    }

    public static AgentAuthContext require() {
        AgentAuthContext context = CURRENT.get();
        if (context == null) {
            throw new IllegalStateException("No Agent auth context for current request");
        }
        return context;
    }

    public static AgentAuthContext peek() {
        return CURRENT.get();
    }

    public static void clear() {
        CURRENT.remove();
    }

    public TenantContext.CurrentUser applyTo(TenantContext.CurrentUser base) {
        long effectiveStoreId = base.currentStoreId();
        if (allowedStoreIds.isEmpty()) {
            throw com.ld.cardealer.common.BizException.forbidden(
                    "Agent grant has no authorized stores");
        }
        if (!allowedStoreIds.contains(effectiveStoreId)) {
            effectiveStoreId = allowedStoreIds.getFirst();
        }
        return new TenantContext.CurrentUser(
                base.tenantId(),
                base.userId(),
                base.userName(),
                effectiveStoreId,
                base.roleCodes(),
                base.dataScope(),
                "AGENT",
                base.userId(),
                List.copyOf(allowedStoreIds),
                false);
    }
}
