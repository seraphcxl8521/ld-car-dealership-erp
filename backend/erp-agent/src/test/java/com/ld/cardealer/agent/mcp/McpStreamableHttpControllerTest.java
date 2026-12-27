package com.ld.cardealer.agent.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.agent.config.AgentProperties;
import com.ld.cardealer.agent.gateway.AgentGatewayExceptionHandler;
import com.ld.cardealer.agent.gateway.AgentToolExecutionService;
import com.ld.cardealer.agent.infrastructure.AgtOauthGrantMapper;
import com.ld.cardealer.agent.oauth.AgentAuthContext;
import com.ld.cardealer.agent.tool.AgentPiiSanitizer;
import com.ld.cardealer.agent.tool.AgentRiskLevel;
import com.ld.cardealer.agent.tool.AgentTool;
import com.ld.cardealer.agent.tool.AgentToolContext;
import com.ld.cardealer.agent.tool.AgentToolRegistry;
import com.ld.cardealer.agent.tool.AgentToolResult;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.security.InMemoryRateLimiter;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class McpStreamableHttpControllerTest {

    private static final TenantContext.CurrentUser SALES_USER = new TenantContext.CurrentUser(
            1L, 100L, "销售顾问", 10L, List.of("SALES_CONSULTANT"), "STORE", "AGENT", 100L);
    private static final TenantContext.CurrentUser GM_USER = new TenantContext.CurrentUser(
            1L, 200L, "门店总经理", 10L, List.of("STORE_GM"), "STORE", "AGENT", 200L);

    private final ObjectMapper objectMapper = new ObjectMapper();
    private AgentProperties properties;
    private MockMvc mockMvc;
    private AtomicReference<Map<String, Object>> capturedArguments;

    @BeforeEach
    void setUp() {
        properties = new AgentProperties();
        properties.getRateLimit().setPerMinute(100);
        properties.getRateLimit().setPerDay(1000);
        capturedArguments = new AtomicReference<>(Map.of());
        TenantContext.set(SALES_USER);
        AgentAuthContext.set(new AgentAuthContext("client-a", null, List.of(10L), List.of("erp:l1:read")));
        mockMvc = buildMockMvc(List.of(
                tool("public_tool", List.of(), (ctx, args) -> {
                    capturedArguments.set(args);
                    return AgentToolResult.ok(Map.of("echo", args.getOrDefault("keyword", "")));
                }),
                tool("gm_tool", List.of("role:STORE_GM"),
                        (ctx, args) -> AgentToolResult.ok(Map.of("secret", "gm")))));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        AgentAuthContext.clear();
    }

    private MockMvc buildMockMvc(List<AgentTool> tools) {
        AgentToolExecutionService executionService = new AgentToolExecutionService(
                properties,
                new AgentToolRegistry(tools),
                new AgentPiiSanitizer(objectMapper),
                new InMemoryRateLimiter(),
                new CapturingAuditService(),
                mock(AgtOauthGrantMapper.class),
                objectMapper);
        McpStreamableHttpController controller =
                new McpStreamableHttpController(executionService, properties, objectMapper);
        return MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new AgentGatewayExceptionHandler())
                .build();
    }

    @Test
    void initializeReturnsServerInfoCapabilitiesAndNegotiatedProtocolVersion() throws Exception {
        String body = """
                {"jsonrpc":"2.0","id":1,"method":"initialize",
                 "params":{"protocolVersion":"2025-03-26",
                           "capabilities":{},
                           "clientInfo":{"name":"test-client","version":"1.0"}}}
                """;

        mockMvc.perform(post("/mcp").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.jsonrpc").value("2.0"))
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.result.protocolVersion").value("2025-03-26"))
                .andExpect(jsonPath("$.result.capabilities.tools.listChanged").value(false))
                .andExpect(jsonPath("$.result.serverInfo.name").value("ld-car-dealership-erp"))
                .andExpect(jsonPath("$.result.serverInfo.version").value("1.0.0"));

        String unknownVersion = """
                {"jsonrpc":"2.0","id":"init-2","method":"initialize",
                 "params":{"protocolVersion":"1999-01-01","capabilities":{},
                           "clientInfo":{"name":"old-client","version":"0.1"}}}
                """;
        mockMvc.perform(post("/mcp").contentType(MediaType.APPLICATION_JSON).content(unknownVersion))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("init-2"))
                .andExpect(jsonPath("$.result.protocolVersion").value("2025-03-26"));
    }

    @Test
    void notificationsInitializedReturns202WithNoBody() throws Exception {
        String body = """
                {"jsonrpc":"2.0","method":"notifications/initialized"}
                """;

        mockMvc.perform(post("/mcp").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isAccepted())
                .andExpect(content().string(""));
    }

    @Test
    void pingReturnsEmptyResultObject() throws Exception {
        String body = """
                {"jsonrpc":"2.0","id":7,"method":"ping"}
                """;

        mockMvc.perform(post("/mcp").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jsonrpc").value("2.0"))
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.result").isEmpty());
    }

    @Test
    void toolsListFiltersVisibleToolsByCurrentTenantContextRole() throws Exception {
        String body = """
                {"jsonrpc":"2.0","id":2,"method":"tools/list"}
                """;

        String salesResponse = mockMvc.perform(post("/mcp")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode salesTools = objectMapper.readTree(salesResponse).path("result").path("tools");
        assertThat(salesTools).hasSize(1);
        assertThat(salesTools.get(0).path("name").asText()).isEqualTo("public_tool");
        assertThat(salesTools.get(0).path("description").asText()).isEqualTo("public_tool");
        assertThat(salesTools.get(0).path("inputSchema").path("type").asText()).isEqualTo("object");
        assertThat(salesTools.get(0).path("inputSchema").path("properties").path("keyword").path("type").asText())
                .isEqualTo("string");

        TenantContext.set(GM_USER);
        String gmResponse = mockMvc.perform(post("/mcp")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode gmTools = objectMapper.readTree(gmResponse).path("result").path("tools");
        assertThat(gmTools).hasSize(2);
        assertThat(gmTools.findValuesAsText("name")).containsExactly("public_tool", "gm_tool");
    }

    @Test
    void toolsCallDelegatesToExecutionServiceAndWrapsStructuredResult() throws Exception {
        String body = """
                {"jsonrpc":"2.0","id":3,"method":"tools/call",
                 "params":{"name":"public_tool","arguments":{"keyword":"VIN001"}}}
                """;

        String response = mockMvc.perform(post("/mcp")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(capturedArguments.get()).containsEntry("keyword", "VIN001");
        JsonNode result = objectMapper.readTree(response).path("result");
        assertThat(result.path("isError").asBoolean()).isFalse();
        assertThat(result.path("content")).hasSize(1);
        assertThat(result.path("content").get(0).path("type").asText()).isEqualTo("text");
        JsonNode payload = objectMapper.readTree(result.path("content").get(0).path("text").asText());
        assertThat(payload.path("success").asBoolean()).isTrue();
        assertThat(payload.path("data").path("echo").asText()).isEqualTo("VIN001");
    }

    @Test
    void toolsCallReturnsMcpErrorResultForBizException() throws Exception {
        String body = """
                {"jsonrpc":"2.0","id":4,"method":"tools/call",
                 "params":{"name":"gm_tool","arguments":{}}}
                """;

        String response = mockMvc.perform(post("/mcp")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        JsonNode result = objectMapper.readTree(response).path("result");
        assertThat(result.path("isError").asBoolean()).isTrue();
        assertThat(result.path("content").get(0).path("text").asText())
                .startsWith("无权调用该工具");
    }

    @Test
    void rateLimitedToolsCallReturns429WithRetryAfter() throws Exception {
        properties.getRateLimit().setPerMinute(1);
        String body = """
                {"jsonrpc":"2.0","id":5,"method":"tools/call",
                 "params":{"name":"public_tool","arguments":{"keyword":"first"}}}
                """;

        mockMvc.perform(post("/mcp").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.isError").value(false));

        mockMvc.perform(post("/mcp").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value(429));
    }

    @Test
    void acceptsSseResponseWhenClientOnlyAcceptsEventStream() throws Exception {
        String body = """
                {"jsonrpc":"2.0","id":6,"method":"ping"}
                """;

        mockMvc.perform(post("/mcp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("event: message")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"result\":{}")));
    }

    @Test
    void getAndDeleteFollowStreamableHttpLifecycle() throws Exception {
        mockMvc.perform(get("/mcp"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string("Allow", "POST, DELETE"));
        mockMvc.perform(delete("/mcp"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
    }

    @Test
    void disabledGatewayReturns503() throws Exception {
        properties.setEnabled(false);
        String body = """
                {"jsonrpc":"2.0","id":8,"method":"ping"}
                """;

        mockMvc.perform(post("/mcp").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isServiceUnavailable());
        mockMvc.perform(get("/mcp"))
                .andExpect(status().isServiceUnavailable());
        mockMvc.perform(delete("/mcp"))
                .andExpect(status().isServiceUnavailable());
    }

    private AgentTool tool(String name, List<String> permissions,
                           BiFunction<AgentToolContext, Map<String, Object>, AgentToolResult> executor) {
        return new AgentTool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String title() {
                return name;
            }

            @Override
            public String description() {
                return name;
            }

            @Override
            public AgentRiskLevel riskLevel() {
                return AgentRiskLevel.L1_READ;
            }

            @Override
            public String inputSchemaJson() {
                return """
                        {"type":"object","properties":{"keyword":{"type":"string"}}}
                        """;
            }

            @Override
            public List<String> requiredPermissions() {
                return permissions;
            }

            @Override
            public AgentToolResult execute(AgentToolContext context, Map<String, Object> arguments) {
                return executor.apply(context, arguments);
            }
        };
    }

    private static class CapturingAuditService extends AuditService {
        private final List<String> actions = new ArrayList<>();

        CapturingAuditService() {
            super((JdbcTemplate) null);
        }

        @Override
        public void record(String category, String action, String targetType, Long targetId,
                           String bizNo, String vin, String summary, String result) {
            actions.add(action);
        }
    }
}
