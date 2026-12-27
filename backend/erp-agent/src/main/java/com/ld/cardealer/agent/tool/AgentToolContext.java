package com.ld.cardealer.agent.tool;

import com.ld.cardealer.infra.tenant.TenantContext;

import java.util.List;

public record AgentToolContext(
        TenantContext.CurrentUser currentUser,
        String clientId,
        Long grantId,
        List<Long> allowedStoreIds
) {
    public AgentToolContext {
        allowedStoreIds = allowedStoreIds == null ? List.of() : List.copyOf(allowedStoreIds);
    }
}
