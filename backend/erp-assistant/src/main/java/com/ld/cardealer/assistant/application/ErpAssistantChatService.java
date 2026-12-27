package com.ld.cardealer.assistant.application;

import com.cxl.ai.copilot.assistant.api.AssistantModels;
import com.cxl.ai.copilot.assistant.application.AssistantChatService;
import com.cxl.ai.copilot.assistant.autoconfigure.AiAssistantProperties;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeSearchService;
import com.cxl.ai.copilot.assistant.prompt.PromptTemplateProvider;
import com.cxl.ai.copilot.assistant.prompt.SuggestionProvider;
import com.cxl.ai.copilot.assistant.store.AssistantMessageStore;
import com.cxl.ai.copilot.assistant.store.AssistantSessionStore;
import com.cxl.ai.copilot.core.llm.OpenAiCompatClient;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.AiRateLimiter;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.support.IdGenerator;
import com.cxl.ai.copilot.core.tool.AiToolRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.assistant.spi.ErpPrincipalResolver;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 在 kit {@link AssistantChatService} 上补充 ERP 线程上下文传播：
 * SSE 异步线程内必须持有 {@link TenantContext}，否则 MyBatis-Plus 租户拦截器无法写入 tenant_id。
 */
public class ErpAssistantChatService extends AssistantChatService {

    private static final Logger log = LoggerFactory.getLogger(ErpAssistantChatService.class);

    private final ObjectMapper objectMapper;
    private final PromptTemplateProvider promptProvider;
    private final ExecutorService executor = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "assistant-chat-worker");
        thread.setDaemon(true);
        return thread;
    });

    public ErpAssistantChatService(AiAssistantProperties properties,
                                   AssistantSessionStore sessionStore,
                                   AssistantMessageStore messageStore,
                                   KnowledgeSearchService searchService,
                                   PromptTemplateProvider promptProvider,
                                   SuggestionProvider suggestionProvider,
                                   OpenAiCompatClient llmClient,
                                   AiRateLimiter rateLimiter,
                                   PiiSanitizer piiSanitizer,
                                   AiToolRegistry toolRegistry,
                                   IdGenerator idGenerator,
                                   ObjectMapper objectMapper) {
        super(properties, sessionStore, messageStore, searchService, promptProvider, suggestionProvider,
                llmClient, rateLimiter, piiSanitizer, toolRegistry, idGenerator, objectMapper);
        this.objectMapper = objectMapper;
        this.promptProvider = promptProvider;
    }

    @Override
    public SseEmitter streamChat(PrincipalContext principal, AssistantModels.ChatRequest request) {
        TenantContext.CurrentUser tenantUser = TenantContext.peek();
        if (tenantUser == null) {
            tenantUser = fromPrincipal(principal);
        }
        TenantContext.CurrentUser captured = tenantUser;
        SseEmitter emitter = new SseEmitter(65_000L);
        executor.submit(() -> {
            try {
                if (captured != null) {
                    TenantContext.set(captured);
                }
                streamTo(principal, request, (name, data) ->
                        emitter.send(SseEmitter.event().name(name).data(objectMapper.writeValueAsString(data))));
                emitter.complete();
            } catch (Exception ex) {
                log.warn("Assistant stream failed: {}", ex.getMessage());
                try {
                    emitter.send(SseEmitter.event().name("error").data(objectMapper.writeValueAsString(Map.of(
                            "message", promptProvider.streamErrorMessage(),
                            "fallbackMode", "OFFLINE_SEARCH"
                    ))));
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

    private static TenantContext.CurrentUser fromPrincipal(PrincipalContext principal) {
        if (principal == null) {
            return null;
        }
        List<Long> storeIds = principal.scopeValues(ErpPrincipalResolver.SCOPE_STORE).stream()
                .map(value -> {
                    try {
                        return Long.parseLong(value);
                    } catch (NumberFormatException ex) {
                        return null;
                    }
                })
                .filter(value -> value != null)
                .toList();
        long currentStoreId = storeIds.isEmpty() ? 0L : storeIds.getFirst();
        return new TenantContext.CurrentUser(
                Long.parseLong(principal.tenantId()),
                Long.parseLong(principal.userId()),
                principal.userId(),
                currentStoreId,
                List.copyOf(principal.authorities()),
                principal.superScope() ? "ALL_TENANT" : "STORE",
                principal.actorType() == PrincipalContext.ActorType.AGENT ? "AGENT" : "HUMAN",
                null,
                storeIds,
                false
        );
    }
}
