package com.ld.cardealer.agent.tool;

import java.util.Map;

public record AgentToolResult(boolean success, String message, Map<String, Object> data) {

    public static AgentToolResult ok(Map<String, Object> data) {
        return new AgentToolResult(true, "OK", data);
    }

    public static AgentToolResult failure(String message) {
        return new AgentToolResult(false, message, Map.of());
    }
}
