package com.ld.cardealer.assistant.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ld.cardealer.assistant.api.AssistantModels;
import com.ld.cardealer.assistant.config.AssistantProperties;
import com.ld.cardealer.assistant.domain.AiAssistantMessage;
import com.ld.cardealer.assistant.domain.AiAssistantSession;
import com.ld.cardealer.assistant.infrastructure.AssistantMessageMapper;
import com.ld.cardealer.assistant.infrastructure.AssistantSessionMapper;
import com.ld.cardealer.assistant.knowledge.KnowledgeBundleLoader;
import com.ld.cardealer.assistant.knowledge.KnowledgeModels;
import com.ld.cardealer.assistant.knowledge.KnowledgeSearchService;
import com.ld.cardealer.assistant.llm.OpenAiCompatClient;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.port.ActiveTenantQuery;
import com.ld.cardealer.infra.security.RateLimiter;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class AssistantChatService {

    private static final Logger log = LoggerFactory.getLogger(AssistantChatService.class);
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final int MAX_QUESTION_LENGTH = 1000;
    private static final int HISTORY_ROUNDS = 6;
    private static final int MAX_TOOL_ROUNDS = 3;
    private static final String PRIVACY_HINT = "请勿输入客户手机号、身份证号等敏感信息。";

    private final AssistantProperties properties;
    private final AssistantSessionMapper sessionMapper;
    private final AssistantMessageMapper messageMapper;
    private final KnowledgeBundleLoader bundleLoader;
    private final KnowledgeSearchService searchService;
    private final OpenAiCompatClient llmClient;
    private final RateLimiter rateLimiter;
    private final ActiveTenantQuery activeTenantQuery;
    private final ObjectMapper objectMapper;
    private final ExecutorService executor = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "assistant-chat-worker");
        thread.setDaemon(true);
        return thread;
    });

    public AssistantChatService(AssistantProperties properties,
                                AssistantSessionMapper sessionMapper,
                                AssistantMessageMapper messageMapper,
                                KnowledgeBundleLoader bundleLoader,
                                KnowledgeSearchService searchService,
                                OpenAiCompatClient llmClient,
                                RateLimiter rateLimiter,
                                ActiveTenantQuery activeTenantQuery,
                                ObjectMapper objectMapper) {
        this.properties = properties;
        this.sessionMapper = sessionMapper;
        this.messageMapper = messageMapper;
        this.bundleLoader = bundleLoader;
        this.searchService = searchService;
        this.llmClient = llmClient;
        this.rateLimiter = rateLimiter;
        this.activeTenantQuery = activeTenantQuery;
        this.objectMapper = objectMapper;
    }

    public AssistantModels.SuggestionsResponse suggestions(String currentPath) {
        TenantContext.CurrentUser current = TenantContext.require();
        List<AssistantModels.SuggestedQuestion> questions = new ArrayList<>();
        List<String> raw = searchService.suggestedQuestions(current, currentPath);
        for (int i = 0; i < raw.size(); i += 1) {
            questions.add(new AssistantModels.SuggestedQuestion("q" + (i + 1), raw.get(i)));
        }
        return new AssistantModels.SuggestionsResponse(
                questions,
                properties.isOnline() ? "online" : "offline",
                currentPath == null ? "" : currentPath.trim()
        );
    }

    public List<AssistantModels.SessionSummary> listSessions() {
        TenantContext.CurrentUser current = TenantContext.require();
        List<AiAssistantSession> sessions = sessionMapper.selectList(new LambdaQueryWrapper<AiAssistantSession>()
                .eq(AiAssistantSession::getTenantId, current.tenantId())
                .eq(AiAssistantSession::getUserId, current.userId())
                .eq(AiAssistantSession::getDeleted, false)
                .orderByDesc(AiAssistantSession::getUpdatedAt)
                .orderByDesc(AiAssistantSession::getId));
        return sessions.stream().map(this::toSummary).toList();
    }

    public AssistantModels.SessionDetail getSession(String sessionId) {
        TenantContext.CurrentUser current = TenantContext.require();
        AiAssistantSession session = requireOwnedSession(sessionId, current);
        List<AiAssistantMessage> messages = loadMessages(current, session.getId());
        return new AssistantModels.SessionDetail(
                toSummary(session),
                messages.stream().map(this::toMessageView).toList()
        );
    }

    public AssistantModels.SessionSummary createSession(AssistantModels.CreateSessionRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        AiAssistantSession session = new AiAssistantSession();
        session.setId(IdWorker.getId());
        session.setTenantId(current.tenantId());
        session.setUserId(current.userId());
        String title = request == null || request.title() == null || request.title().isBlank()
                ? "新会话" : truncate(request.title().trim(), 128);
        session.setTitle(title);
        session.setLastPagePath(request == null || request.lastPagePath() == null || request.lastPagePath().isBlank()
                ? null : truncate(request.lastPagePath().trim(), 256));
        session.setMessageCount(0);
        session.setDeleted(false);
        sessionMapper.insert(session);
        return toSummary(session);
    }

    public void deleteSession(String sessionId) {
        TenantContext.CurrentUser current = TenantContext.require();
        AiAssistantSession session = requireOwnedSession(sessionId, current);
        session.setDeleted(true);
        sessionMapper.updateById(session);
    }

    public AssistantModels.FeedbackResponse submitFeedback(String messageId, AssistantModels.FeedbackRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        String feedback = request == null || request.feedback() == null ? "" : request.feedback().trim().toUpperCase(Locale.ROOT);
        if (!List.of("UP", "DOWN").contains(feedback)) {
            throw BizException.badRequest("feedback must be UP or DOWN");
        }
        String reason = request.reason() == null || request.reason().isBlank()
                ? null : truncate(request.reason().trim(), 256);
        AiAssistantMessage message = requireOwnedMessage(messageId, current);
        if (!"ASSISTANT".equals(message.getRole())) {
            throw BizException.badRequest("Only assistant messages can receive feedback");
        }
        message.setFeedback(feedback);
        message.setFeedbackReason(reason);
        messageMapper.updateById(message);
        return new AssistantModels.FeedbackResponse(String.valueOf(message.getId()), feedback, reason);
    }

    public RateLimiter.Decision checkRateLimit() {
        TenantContext.CurrentUser current = TenantContext.require();
        String userKey = current.tenantId() + ":" + current.userId();
        RateLimiter.Decision minute = rateLimiter.tryAcquire(
                "assistant:" + userKey + ":minute", properties.getRateLimit().getPerMinute(), 60);
        if (!minute.allowed()) {
            return minute;
        }
        RateLimiter.Decision day = rateLimiter.tryAcquire(
                "assistant:" + userKey + ":day", properties.getRateLimit().getPerDay(), 86400);
        if (!day.allowed()) {
            return day;
        }
        return RateLimiter.Decision.allow(minute.remaining());
    }

    public SseEmitter streamChat(AssistantModels.ChatRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (request == null || request.question() == null || request.question().trim().isEmpty()) {
            throw BizException.badRequest("question must not be empty");
        }
        String question = request.question().trim();
        if (question.length() > MAX_QUESTION_LENGTH) {
            throw BizException.badRequest("question must not exceed 1000 characters");
        }
        String currentPath = request.currentPath() == null || request.currentPath().isBlank()
                ? null : truncate(request.currentPath().trim(), 256);

        AiAssistantSession session;
        String requestedSessionId = request.sessionId() == null ? "" : request.sessionId().trim();
        if (requestedSessionId.isEmpty() || "new".equalsIgnoreCase(requestedSessionId)) {
            session = new AiAssistantSession();
            session.setId(IdWorker.getId());
            session.setTenantId(current.tenantId());
            session.setUserId(current.userId());
            session.setTitle(truncate(question, 32));
            session.setLastPagePath(currentPath);
            session.setMessageCount(0);
            session.setDeleted(false);
            sessionMapper.insert(session);
        } else {
            session = requireOwnedSession(requestedSessionId, current);
        }

        AiAssistantMessage userMessage = new AiAssistantMessage();
        userMessage.setId(IdWorker.getId());
        userMessage.setTenantId(current.tenantId());
        userMessage.setSessionId(session.getId());
        userMessage.setUserId(current.userId());
        userMessage.setRole("USER");
        userMessage.setContent(question);
        userMessage.setPagePath(currentPath);
        userMessage.setPromptTokens(0);
        userMessage.setCompletionTokens(0);
        userMessage.setLatencyMs(0);
        userMessage.setFallbackMode("LLM");
        messageMapper.insert(userMessage);

        List<AiAssistantMessage> history = loadHistory(current, session.getId(), userMessage.getId());

        session.setLastPagePath(currentPath);
        if (session.getMessageCount() == null) {
            session.setMessageCount(0);
        }
        session.setMessageCount(session.getMessageCount() + 1);
        int historicalCount = (int) history.stream()
                .filter(message -> "USER".equals(message.getRole())).count();
        if ("新会话".equals(session.getTitle()) || session.getTitle() == null || session.getTitle().isBlank()) {
            session.setTitle(truncate(question, 32));
        }
        sessionMapper.updateById(session);

        SseEmitter emitter = new SseEmitter(65_000L);
        Long sessionId = session.getId();
        Long userMessageId = userMessage.getId();
        executor.submit(() -> {
            TenantContext.set(current);
            long startedAt = System.nanoTime();
            try {
                sendEvent(emitter, "meta", Map.of(
                        "sessionId", String.valueOf(sessionId),
                        "userMessageId", String.valueOf(userMessageId),
                        "mode", properties.isOnline() ? "online" : "offline"
                ));
                AssistantReply reply = generateReply(current, question, currentPath, history, delta -> {
                    try {
                        sendEvent(emitter, "delta", Map.of("delta", delta));
                    } catch (IOException ex) {
                        throw new OpenAiCompatClient.LlmException("SSE send failed", ex);
                    }
                });
                sendEvent(emitter, "references", Map.of("references", reply.references()));
                sendEvent(emitter, "routes", Map.of("routes", reply.routes()));
                int latencyMs = (int) ((System.nanoTime() - startedAt) / 1_000_000L);
                AiAssistantMessage assistantMessage = persistAssistantMessage(
                        current, sessionId, reply, currentPath, latencyMs);
                sessionMapper.selectById(sessionId);
                sendEvent(emitter, "done", Map.of(
                        "messageId", String.valueOf(assistantMessage.getId()),
                        "sessionId", String.valueOf(sessionId),
                        "fallbackMode", reply.fallbackMode(),
                        "model", reply.model() == null ? "" : reply.model(),
                        "latencyMs", latencyMs,
                        "mode", "LLM".equals(reply.fallbackMode()) ? "online" : "offline",
                        "content", reply.content()
                ));
                emitter.complete();
            } catch (Exception ex) {
                log.warn("Assistant stream failed: {}", ex.getMessage());
                try {
                    sendEvent(emitter, "error", Map.of(
                            "message", "帮助助手暂时无法回答，请稍后重试。",
                            "fallbackMode", "OFFLINE_SEARCH"
                    ));
                } catch (Exception ignored) {
                    // emitter may already be closed by the client
                }
                emitter.complete();
            } finally {
                TenantContext.clear();
            }
        });
        return emitter;
    }

    private AssistantReply generateReply(TenantContext.CurrentUser current, String question, String currentPath,
                                         List<AiAssistantMessage> history,
                                         java.util.function.Consumer<String> deltaConsumer) {
        OfflineReply offline = buildOfflineReply(current, question, currentPath);
        if (!properties.isOnline()) {
            if (!offline.content().isEmpty()) {
                deltaConsumer.accept(offline.content());
            }
            return new AssistantReply(
                    offline.content(),
                    offline.references(),
                    offline.routes(),
                    null,
                    0,
                    0,
                    "OFFLINE_SEARCH"
            );
        }
        try {
            return callLlmWithTools(current, question, currentPath, history, offline, deltaConsumer);
        } catch (RuntimeException ex) {
            log.warn("LLM failed, falling back to offline search: {}", ex.getMessage());
            String content = offline.content();
            if (!offline.hasStrongHit()) {
                content = "当前外部模型暂时不可用，已切换为离线检索模式。" + (content.isEmpty()
                        ? "当前帮助文档暂未覆盖或系统暂不支持，请补充具体操作名称或换个问法。"
                        : content);
            } else {
                content = "当前外部模型暂时不可用，以下为离线检索结果：\n" + content;
            }
            if (!content.isEmpty()) {
                deltaConsumer.accept(content);
            }
            return new AssistantReply(
                    content,
                    offline.references(),
                    offline.routes(),
                    properties.effectiveModel(),
                    0,
                    0,
                    "LLM_ERROR"
            );
        }
    }

    private AssistantReply callLlmWithTools(TenantContext.CurrentUser current, String question, String currentPath,
                                            List<AiAssistantMessage> history, OfflineReply offline,
                                            java.util.function.Consumer<String> deltaConsumer) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("你是 4S 店车行集团 ERP 的帮助助手。必须遵守以下规则：\n");
        prompt.append("1. 只能依据提供的帮助知识包内容回答，禁止编造菜单、按钮、路径或规则（Grounded-only）。\n");
        prompt.append("2. 全程使用纯 4S 店业务语言，禁止输出数据库表名、字段名、Java 类名、原始 SQL 或内部 API 路径。\n");
        prompt.append("3. 当前用户无权访问的入口只说明流程与应联系岗位，不要输出该入口的跳转信息。\n");
        prompt.append("4. 遇到系统不支持清单中的能力，明确说明系统边界和现有替代路径。\n");
        prompt.append("5. 回答简洁，优先步骤与排查；不确定时明确说“当前帮助文档暂未覆盖或系统暂不支持”。\n");
        prompt.append("6. 默认使用简体中文回答，只有业务必需的缩写或专有名称保留英文（如 PDI、VIN、FIFO、CRM、ERP、SKU、ROI）。\n");
        prompt.append("7. 提到页面入口时使用 Markdown 链接 [页面名称](/path)，只能使用下面列出的入口。\n");
        prompt.append(PRIVACY_HINT).append(" 用户消息中如出现手机号、身份证号等敏感信息，不要复述。\n\n");
        prompt.append("当前页面路径：").append(currentPath == null ? "未知" : currentPath).append('\n');
        prompt.append("当前用户角色：").append(String.join(", ", current.roleCodes())).append('\n');
        if (offline.unsupported() != null) {
            prompt.append("识别到用户问题可能涉及系统边界：").append(offline.unsupported().text()).append('\n');
        }
        if (offline.guard() != null) {
            prompt.append("识别到常见拦截排查：").append(offline.guard().chunk().content()).append('\n');
        }
        prompt.append("当前用户可点击的站内入口（仅可使用以下列表中的入口）：\n");
        if (offline.allPermittedRoutes().isEmpty()) {
            prompt.append("- 无\n");
        } else {
            for (KnowledgeModels.Route route : offline.allPermittedRoutes()) {
                prompt.append("- ").append(route.title()).append(" ").append(route.path()).append('\n');
            }
        }
        if (!offline.references().isEmpty()) {
            prompt.append("\n检索到的帮助依据：\n");
            for (AssistantModels.ReferenceView ref : offline.references()) {
                KnowledgeModels.Chunk chunk = searchService.findSection(ref.docId(), ref.sectionId());
                if (chunk != null) {
                    prompt.append("【").append(chunk.docTitle()).append(" - ")
                            .append(chunk.sectionTitle()).append("】")
                            .append(chunk.content()).append("\n");
                }
            }
        }

        List<ObjectNode> messages = new ArrayList<>();
        messages.add(systemMessage(prompt.toString()));
        for (AiAssistantMessage item : history) {
            if ("USER".equals(item.getRole()) || "ASSISTANT".equals(item.getRole())) {
                messages.add(chatMessage("USER".equals(item.getRole()) ? "user" : "assistant",
                        item.getContent()));
            }
        }
        messages.add(chatMessage("user", question));

        List<OpenAiCompatClient.ToolSpec> tools = toolSpecs();
        StringBuilder emitted = new StringBuilder();
        int promptTokens = 0;
        int completionTokens = 0;
        for (int round = 0; round < MAX_TOOL_ROUNDS; round += 1) {
            OpenAiCompatClient.ChatResult result = llmClient.completeStreaming(
                    messages, tools,
                    delta -> {
                        emitted.append(delta);
                        deltaConsumer.accept(sanitizeRouteLinks(delta, offline.allPermittedRoutes()));
                    });
            promptTokens += result.promptTokens();
            completionTokens += result.completionTokens();
            if (result.toolCalls() == null || result.toolCalls().isEmpty()) {
                String content = !result.content().isEmpty() ? result.content() : emitted.toString();
                if (content.isBlank()) {
                    throw new OpenAiCompatClient.LlmException("Empty LLM response");
                }
                String sanitized = sanitizeRouteLinks(sanitizeLlmOutput(content), offline.allPermittedRoutes());
                sanitized = linkPageNames(sanitized, offline.allPermittedRoutes());
                List<AssistantModels.RouteView> linkedRoutes = mergeRouteViews(
                        offline.routes(), mentionedRoutes(sanitized, offline.allPermittedRoutes()));
                AssistantModels.ReferenceView[] refs = offline.references().toArray(new AssistantModels.ReferenceView[0]);
                return new AssistantReply(
                        sanitized,
                        List.of(refs),
                        linkedRoutes,
                        properties.effectiveModel(),
                        promptTokens,
                        completionTokens,
                        "LLM"
                );
            }
            if (!result.content().isBlank()) {
                emitted.append(result.content());
            }
            ObjectNode assistantWithTools = chatMessage("assistant", result.content());
            ArrayNode toolCallsNode = assistantWithTools.putArray("tool_calls");
            List<ObjectNode> toolMessages = new ArrayList<>();
            for (OpenAiCompatClient.ToolCall call : result.toolCalls()) {
                ObjectNode toolCallNode = toolCallsNode.addObject();
                toolCallNode.put("id", call.id());
                toolCallNode.put("type", "function");
                ObjectNode function = toolCallNode.putObject("function");
                function.put("name", call.name());
                function.put("arguments", normalizeJson(call.argumentsJson()));
                toolMessages.add(toolMessage(call.id(), executeTool(current, call)));
            }
            messages.add(assistantWithTools);
            messages.addAll(toolMessages);
        }
        throw new OpenAiCompatClient.LlmException("LLM tool calling exceeded max rounds");
    }

    private String executeTool(TenantContext.CurrentUser current, OpenAiCompatClient.ToolCall call) {
        try {
            JsonNode args = objectMapper.readTree(
                    call.argumentsJson() == null || call.argumentsJson().isBlank()
                            ? "{}" : call.argumentsJson());
            String name = call.name();
            if ("search_help_docs".equals(name)) {
                String query = args.path("query").asText("");
                String module = args.path("module").asText("");
                List<KnowledgeModels.SearchHit> hits = searchService.searchTop(query, module, 5);
                List<Map<String, Object>> payload = new ArrayList<>();
                for (KnowledgeModels.SearchHit hit : hits) {
                    KnowledgeModels.Chunk chunk = hit.chunk();
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("docId", chunk.docId());
                    row.put("docTitle", chunk.docTitle());
                    row.put("sectionId", chunk.sectionId());
                    row.put("sectionTitle", chunk.sectionTitle());
                    row.put("module", chunk.module());
                    row.put("content", truncate(chunk.content(), 900));
                    payload.add(row);
                }
                return objectMapper.writeValueAsString(payload);
            }
            if ("get_help_section".equals(name)) {
                String docId = args.path("docId").asText("");
                String sectionId = args.path("sectionId").asText("");
                KnowledgeModels.Chunk chunk = searchService.findSection(docId, sectionId);
                if (chunk == null) {
                    return "{\"found\":false}";
                }
                return objectMapper.writeValueAsString(Map.of(
                        "found", true,
                        "docId", chunk.docId(),
                        "docTitle", chunk.docTitle(),
                        "sectionId", chunk.sectionId(),
                        "sectionTitle", chunk.sectionTitle(),
                        "content", truncate(chunk.content(), 1200)
                ));
            }
            if ("lookup_permitted_routes".equals(name)) {
                String keyword = args.path("keyword").asText("");
                List<KnowledgeModels.Route> routes = searchService.lookupPermittedRoutes(current, keyword, 5);
                List<Map<String, String>> payload = new ArrayList<>();
                for (KnowledgeModels.Route route : routes) {
                    payload.add(Map.of("path", route.path(), "title", route.title(), "module", route.module()));
                }
                return objectMapper.writeValueAsString(payload);
            }
            return objectMapper.writeValueAsString(Map.of("error", "unknown tool"));
        } catch (Exception ex) {
            return "{\"error\":\"tool failed\"}";
        }
    }

    private List<OpenAiCompatClient.ToolSpec> toolSpecs() {
        return List.of(
                new OpenAiCompatClient.ToolSpec(
                        "search_help_docs",
                        "在只读帮助知识包中检索脱敏后的帮助章节片段",
                        Map.of(
                                "type", "object",
                                "properties", Map.of(
                                        "query", Map.of("type", "string", "description", "用户问题关键词"),
                                        "module", Map.of("type", "string", "description", "可选模块：sales/vehicle/finance/aftersales/iam/master/crm/analytics/hr/approval/audit/platform/assistant")
                                ),
                                "required", List.of("query")
                        )
                ),
                new OpenAiCompatClient.ToolSpec(
                        "get_help_section",
                        "按文档编号与章节编号读取完整帮助章节",
                        Map.of(
                                "type", "object",
                                "properties", Map.of(
                                        "docId", Map.of("type", "string"),
                                        "sectionId", Map.of("type", "string")
                                ),
                                "required", List.of("docId", "sectionId")
                        )
                ),
                new OpenAiCompatClient.ToolSpec(
                        "lookup_permitted_routes",
                        "在当前用户有权限的站内路由中按关键词查找可跳转入口",
                        Map.of(
                                "type", "object",
                                "properties", Map.of(
                                        "keyword", Map.of("type", "string", "description", "页面名称或业务关键词")
                                ),
                                "required", List.of("keyword")
                        )
                )
        );
    }

    private OfflineReply buildOfflineReply(TenantContext.CurrentUser current, String question, String currentPath) {
        List<KnowledgeModels.Route> allPermitted = searchService.permittedRoutes(current);
        KnowledgeModels.UnsupportedItem unsupported = searchService.matchUnsupported(question);
        if (unsupported != null) {
            String content = "该问题属于当前系统不支持的能力：" + unsupported.text()
                    + "\n如果你需要了解现有替代流程，可以继续按当前岗位相关的入口提问。";
            return new OfflineReply(content, List.of(), List.of(), unsupported, null, allPermitted, true);
        }
        KnowledgeModels.SearchHit guard = searchService.bestGuardMatch(question);
        String module = moduleFromPath(currentPath);
        List<KnowledgeModels.SearchHit> hits = searchService.search(
                question, null, 3, module == null ? List.of() : List.of(module)).hits();
        if (hits.isEmpty()) {
            String content = "当前帮助文档暂未覆盖这个问题，或系统暂不支持该操作。"
                    + "\n可以尝试换一种更具体的问法（例如“怎么发起跨店调拨”“交车被拦截怎么办”）。";
            List<KnowledgeModels.Route> routes = relevantRoutes(allPermitted, question, module, 0);
            return new OfflineReply(content, List.of(), toRouteViews(routes), null, guard, allPermitted, false);
        }
        LinkedHashSet<AssistantModels.ReferenceView> references = new LinkedHashSet<>();
        StringBuilder content = new StringBuilder();
        if (guard != null) {
            content.append("常见拦截排查：").append(guard.chunk().content()).append("\n\n");
        } else {
            content.append("根据帮助手册，可以按以下要点操作：\n\n");
        }
        StringBuilder body = new StringBuilder();
        int index = 1;
        for (KnowledgeModels.SearchHit hit : hits) {
            KnowledgeModels.Chunk chunk = hit.chunk();
            references.add(new AssistantModels.ReferenceView(
                    chunk.docId(),
                    chunk.docTitle(),
                    chunk.sectionId(),
                    chunk.sectionTitle(),
                    chunk.source()
            ));
            content.append(index++).append(". ").append(chunk.docTitle())
                    .append(" · ").append(chunk.sectionTitle()).append("\n");
            body.append(excerpt(chunk.content(), 600)).append("\n\n");
        }
        int matchedModule = hits.get(0).chunk().module() != null ? 1 : 0;
        List<KnowledgeModels.Route> routes = relevantRoutes(
                allPermitted, question + " " + hits.get(0).chunk().sectionTitle() + " " + hits.get(0).chunk().module(),
                module, matchedModule);
        List<KnowledgeModels.Route> mentioned = mentionedRoutes(body.toString(), allPermitted);
        List<KnowledgeModels.Route> linkedRoutes = mergeRoutes(routes, mentioned);
        String linkedBody = linkPageNames(body.toString(), linkedRoutes);
        String linkedContent = content.toString() + linkedBody
                + "当前为离线检索模式，以上内容摘自内置帮助手册；若入口未显示，说明当前角色无该页面权限。";
        return new OfflineReply(linkedContent, List.copyOf(references), toRouteViews(linkedRoutes),
                null, guard, allPermitted, true);
    }

    private List<KnowledgeModels.Route> mergeRoutes(List<KnowledgeModels.Route> primary,
                                                    List<KnowledgeModels.Route> secondary) {
        Map<String, KnowledgeModels.Route> merged = new LinkedHashMap<>();
        for (KnowledgeModels.Route route : primary) {
            merged.putIfAbsent(route.path(), route);
        }
        for (KnowledgeModels.Route route : secondary) {
            merged.putIfAbsent(route.path(), route);
        }
        return merged.values().stream().limit(6).toList();
    }

    private List<AssistantModels.RouteView> mergeRouteViews(List<AssistantModels.RouteView> primary,
                                                            List<KnowledgeModels.Route> secondary) {
        Map<String, AssistantModels.RouteView> merged = new LinkedHashMap<>();
        for (AssistantModels.RouteView route : primary) {
            merged.putIfAbsent(route.path(), route);
        }
        for (KnowledgeModels.Route route : secondary) {
            merged.putIfAbsent(route.path(),
                    new AssistantModels.RouteView(route.path(), route.title(), route.module()));
        }
        return merged.values().stream().limit(6).toList();
    }

    private List<KnowledgeModels.Route> mentionedRoutes(String content, List<KnowledgeModels.Route> permitted) {
        if (content == null || content.isEmpty() || permitted == null || permitted.isEmpty()) {
            return List.of();
        }
        List<KnowledgeModels.Route> matched = new ArrayList<>();
        for (KnowledgeModels.Route route : permitted) {
            if (route.title() != null && !route.title().isBlank() && content.contains(route.title())) {
                matched.add(route);
            }
        }
        return matched;
    }

    private String linkPageNames(String content, List<KnowledgeModels.Route> routes) {
        if (content == null || content.isEmpty() || routes == null || routes.isEmpty()) {
            return content;
        }
        List<KnowledgeModels.Route> sorted = new ArrayList<>();
        for (KnowledgeModels.Route route : routes) {
            if (route.title() != null && !route.title().isBlank()
                    && route.path() != null && !route.path().isBlank()) {
                sorted.add(route);
            }
        }
        sorted.sort(Comparator.comparingInt((KnowledgeModels.Route route) -> route.title().length()).reversed());
        if (sorted.isEmpty()) {
            return content;
        }
        String result = content;
        Map<String, String> placeholders = new LinkedHashMap<>();
        for (int index = 0; index < sorted.size(); index += 1) {
            KnowledgeModels.Route route = sorted.get(index);
            String title = route.title();
            String marker = "[" + title + "](" + route.path() + ")";
            String placeholder = "\uE000LINK" + index + "\uE001";
            if (result.contains(marker)) {
                result = result.replace(marker, placeholder);
                placeholders.put(placeholder, marker);
                continue;
            }
            String quoted = "“" + title + "”";
            if (result.contains(quoted)) {
                result = result.replace(quoted, "“" + placeholder + "”");
                placeholders.put(placeholder, marker);
                continue;
            }
            Pattern pattern = Pattern.compile(
                    "(?<![\\[“])"
                            + Pattern.quote(title)
                            + "(?![\\]”]\\()");
            String replaced = pattern.matcher(result).replaceAll(Matcher.quoteReplacement(placeholder));
            if (!replaced.equals(result)) {
                result = replaced;
                placeholders.put(placeholder, marker);
            }
        }
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            result = result.replace(entry.getKey(), entry.getValue());
        }
        return result;
    }

    private String sanitizeRouteLinks(String content, List<KnowledgeModels.Route> permitted) {
        if (content == null || content.isEmpty()) {
            return content;
        }
        Set<String> allowedPaths = new LinkedHashSet<>();
        if (permitted != null) {
            for (KnowledgeModels.Route route : permitted) {
                allowedPaths.add(route.path());
            }
        }
        Matcher matcher = Pattern.compile("\\[([^\\]]+)\\]\\((/[^)\\s]*)\\)").matcher(content);
        StringBuffer buffer = new StringBuffer();
        while (matcher.find()) {
            String replacement = allowedPaths.contains(matcher.group(2))
                    ? matcher.group(0) : matcher.group(1);
            matcher.appendReplacement(buffer, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(buffer);
        return buffer.toString();
    }

    private List<KnowledgeModels.Route> relevantRoutes(List<KnowledgeModels.Route> permitted, String question,
                                                       String currentModule, int matchedModule) {
        if (permitted.isEmpty()) {
            return List.of();
        }
        String normalized = question.toLowerCase(Locale.ROOT);
        List<KnowledgeModels.Route> scored = new ArrayList<>();
        Map<String, Integer> scores = new LinkedHashMap<>();
        for (KnowledgeModels.Route route : permitted) {
            int score = 0;
            if (normalized.contains(route.title().toLowerCase(Locale.ROOT))) {
                score += 5;
            }
            for (String token : List.of("交车", "销售", "账期", "关账", "对账", "调拨", "采购", "入库",
                    "质损", "售后", "工单", "配件", "盘点", "权限", "角色", "员工", "绩效", "考勤",
                    "特批", "审批", "出库", "退款", "发票")) {
                if (normalized.contains(token) && route.title().contains(token)) {
                    score += 4;
                }
            }
            if (currentModule != null && currentModule.equals(route.module())) {
                score += 1;
            }
            if (score > 0) {
                scores.put(route.path(), score);
                scored.add(route);
            }
        }
        scored.sort(Comparator
                .comparingInt((KnowledgeModels.Route route) -> scores.getOrDefault(route.path(), 0)).reversed()
                .thenComparing(KnowledgeModels.Route::path));
        if (scored.isEmpty() && matchedModule > 0) {
            String moduleHint = currentModule != null ? currentModule : null;
            if (moduleHint == null) {
                for (KnowledgeModels.Route route : permitted) {
                    if (normalized.contains(route.module().toLowerCase(Locale.ROOT))) {
                        moduleHint = route.module();
                        break;
                    }
                }
            }
            if (moduleHint != null) {
                String finalHint = moduleHint;
                scored = permitted.stream()
                        .filter(route -> finalHint.equals(route.module()))
                        .limit(2)
                        .toList();
            }
        }
        return scored.stream().limit(2).toList();
    }

    private List<AssistantModels.RouteView> toRouteViews(List<KnowledgeModels.Route> routes) {
        return routes.stream()
                .map(route -> new AssistantModels.RouteView(route.path(), route.title(), route.module()))
                .toList();
    }

    private String moduleFromPath(String path) {
        if (path == null || path.isBlank()) {
            return null;
        }
        String trimmed = path.startsWith("/") ? path.substring(1) : path;
        int slash = trimmed.indexOf('/');
        String first = slash < 0 ? trimmed : trimmed.substring(0, slash);
        return switch (first) {
            case "vehicles", "vehicle", "purchases" -> "vehicle";
            case "sales-orders", "delivery" -> "sales";
            case "approvals" -> "approval";
            case "system" -> "audit";
            case "support-grants" -> "platform";
            default -> first;
        };
    }

    private AiAssistantMessage persistAssistantMessage(TenantContext.CurrentUser current, long sessionId,
                                                       AssistantReply reply, String pagePath, int latencyMs) {
        AiAssistantMessage assistant = new AiAssistantMessage();
        assistant.setId(IdWorker.getId());
        assistant.setTenantId(current.tenantId());
        assistant.setSessionId(sessionId);
        assistant.setUserId(current.userId());
        assistant.setRole("ASSISTANT");
        assistant.setContent(reply.content());
        assistant.setPagePath(pagePath);
        assistant.setReferencesJson(writeJson(reply.references()));
        assistant.setRoutesJson(writeJson(reply.routes()));
        assistant.setModel(reply.model());
        assistant.setPromptTokens(reply.promptTokens());
        assistant.setCompletionTokens(reply.completionTokens());
        assistant.setLatencyMs(latencyMs);
        assistant.setFallbackMode(reply.fallbackMode());
        messageMapper.insert(assistant);
        AiAssistantSession session = sessionMapper.selectById(sessionId);
        if (session != null) {
            session.setMessageCount((session.getMessageCount() == null ? 0 : session.getMessageCount()) + 1);
            sessionMapper.updateById(session);
        }
        return assistant;
    }

    private List<AiAssistantMessage> loadHistory(TenantContext.CurrentUser current, long sessionId,
                                                 long excludeMessageId) {
        List<AiAssistantMessage> messages = messageMapper.selectList(new LambdaQueryWrapper<AiAssistantMessage>()
                .eq(AiAssistantMessage::getTenantId, current.tenantId())
                .eq(AiAssistantMessage::getSessionId, sessionId)
                .eq(AiAssistantMessage::getUserId, current.userId())
                .ne(AiAssistantMessage::getId, excludeMessageId)
                .orderByDesc(AiAssistantMessage::getCreatedAt)
                .orderByDesc(AiAssistantMessage::getId)
                .last("LIMIT " + (HISTORY_ROUNDS * 2)));
        List<AiAssistantMessage> ordered = new ArrayList<>(messages);
        Collections.reverse(ordered);
        return ordered;
    }

    private List<AiAssistantMessage> loadMessages(TenantContext.CurrentUser current, long sessionId) {
        return messageMapper.selectList(new LambdaQueryWrapper<AiAssistantMessage>()
                .eq(AiAssistantMessage::getTenantId, current.tenantId())
                .eq(AiAssistantMessage::getSessionId, sessionId)
                .eq(AiAssistantMessage::getUserId, current.userId())
                .orderByAsc(AiAssistantMessage::getCreatedAt)
                .orderByAsc(AiAssistantMessage::getId));
    }

    private AiAssistantSession requireOwnedSession(String sessionId, TenantContext.CurrentUser current) {
        long id;
        try {
            id = Long.parseLong(sessionId);
        } catch (NumberFormatException ex) {
            throw BizException.notFound("Session not found");
        }
        AiAssistantSession session = sessionMapper.selectById(id);
        if (session == null
                || !session.getTenantId().equals(current.tenantId())
                || !session.getUserId().equals(current.userId())
                || Boolean.TRUE.equals(session.getDeleted())) {
            throw BizException.notFound("Session not found");
        }
        return session;
    }

    private AiAssistantMessage requireOwnedMessage(String messageId, TenantContext.CurrentUser current) {
        long id;
        try {
            id = Long.parseLong(messageId);
        } catch (NumberFormatException ex) {
            throw BizException.notFound("Message not found");
        }
        AiAssistantMessage message = messageMapper.selectById(id);
        if (message == null
                || !message.getTenantId().equals(current.tenantId())
                || !message.getUserId().equals(current.userId())) {
            throw BizException.notFound("Message not found");
        }
        AiAssistantSession session = sessionMapper.selectById(message.getSessionId());
        if (session == null
                || !session.getTenantId().equals(current.tenantId())
                || !session.getUserId().equals(current.userId())
                || Boolean.TRUE.equals(session.getDeleted())) {
            throw BizException.notFound("Message not found");
        }
        return message;
    }

    public int cleanupExpiredSessions(LocalDateTime now) {
        int retentionDays = Math.max(1, properties.getRetentionDays());
        LocalDateTime cutoff = now.minusDays(retentionDays);
        TenantContext.CurrentUser previous = TenantContext.peek();
        int removed = 0;
        try {
            for (Long tenantId : activeTenantQuery.activeTenantIds()) {
                TenantContext.set(new TenantContext.CurrentUser(tenantId, 0L, "SYSTEM", 0L,
                        List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
                List<AiAssistantSession> expired = sessionMapper.selectList(
                        new LambdaQueryWrapper<AiAssistantSession>().eq(AiAssistantSession::getTenantId, tenantId));
                for (AiAssistantSession session : expired) {
                    LocalDateTime reference = session.getUpdatedAt() != null
                            ? session.getUpdatedAt() : session.getCreatedAt();
                    if (reference != null && reference.isBefore(cutoff)) {
                        messageMapper.delete(new LambdaQueryWrapper<AiAssistantMessage>()
                                .eq(AiAssistantMessage::getTenantId, tenantId)
                                .eq(AiAssistantMessage::getSessionId, session.getId()));
                        sessionMapper.deleteById(session.getId());
                        removed += 1;
                    }
                }
            }
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
        return removed;
    }

    @Scheduled(cron = "${erp.ai.cleanup-cron:0 30 3 * * *}", zone = "Asia/Shanghai")
    public void scheduledCleanup() {
        try {
            int removed = cleanupExpiredSessions(LocalDateTime.now());
            if (removed > 0) {
                log.info("Assistant cleaned {} expired sessions", removed);
            }
        } catch (RuntimeException ex) {
            log.warn("Assistant session cleanup failed: {}", ex.getMessage());
        }
    }

    private AssistantModels.SessionSummary toSummary(AiAssistantSession session) {
        return new AssistantModels.SessionSummary(
                String.valueOf(session.getId()),
                session.getTitle(),
                session.getLastPagePath(),
                session.getMessageCount() == null ? 0 : session.getMessageCount(),
                formatTime(session.getCreatedAt()),
                formatTime(session.getUpdatedAt())
        );
    }

    private AssistantModels.MessageView toMessageView(AiAssistantMessage message) {
        return new AssistantModels.MessageView(
                String.valueOf(message.getId()),
                String.valueOf(message.getSessionId()),
                message.getRole(),
                message.getContent(),
                message.getPagePath(),
                readReferences(message.getReferencesJson()),
                readRoutes(message.getRoutesJson()),
                message.getModel(),
                message.getPromptTokens() == null ? 0 : message.getPromptTokens(),
                message.getCompletionTokens() == null ? 0 : message.getCompletionTokens(),
                message.getLatencyMs() == null ? 0 : message.getLatencyMs(),
                message.getFallbackMode(),
                message.getFeedback(),
                message.getFeedbackReason(),
                formatTime(message.getCreatedAt())
        );
    }

    private List<AssistantModels.ReferenceView> readReferences(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            return List.of();
        }
    }

    private List<AssistantModels.RouteView> readRoutes(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            return List.of();
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return "[]";
        }
    }

    private ObjectNode systemMessage(String content) {
        ObjectNode node = objectMapper.createObjectNode();
        node.put("role", "system");
        node.put("content", content);
        return node;
    }

    private ObjectNode chatMessage(String role, String content) {
        ObjectNode node = objectMapper.createObjectNode();
        node.put("role", role);
        node.put("content", content == null ? "" : content);
        return node;
    }

    private ObjectNode toolMessage(String toolCallId, String content) {
        ObjectNode node = objectMapper.createObjectNode();
        node.put("role", "tool");
        node.put("tool_call_id", toolCallId);
        node.put("content", content);
        return node;
    }

    private String normalizeJson(String json) {
        if (json == null || json.isBlank()) {
            return "{}";
        }
        try {
            objectMapper.readTree(json);
            return json;
        } catch (Exception ex) {
            return "{}";
        }
    }

    private String sanitizeLlmOutput(String content) {
        String output = content == null ? "" : content.trim();
        output = output.replaceAll("(?i)\\b(?:select|insert|update|delete|create|alter)\\b[\\s\\S]*?(?:;|$)", "");
        output = output.replaceAll("(?i)\\b[a-z]{2,5}_[a-z0-9_]{2,}\\b", "");
        output = output.replaceAll("(?i)/api/[a-z0-9_\\-/{}]+", "");
        return output.trim();
    }

    private void sendEvent(SseEmitter emitter, String name, Object data) throws IOException {
        String json = objectMapper.writeValueAsString(data);
        emitter.send(SseEmitter.event().name(name).data(json));
    }

    private String excerpt(String content, int maxLength) {
        if (content == null) {
            return "";
        }
        String normalized = content
                .replaceAll("\\r\\n?", "\\n")
                .replaceAll("[ \\t]+", " ")
                .replaceAll("\\n{3,}", "\\n\\n")
                .trim();
        if (normalized.length() <= maxLength) {
            return normalized;
        }
        return normalized.substring(0, maxLength).trim() + "…";
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private String formatTime(LocalDateTime time) {
        return time == null ? null : TIME_FORMAT.format(time);
    }

    private record OfflineReply(
            String content,
            List<AssistantModels.ReferenceView> references,
            List<AssistantModels.RouteView> routes,
            KnowledgeModels.UnsupportedItem unsupported,
            KnowledgeModels.SearchHit guard,
            List<KnowledgeModels.Route> allPermittedRoutes,
            boolean hasStrongHit
    ) {
    }

    private record AssistantReply(
            String content,
            List<AssistantModels.ReferenceView> references,
            List<AssistantModels.RouteView> routes,
            String model,
            int promptTokens,
            int completionTokens,
            String fallbackMode
    ) {
    }
}
