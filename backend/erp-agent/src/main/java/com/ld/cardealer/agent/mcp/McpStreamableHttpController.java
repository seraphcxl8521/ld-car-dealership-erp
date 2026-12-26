package com.ld.cardealer.agent.mcp;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.agent.config.AgentProperties;
import com.ld.cardealer.agent.gateway.AgentRateLimitException;
import com.ld.cardealer.agent.gateway.AgentToolExecutionService;
import com.ld.cardealer.agent.tool.AgentTool;
import com.ld.cardealer.agent.tool.AgentToolResult;
import com.ld.cardealer.common.BizException;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.json.jackson2.JacksonMcpJsonMapper;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.ProtocolVersions;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Standard MCP Streamable HTTP endpoint (/mcp) backed by the official MCP Java SDK 2.2.1 schema.
 */
@RestController
@RequestMapping("/mcp")
public class McpStreamableHttpController {

    static final String SERVER_NAME = "ld-car-dealership-erp";
    static final String SERVER_VERSION = "1.0.0";
    static final String DEFAULT_PROTOCOL_VERSION = ProtocolVersions.MCP_2025_03_26;
    private static final int RPC_UNAUTHORIZED = -32001;
    private static final int RPC_FORBIDDEN = -32003;

    private static final Set<String> SUPPORTED_PROTOCOL_VERSIONS = Set.of(
            ProtocolVersions.MCP_2024_11_05,
            ProtocolVersions.MCP_2025_03_26,
            ProtocolVersions.MCP_2025_06_18,
            ProtocolVersions.MCP_2025_11_25);

    private final AgentToolExecutionService executionService;
    private final AgentProperties properties;
    private final McpJsonMapper mcpJsonMapper;

    public McpStreamableHttpController(AgentToolExecutionService executionService,
                                       AgentProperties properties,
                                       ObjectMapper objectMapper) {
        this.executionService = executionService;
        this.properties = properties;
        this.mcpJsonMapper = new JacksonMcpJsonMapper(objectMapper);
    }

