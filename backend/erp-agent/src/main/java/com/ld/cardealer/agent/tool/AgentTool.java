package com.ld.cardealer.agent.tool;

import com.ld.cardealer.infra.tenant.TenantContext;

import java.util.List;
import java.util.Map;

public interface AgentTool {

    String name();

    String title();

    String description();

    AgentRiskLevel riskLevel();

    String inputSchemaJson();

    List<String> requiredPermissions();

    default boolean isVisibleTo(TenantContext.CurrentUser currentUser) {
        if (currentUser == null) {
            return false;
        }
        List<String> permissions = requiredPermissions();
        if (permissions == null || permissions.isEmpty()) {
            return true;
        }
        for (String permission : permissions) {
            if (!hasPermission(currentUser, permission)) {
                return false;
            }
        }
        return true;
    }

    AgentToolResult execute(AgentToolContext context, Map<String, Object> arguments);

    private boolean hasPermission(TenantContext.CurrentUser user, String permission) {
        if (permission == null || permission.isBlank()) {
            return true;
        }
        String normalized = permission.trim();
        if (normalized.startsWith("role:")) {
            return user.hasRole(normalized.substring("role:".length()));
        }
        return user.hasRole(normalized);
    }
}
