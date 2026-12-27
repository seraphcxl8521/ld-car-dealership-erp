package com.ld.cardealer.agent.gateway;

import com.ld.cardealer.agent.tool.AgentTool;
import com.ld.cardealer.agent.tool.AgentToolResult;
import com.ld.cardealer.common.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/agent/tools")
public class AgentToolController {

    private final AgentToolExecutionService executionService;

    public AgentToolController(AgentToolExecutionService executionService) {
        this.executionService = executionService;
    }

    @GetMapping
    public ApiResponse<List<ToolView>> listTools() {
        return ApiResponse.ok(executionService.listVisibleTools().stream()
                .map(tool -> new ToolView(tool.name(), tool.title(), tool.description(),
                        tool.riskLevel() == null ? null : tool.riskLevel().name(),
                        tool.inputSchemaJson()))
                .toList());
    }

    @PostMapping("/{toolName}")
    public ApiResponse<AgentToolResult> invoke(@PathVariable String toolName,
                                               @RequestBody(required = false) Map<String, Object> body) {
        return ApiResponse.ok(executionService.invoke(toolName, body == null ? Map.of() : body));
    }

    public record ToolView(String name, String title, String description, String riskLevel,
                           String inputSchemaJson) {
    }
}