    @PostMapping
    public ResponseEntity<?> handlePost(@RequestBody(required = false) String body,
                                        @RequestHeader(value = HttpHeaders.ACCEPT, required = false) String accept) {
        if (!properties.isEnabled()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(errorBody(null, 503, "Agent gateway is disabled"));
        }
        if (body == null || body.isBlank()) {
            return ResponseEntity.badRequest()
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(errorBody(null, McpSchema.ErrorCodes.PARSE_ERROR,
                            "Empty JSON-RPC payload"));
        }

        McpSchema.JSONRPCMessage message;
        try {
            message = McpSchema.deserializeJsonRpcMessage(mcpJsonMapper, body);
        } catch (IOException ex) {
            return ResponseEntity.badRequest()
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(errorBody(null, McpSchema.ErrorCodes.PARSE_ERROR,
                            "Invalid JSON payload"));
        } catch (RuntimeException ex) {
            return ResponseEntity.badRequest()
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(errorBody(null, McpSchema.ErrorCodes.INVALID_REQUEST,
                            "Invalid JSON-RPC request"));
        }

        if (message instanceof McpSchema.JSONRPCNotification) {
            return ResponseEntity.accepted().build();
        }
        if (!(message instanceof McpSchema.JSONRPCRequest request)) {
            return ResponseEntity.badRequest()
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(errorBody(null, McpSchema.ErrorCodes.INVALID_REQUEST,
                            "Unsupported JSON-RPC message type"));
        }

        try {
            Object result = handleRequest(request);
            return respond(McpSchema.JSONRPCResponse.result(request.id(), result), accept);
        } catch (AgentRateLimitException ex) {
            throw ex;
        } catch (RpcException ex) {
            return respond(McpSchema.JSONRPCResponse.error(request.id(),
                    new McpSchema.JSONRPCResponse.JSONRPCError(ex.code, ex.getMessage())), accept);
        } catch (BizException ex) {
            return respond(McpSchema.JSONRPCResponse.error(request.id(),
                    new McpSchema.JSONRPCResponse.JSONRPCError(rpcCodeFor(ex), chineseSummary(ex))),
                    accept);
        } catch (IllegalArgumentException ex) {
            return respond(McpSchema.JSONRPCResponse.error(request.id(),
                    new McpSchema.JSONRPCResponse.JSONRPCError(
                            McpSchema.ErrorCodes.INVALID_PARAMS, ex.getMessage())), accept);
        } catch (IOException ex) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(errorBody(request.id(), McpSchema.ErrorCodes.INTERNAL_ERROR,
                            "Failed to serialize JSON-RPC response"));
        }
    }

    @GetMapping
    public ResponseEntity<?> handleGet() {
        if (!properties.isEnabled()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(errorBody(null, 503, "Agent gateway is disabled"));
        }
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .header(HttpHeaders.ALLOW, "POST, DELETE")
                .contentType(MediaType.APPLICATION_JSON)
                .body(errorBody(null, 405, "GET /mcp is not supported; use POST /mcp"));
    }

    @DeleteMapping
    public ResponseEntity<?> handleDelete() {
        if (!properties.isEnabled()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(errorBody(null, 503, "Agent gateway is disabled"));
        }
        return ResponseEntity.noContent().build();
    }

    private Object handleRequest(McpSchema.JSONRPCRequest request) throws IOException {
        String method = request.method();
        if (method == null || method.isBlank()) {
            throw new RpcException(McpSchema.ErrorCodes.INVALID_REQUEST, "JSON-RPC method is required");
        }
        return switch (method) {
            case McpSchema.METHOD_INITIALIZE -> handleInitialize(request.params());
            case McpSchema.METHOD_PING -> Map.of();
            case McpSchema.METHOD_TOOLS_LIST -> handleToolsList();
            case McpSchema.METHOD_TOOLS_CALL -> handleToolsCall(request.params());
            default -> throw new RpcException(McpSchema.ErrorCodes.METHOD_NOT_FOUND,
                    "Method not found: " + method);
        };
    }

    private McpSchema.InitializeResult handleInitialize(Object rawParams) {
        String negotiated = DEFAULT_PROTOCOL_VERSION;
        if (rawParams != null) {
            Map<String, Object> params = mcpJsonMapper.convertValue(rawParams, Map.class);
            Object requested = params.get("protocolVersion");
            if (requested instanceof String version && SUPPORTED_PROTOCOL_VERSIONS.contains(version)) {
                negotiated = version;
            }
        }
        McpSchema.ServerCapabilities capabilities = McpSchema.ServerCapabilities.builder()
                .tools(false)
                .build();
        McpSchema.Implementation serverInfo = McpSchema.Implementation.builder(SERVER_NAME, SERVER_VERSION)
                .build();
        return McpSchema.InitializeResult.builder(negotiated, capabilities, serverInfo).build();
    }

    private McpSchema.ListToolsResult handleToolsList() {
        List<McpSchema.Tool> tools = executionService.listVisibleTools().stream()
                .map(this::toMcpTool)
                .toList();
        return McpSchema.ListToolsResult.builder(tools).build();
    }

    private McpSchema.Tool toMcpTool(AgentTool tool) {
        McpSchema.Tool.Builder builder = McpSchema.Tool.builder(tool.name())
                .title(tool.title())
                .description(tool.description());
        String schemaJson = tool.inputSchemaJson();
        if (schemaJson == null || schemaJson.isBlank()) {
            builder.inputSchema(Map.of("type", "object"));
        } else {
            builder.inputSchema(mcpJsonMapper, schemaJson);
        }
        return builder.build();
    }

    private McpSchema.CallToolResult handleToolsCall(Object rawParams) throws IOException {
        if (rawParams == null) {
            throw new RpcException(McpSchema.ErrorCodes.INVALID_PARAMS,
                    "tools/call params are required");
        }
        McpSchema.CallToolRequest callRequest;
        try {
            callRequest = mcpJsonMapper.convertValue(rawParams, McpSchema.CallToolRequest.class);
        } catch (IllegalArgumentException ex) {
            throw new RpcException(McpSchema.ErrorCodes.INVALID_PARAMS,
                    "Invalid tools/call params: " + ex.getMessage());
        }
        Map<String, Object> arguments = callRequest.arguments() == null
                ? Map.of()
                : callRequest.arguments();
        AgentToolResult result;
        try {
            result = executionService.invoke(callRequest.name(), arguments);
        } catch (BizException ex) {
            return McpSchema.CallToolResult.builder()
                    .addTextContent(chineseSummary(ex))
                    .isError(true)
                    .build();
        }
        if (result == null) {
            return McpSchema.CallToolResult.builder()
                    .addTextContent("工具调用失败：未返回结果")
                    .isError(true)
                    .build();
        }
        if (!result.success()) {
            String message = result.message();
            return McpSchema.CallToolResult.builder()
                    .addTextContent(message == null || message.isBlank() ? "工具调用失败" : message)
                    .isError(true)
                    .build();
        }
        return McpSchema.CallToolResult.builder()
                .addTextContent(mcpJsonMapper.writeValueAsString(result))
                .isError(false)
                .build();
    }

    private ResponseEntity<?> respond(McpSchema.JSONRPCResponse response, String accept) {
        try {
            if (accept != null && accept.contains(MediaType.TEXT_EVENT_STREAM_VALUE)
                    && !accept.contains(MediaType.APPLICATION_JSON_VALUE)) {
                String payload = mcpJsonMapper.writeValueAsString(response);
                return ResponseEntity.ok()
                        .contentType(MediaType.TEXT_EVENT_STREAM)
                        .header(HttpHeaders.CACHE_CONTROL, "no-cache")
                        .body("event: message\ndata: " + payload + "\n\n");
            }
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(response);
        } catch (IOException ex) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(errorBody(response.id(), McpSchema.ErrorCodes.INTERNAL_ERROR,
                            "Failed to serialize JSON-RPC response"));
        }
    }

    private int rpcCodeFor(BizException ex) {
        return switch (ex.getCode()) {
            case 400 -> McpSchema.ErrorCodes.INVALID_PARAMS;
            case 401 -> RPC_UNAUTHORIZED;
            case 403 -> RPC_FORBIDDEN;
            case 404 -> McpSchema.ErrorCodes.INVALID_PARAMS;
            default -> McpSchema.ErrorCodes.INTERNAL_ERROR;
        };
    }

    private String chineseSummary(BizException ex) {
        String detail = ex.getMessage() == null ? "" : ex.getMessage();
        String prefix = switch (ex.getCode()) {
            case 400 -> "请求参数错误";
            case 401 -> "认证失败";
            case 403 -> "无权调用该工具";
            case 404 -> "工具不存在";
            case 409 -> "请求冲突";
            case 429 -> "请求过于频繁";
            default -> "工具调用失败";
        };
        return detail.isBlank() ? prefix : prefix + "：" + detail;
    }

    private Map<String, Object> errorBody(Object id, int code, String message) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("code", code);
        error.put("message", message);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("jsonrpc", McpSchema.JSONRPC_VERSION);
        body.put("id", id);
        body.put("error", error);
        return body;
    }

    private static final class RpcException extends RuntimeException {

        private final int code;

        private RpcException(int code, String message) {
            super(message);
            this.code = code;
        }
    }
}
