package com.ld.cardealer.agent.gateway;

import com.cxl.ai.copilot.core.web.ApiResponse;
import com.cxl.ai.copilot.mcp.autoconfigure.AgentMcpProperties;
import com.cxl.ai.copilot.mcp.gateway.AgentToolExecutionService;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.cxl.ai.copilot.mcp.security.AgentTokenAuthenticator;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 保留薄 REST 工具端点（GET /api/agent/tools、POST /api/agent/tools/{toolName}），
 * 与 kit 的 /mcp 端点共享同一套 AgentTokenAuthenticator 与 AgentToolExecutionService。
 */
@RestController
@RequestMapping("/api/agent/tools")
public class AgentToolController {

    private final AgentTokenAuthenticator tokenAuthenticator;
    private final AgentToolExecutionService executionService;
    private final AgentMcpProperties properties;

    public AgentToolController(AgentTokenAuthenticator tokenAuthenticator,
                               AgentToolExecutionService executionService,
                               AgentMcpProperties properties) {
        this.tokenAuthenticator = tokenAuthenticator;
        this.executionService = executionService;
        this.properties = properties;
    }

    @GetMapping
    public ResponseEntity<?> listTools(HttpServletRequest request) {
        AgentTokenAuthenticator.AuthenticatedAgent agent = authenticate(request);
        if (agent == null) {
            return unauthorized(request);
        }
        List<ToolView> views = executionService.listVisibleTools(agent).stream()
                .map(tool -> new ToolView(tool.name(), tool.title(), tool.description(),
                        tool.riskLevel() == null ? null : tool.riskLevel().name(),
                        tool.inputSchemaJson()))
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(views));
    }

    @PostMapping("/{toolName}")
    public ResponseEntity<?> invoke(@PathVariable String toolName,
                                    @RequestBody(required = false) Map<String, Object> body,
                                    HttpServletRequest request) {
        AgentTokenAuthenticator.AuthenticatedAgent agent = authenticate(request);
        if (agent == null) {
            return unauthorized(request);
        }
        ToolExecutionResult result = executionService.invoke(agent, toolName, body == null ? Map.of() : body);
        return ResponseEntity.ok(ApiResponse.ok(result));
    }

    private AgentTokenAuthenticator.AuthenticatedAgent authenticate(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return null;
        }
        String token = header.substring(7).trim();
        if (token.isEmpty()) {
            return null;
        }
        return tokenAuthenticator.authenticate(token).orElse(null);
    }

    private ResponseEntity<Map<String, Object>> unauthorized(HttpServletRequest request) {
        String baseUrl = request.getScheme() + "://" + request.getServerName()
                + ((request.getServerPort() == 80 || request.getServerPort() == 443)
                ? "" : ":" + request.getServerPort());
        String metadataUrl = properties.getResourceMetadataUrl();
        String fullMetadata = metadataUrl != null && metadataUrl.startsWith("http")
                ? metadataUrl : baseUrl + (metadataUrl == null ? "/.well-known/oauth-protected-resource" : metadataUrl);
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer resource_metadata=\"" + fullMetadata + "\"")
                .body(Map.of("error", "invalid_token", "error_description", "Missing or invalid bearer token"));
    }

    public record ToolView(String name, String title, String description, String riskLevel,
                           String inputSchemaJson) {
    }
}
