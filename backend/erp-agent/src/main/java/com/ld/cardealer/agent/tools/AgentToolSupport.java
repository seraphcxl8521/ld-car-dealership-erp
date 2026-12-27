package com.ld.cardealer.agent.tools;

import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.ld.cardealer.agent.gateway.ErpAgentToolExecutionService;
import com.ld.cardealer.assistant.spi.ErpPrincipalResolver;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.tenant.TenantContext;

import java.util.List;

final class AgentToolSupport {

    private AgentToolSupport() {
    }

    static List<Long> allowedStoreIds(AiToolContext context) {
        if (context == null || context.principal() == null) {
            return List.of();
        }
        return context.principal().scopeValues(ErpPrincipalResolver.SCOPE_STORE).stream()
                .map(value -> {
                    try {
                        return Long.parseLong(value);
                    } catch (NumberFormatException ex) {
                        return null;
                    }
                })
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
    }

    static void requireStore(AiToolContext context, Long storeId) {
        if (storeId == null) {
            return;
        }
        if (!allowedStoreIds(context).contains(storeId)) {
            throw BizException.forbidden("Store is outside the authorized Agent store subset");
        }
    }

    static TenantContext.CurrentUser currentUser(AiToolContext context) {
        TenantContext.CurrentUser current = TenantContext.peek();
        if (current != null) {
            return current;
        }
        if (context != null && context.principal() != null) {
            TenantContext.CurrentUser bridged = ErpAgentToolExecutionService.toAgentCurrentUser(context.principal());
            if (bridged != null) {
                return bridged;
            }
        }
        return TenantContext.require();
    }
}
