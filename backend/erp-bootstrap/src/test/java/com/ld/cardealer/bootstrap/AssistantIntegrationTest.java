package com.ld.cardealer.bootstrap;

import com.cxl.ai.copilot.assistant.application.AssistantChatService;
import com.cxl.ai.copilot.assistant.autoconfigure.AiAssistantProperties;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeBundleLoader;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeModels;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeSearchService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.assistant.knowledge.ErpKnowledgeBundleLoader;
import com.ld.cardealer.assistant.spi.ErpPrincipalResolver;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class AssistantIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private KnowledgeBundleLoader bundleLoader;
    @Autowired
    private KnowledgeSearchService searchService;
    @Autowired
    private AssistantChatService chatService;
    @Autowired
    private AiAssistantProperties properties;

    @Test
    void knowledgeBundleIsSanitizedAndDeterministic() throws Exception {
        KnowledgeBundleLoader.KnowledgeBundle bundle = bundleLoader.bundle();
        assertThat(bundle.chunks()).isNotEmpty();
        assertThat(bundleLoader.verifyAgainstManifest()).isEmpty();
        String joined = bundle.chunks().stream()
                .map(KnowledgeModels.Chunk::content)
                .reduce("", (left, right) -> left + "\n" + right);
        assertThat(joined).doesNotContain("_api_", "/api/");
        assertThat(joined).doesNotContainPattern("\\b[sS][aA][lL]_[a-zA-Z0-9_]+");
        assertThat(joined).doesNotContainPattern("\\b(?i)select\\s+.*\\s+from\\b");
        assertThat(joined).doesNotContainPattern("\\b[A-Z][a-z0-9]+(?:[A-Z][a-z0-9]+)+\\b");
        assertThat(bundle.unsupported()).anySatisfy(item ->
                assertThat(item.text()).contains("不支持薪酬发薪", "个税核算"));

        String first = objectMapper.writeValueAsString(bundle.manifest());
        KnowledgeBundleLoader reloaded = new ErpKnowledgeBundleLoader(objectMapper, properties);
        reloaded.load();
        String second = objectMapper.writeValueAsString(reloaded.bundle().manifest());
        assertThat(second).isEqualTo(first);
        assertThat(reloaded.verifyAgainstManifest()).isEmpty();
    }

    @Test
    void ac1OfflineSalesQuestionReturnsGroundedSectionsAndPermittedRoutes() throws Exception {
        String sales = login(1001, "sales-a1");
        String body = chatStream(sales, """
                {"question":"新车订单满足什么条件才能交车？","currentPath":"/sales-orders"}
                """);
        assertThat(body).contains("event:delta", "event:references", "event:routes", "event:done");
        assertThat(body).contains("PDI", "合同", "合格证").doesNotContain("/finance/periods");
        String messageId = sessionMessageId(body);
        String fallbackMode = jdbcTemplate.queryForObject(
                "SELECT fallback_mode FROM ai_assistant_message WHERE id = ?", String.class, Long.parseLong(messageId));
        assertThat(fallbackMode).isEqualTo("OFFLINE_SEARCH");
    }

    @Test
    void offlineAnswerKeepsStepNumbersAndLineBreaks() throws Exception {
        String sales = login(1001, "sales-a1");
        String body = chatStream(sales, """
                {"question":"怎么新建客户主档？","currentPath":"/master/customers"}
                """);
        assertThat(body).contains("1. 进入“[客户主档](/master/customers)”，点击“新建客户”。");
        assertThat(body).contains("2. 填写姓名、手机号，身份证号可选");
        assertThat(body).contains("\\n2. 填写姓名");
    }

    @Test
    void ac2SalesConsultantCannotSeeFinancePeriodRoute() throws Exception {
        String sales = login(1001, "sales-a1");
        long userId = userId(1001, "sales-a1");
        TenantContext.CurrentUser user = new TenantContext.CurrentUser(
                1001, userId, "李销售", 1101, List.of("SALES_CONSULTANT"), "SELF", "HUMAN", null);
        List<KnowledgeModels.Route> routes = searchService.permittedRoutes(ErpPrincipalResolver.toPrincipal(user));
        assertThat(routes).noneMatch(route -> route.path().equals("/finance/periods"));
        assertThat(routes).anyMatch(route -> route.path().equals("/sales-orders"));

        String salesBody = chatStream(sales, """
                {"question":"怎么把上个月已经关账的账期重新打开？","currentPath":"/sales-orders"}
                """);
        assertThat(salesBody).contains("反关账").doesNotContain("/finance/periods");

        String finance = login(1001, "gfinance-a");
        String financeBody = chatStream(finance, """
                {"question":"怎么把上个月已经关账的账期重新打开？","currentPath":"/finance/periods"}
                """);
        assertThat(financeBody).contains("/finance/periods");
    }

    @Test
    void ac3UnsupportedQuestionStatesBoundary() throws Exception {
        String sales = login(1001, "sales-a1");
        String body = chatStream(sales, """
                {"question":"怎么在系统里给员工算工资和扣个税？"}
                """);
        assertThat(body).contains("不支持", "薪酬", "个税", "绩效考核");
        assertThat(body).doesNotContain("hr/performance");
    }

    @Test
    void ac4OfflineModeWorksWithoutKey() throws Exception {
        assertThat(properties.isOnline()).isFalse();
        AssistantModelsResponse suggestions = suggestions(login(1001, "sales-a1"), "/sales-orders");
        assertThat(suggestions.mode()).isEqualTo("offline");
        assertThat(suggestions.questions()).hasSizeBetween(3, 5);
    }

    @Test
    void ac5OwnerAndTenantIsolationEnforcedForEveryRole() throws Exception {
        String sales = login(1001, "sales-a1");
        String admin = login(1001, "admin-a");
        String tenantB = login(1002, "sales-b1");
        JsonNode session = body(post("/api/assistant/sessions")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"隔离测试\",\"lastPagePath\":\"/sales-orders\"}"));
        String sessionId = session.get("id").asText();

        mockMvc.perform(get("/api/assistant/sessions/" + sessionId)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/assistant/sessions/" + sessionId)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/assistant/sessions/" + sessionId)
                        .header("Authorization", "Bearer " + tenantB))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/assistant/sessions/" + sessionId)
                        .header("Authorization", "Bearer " + tenantB))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/assistant/sessions/" + sessionId)
                        .header("Authorization", "Bearer " + sales))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/assistant/sessions/" + sessionId)
                        .header("Authorization", "Bearer " + sales))
                .andExpect(status().isOk());
    }

    @Test
    void ac6FeedbackPersistsAndRateLimitAndValidationWork() throws Exception {
        String sales = login(1001, "sales-a1");
        // Validation: empty and too long questions return 400.
        mockMvc.perform(post("/api/assistant/chat/stream")
                        .header("Authorization", "Bearer " + sales)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/assistant/chat/stream")
                        .header("Authorization", "Bearer " + sales)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"" + "问".repeat(1001) + "\"}"))
                .andExpect(status().isBadRequest());

        String body = chatStream(sales, "{\"question\":\"怎么发起跨店调拨？\"}");
        String messageId = sessionMessageId(body);
        assertThat(messageId).isNotBlank();
        JsonNode feedback = body(post("/api/assistant/messages/" + messageId + "/feedback")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"feedback\":\"DOWN\",\"reason\":\"步骤不准\"}"));
        assertThat(feedback.get("feedback").asText()).isEqualTo("DOWN");
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT feedback, feedback_reason FROM ai_assistant_message WHERE id = ?", Long.parseLong(messageId));
        assertThat(row.get("feedback")).isEqualTo("DOWN");
        assertThat(row.get("feedback_reason")).isEqualTo("步骤不准");

        // Same tenant, another user cannot submit feedback on this message.
        String gm = login(1001, "gm-a1");
        mockMvc.perform(post("/api/assistant/messages/" + messageId + "/feedback")
                        .header("Authorization", "Bearer " + gm)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"feedback\":\"UP\"}"))
                .andExpect(status().isNotFound());

        // Rate limit: exceed per-minute quota (10) for a fresh user.
        String limitedUser = "sa-a1";
        String limitedToken = login(1001, limitedUser);
        int limit = properties.getRateLimit().getPerMinute();
        String limiterKey = "assistant:1001:" + userId(1001, limitedUser) + ":minute";
        boolean saw429 = false;
        for (int i = 0; i < limit + 5; i += 1) {
            MvcResult attempt = mockMvc.perform(post("/api/assistant/chat/stream")
                            .header("Authorization", "Bearer " + limitedToken)
                            .header("X-Store-Id", "1101")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"question\":\"日终对账差异怎么处理？\"}"))
                    .andReturn();
            if (attempt.getResponse().getStatus() == 429) {
                assertThat(attempt.getResponse().getHeader("Retry-After")).isNotBlank();
                saw429 = true;
                break;
            }
            if (attempt.getRequest().isAsyncStarted()) {
                mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                .asyncDispatch(attempt))
                        .andReturn();
            }
        }
        assertThat(saw429).as("per-minute assistant rate limit should return 429 with Retry-After for " + limiterKey)
                .isTrue();
        mockMvc.perform(post("/api/assistant/chat/stream")
                        .header("Authorization", "Bearer " + limitedToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"日终对账差异怎么处理？\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
    }

    @Test
    void sessionHistoryReturnsOwnMessagesAndCleanupRemovesExpiredSessions() throws Exception {
        String sales = login(1001, "sales-a1");
        JsonNode session = body(post("/api/assistant/sessions")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"历史测试\"}"));
        String sessionId = session.get("id").asText();
        chatStream(sales, """
                {"sessionId":"%s","question":"配件 FIFO 领料怎么操作？"}
                """.formatted(sessionId));
        JsonNode detail = body(get("/api/assistant/sessions/" + sessionId)
                .header("Authorization", "Bearer " + sales));
        assertThat(detail.get("messages")).hasSizeGreaterThanOrEqualTo(2);
        assertThat(detail.get("session").get("messageCount").asInt()).isGreaterThanOrEqualTo(2);

        // Force an old session and verify cleanup removes it.
        jdbcTemplate.update("""
                UPDATE ai_assistant_session SET updated_at = ?, created_at = ? WHERE id = ?
                """, LocalDateTime.now().minusDays(120), LocalDateTime.now().minusDays(120), Long.parseLong(sessionId));
        int removed = chatService.cleanupExpiredSessions(LocalDateTime.now());
        assertThat(removed).isGreaterThanOrEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ai_assistant_session WHERE id = ?", Integer.class, Long.parseLong(sessionId)))
                .isZero();
    }

    @Test
    void mockLlmTimeoutFallsBackToOfflineWithLlmError() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            try {
                Thread.sleep(1800);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            byte[] response = "{\"error\":\"timeout\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, response.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(response);
            }
        });
        server.start();
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        String previousBase = properties.getBaseUrl();
        String previousKey = properties.getApiKey();
        int previousFirstToken = properties.getFirstTokenTimeoutSeconds();
        int previousTimeout = properties.getTimeoutSeconds();
        try {
            properties.setBaseUrl(baseUrl);
            properties.setApiKey("mock-key");
            properties.setFirstTokenTimeoutSeconds(1);
            properties.setTimeoutSeconds(2);
            String sales = login(1001, "sales-a1");
            String body = chatStream(sales, "{\"question\":\"怎么发起跨店调拨？\"}");
            assertThat(body).contains("event:done", "LLM_ERROR", "离线检索");
            String messageId = sessionMessageId(body);
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT fallback_mode FROM ai_assistant_message WHERE id = ?",
                    String.class, Long.parseLong(messageId))).isEqualTo("LLM_ERROR");
        } finally {
            properties.setBaseUrl(previousBase);
            properties.setApiKey(previousKey);
            properties.setFirstTokenTimeoutSeconds(previousFirstToken);
            properties.setTimeoutSeconds(previousTimeout);
            server.stop(0);
        }
    }

    @Test
    void mockLlmAnswerOnlyLinksPermittedRoutesAndReturnsFinalContent() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            String answer = "1. 进入“[客户主档](/master/customers)”，点击“新建客户”。\\n"
                    + "2. 进入“[账期管理](/finance/periods)”，查看账期。\\n"
                    + "3. 查看客户主档。";
            String event = "data: " + objectMapper.writeValueAsString(Map.of(
                    "choices", List.of(Map.of(
                            "delta", Map.of("content", answer),
                            "finish_reason", "stop"
                    ))
            )) + "\n\ndata: [DONE]\n\n";
            byte[] response = event.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, response.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(response);
            }
        });
        server.start();
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        String previousBase = properties.getBaseUrl();
        String previousKey = properties.getApiKey();
        try {
            properties.setBaseUrl(baseUrl);
            properties.setApiKey("mock-key");
            String sales = login(1001, "sales-a1");
            String body = chatStream(sales, """
                    {"question":"怎么新建客户主档？","currentPath":"/master/customers"}
                    """);
            assertThat(body).contains("event:done", "\"content\"");
            assertThat(body).contains("[客户主档](/master/customers)");
            assertThat(body).contains("进入“账期管理”");
            assertThat(body).contains("查看客户主档");
            assertThat(body).contains("\\n2. 进入");
            assertThat(body).doesNotContain("[账期管理](/finance/periods)");
        } finally {
            properties.setBaseUrl(previousBase);
            properties.setApiKey(previousKey);
            server.stop(0);
        }
    }

    private AssistantModelsResponse suggestions(String token, String currentPath) throws Exception {
        JsonNode data = body(get("/api/assistant/suggestions")
                .header("Authorization", "Bearer " + token)
                .param("currentPath", currentPath));
        List<String> questions = new java.util.ArrayList<>();
        for (JsonNode node : data.get("questions")) {
            questions.add(node.get("question").asText());
        }
        return new AssistantModelsResponse(data.get("mode").asText(), questions);
    }

    private String sessionMessageId(String body) throws Exception {
        String messageId = "";
        for (String line : body.split("\n")) {
            if (!line.startsWith("data:")) {
                continue;
            }
            String payload = line.substring(5).trim();
            if (!payload.startsWith("{")) {
                continue;
            }
            try {
                JsonNode node = objectMapper.readTree(payload);
                if (node.hasNonNull("messageId")) {
                    messageId = node.get("messageId").asText();
                }
            } catch (Exception ignored) {
                // ignore partial payload
            }
        }
        return messageId;
    }

    private String chatStream(String token, String json) throws Exception {
        MvcResult started = mockMvc.perform(post("/api/assistant/chat/stream")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.request().asyncStarted())
                .andReturn();
        MvcResult completed = mockMvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch(started))
                .andReturn();
        assertThat(completed.getRequest().isAsyncStarted())
                .as("SSE stream should complete within async timeout")
                .isFalse();
        return started.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private long userId(long tenantId, String username) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM sys_user WHERE tenant_id = ? AND username = ?",
                Long.class, tenantId, username);
    }

    private String login(long tenantId, String username) throws Exception {
        JsonNode body = body(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"tenantId":%d,"username":"%s","password":"%s"}
                        """.formatted(tenantId, username, PASSWORD)));
        return body.get("token").asText();
    }

    private JsonNode body(MockHttpServletRequestBuilder builder) throws Exception {
        String json = mockMvc.perform(builder)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).get("data");
    }

    private record AssistantModelsResponse(String mode, List<String> questions) {
    }
}
