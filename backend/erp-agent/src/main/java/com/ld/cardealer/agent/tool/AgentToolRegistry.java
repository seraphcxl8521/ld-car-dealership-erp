package com.ld.cardealer.agent.tool;

import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
public class AgentToolRegistry {

    private final Map<String, AgentTool> tools;

    public AgentToolRegistry(Collection<AgentTool> tools) {
        Map<String, AgentTool> registered = new LinkedHashMap<>();
        for (AgentTool tool : tools) {
            String name = tool.name();
            if (name == null || name.isBlank()) {
                throw new IllegalStateException("AgentTool name must not be blank");
            }
            if (registered.putIfAbsent(name, tool) != null) {
                throw new IllegalStateException("Duplicate AgentTool name: " + name);
            }
        }
        this.tools = Collections.unmodifiableMap(registered);
    }

    public List<AgentTool> visibleTools(TenantContext.CurrentUser currentUser) {
        return tools.values().stream()
                .filter(tool -> tool.isVisibleTo(currentUser))
                .toList();
    }

    public Optional<AgentTool> findVisible(String name, TenantContext.CurrentUser currentUser) {
        AgentTool tool = name == null ? null : tools.get(name);
        if (tool == null || !tool.isVisibleTo(currentUser)) {
            return Optional.empty();
        }
        return Optional.of(tool);
    }

    public Optional<AgentTool> find(String name) {
        return Optional.ofNullable(name == null ? null : tools.get(name));
    }

    public Map<String, AgentTool> all() {
        return tools;
    }
}
