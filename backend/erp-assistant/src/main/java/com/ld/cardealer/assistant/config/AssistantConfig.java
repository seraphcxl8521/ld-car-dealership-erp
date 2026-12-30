package com.ld.cardealer.assistant.config;

import com.cxl.ai.copilot.assistant.autoconfigure.AiAssistantProperties;
import com.cxl.ai.copilot.assistant.application.AssistantChatService;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeBundleLoader;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeSearchService;
import com.cxl.ai.copilot.assistant.prompt.PromptTemplateProvider;
import com.cxl.ai.copilot.assistant.prompt.SuggestionProvider;
import com.cxl.ai.copilot.assistant.store.AssistantMessageStore;
import com.cxl.ai.copilot.assistant.store.AssistantSessionStore;
import com.cxl.ai.copilot.core.llm.OpenAiCompatClient;
import com.cxl.ai.copilot.core.principal.PrincipalResolver;
import com.cxl.ai.copilot.core.security.AiRateLimiter;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.support.IdGenerator;
import com.cxl.ai.copilot.core.tool.AiToolRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.assistant.application.ErpAssistantChatService;
import com.ld.cardealer.assistant.infrastructure.AssistantMessageMapper;
import com.ld.cardealer.assistant.infrastructure.AssistantSessionMapper;
import com.ld.cardealer.assistant.knowledge.ErpKnowledgeBundleLoader;
import com.ld.cardealer.assistant.prompt.ErpPromptTemplateProvider;
import com.ld.cardealer.assistant.prompt.ErpSuggestionProvider;
import com.ld.cardealer.assistant.spi.ErpAiRateLimiter;
import com.ld.cardealer.assistant.spi.ErpIdGenerator;
import com.ld.cardealer.assistant.spi.ErpPrincipalResolver;
import com.ld.cardealer.assistant.store.ErpAssistantMessageStore;
import com.ld.cardealer.assistant.store.ErpAssistantSessionStore;
import com.ld.cardealer.infra.port.ActiveTenantQuery;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 宿主适配装配：覆盖 kit 自动配置的默认 SPI 实现，复用 ERP 认证上下文、限流器、主键生成与 MyBatis-Plus 存储。
 */
@Configuration
public class AssistantConfig {

    @Bean
    @ConditionalOnMissingBean
    public PrincipalResolver principalResolver() {
        return new ErpPrincipalResolver();
    }

    @Bean
    @ConditionalOnMissingBean
    public AiRateLimiter aiRateLimiter(ObjectProvider<RedissonClient> redissonClientProvider) {
        RedissonClient redissonClient = redissonClientProvider.getIfAvailable();
        if (redissonClient == null) {
            throw new IllegalStateException("RedissonClient is required for AI assistant rate limiting");
        }
        return new ErpAiRateLimiter(redissonClient);
    }

    @Bean
    @ConditionalOnMissingBean
    public IdGenerator idGenerator() {
        return new ErpIdGenerator();
    }

    @Bean
    @ConditionalOnMissingBean
    public AssistantSessionStore assistantSessionStore(AssistantSessionMapper sessionMapper,
                                                       AssistantMessageMapper messageMapper,
                                                       ActiveTenantQuery activeTenantQuery) {
        return new ErpAssistantSessionStore(sessionMapper, messageMapper, activeTenantQuery);
    }

    @Bean
    @ConditionalOnMissingBean
    public AssistantMessageStore assistantMessageStore(AssistantMessageMapper messageMapper) {
        return new ErpAssistantMessageStore(messageMapper);
    }

    @Bean
    @ConditionalOnMissingBean
    public KnowledgeBundleLoader knowledgeBundleLoader(ObjectMapper objectMapper,
                                                       AiAssistantProperties properties) {
        return new ErpKnowledgeBundleLoader(objectMapper, properties);
    }

    @Bean
    @ConditionalOnMissingBean
    public PromptTemplateProvider promptTemplateProvider(AiAssistantProperties properties) {
        return new ErpPromptTemplateProvider(properties);
    }

    @Bean
    @ConditionalOnMissingBean
    public SuggestionProvider suggestionProvider() {
        return new ErpSuggestionProvider();
    }

    @Bean
    @ConditionalOnMissingBean
    public OpenAiCompatClient openAiCompatClient(AiAssistantProperties properties, ObjectMapper objectMapper) {
        return new OpenAiCompatClient(properties.toOpenAiConfig(), objectMapper) {
            @Override
            public boolean isConfigured() {
                return properties.isOnline();
            }

            @Override
            public com.cxl.ai.copilot.core.llm.OpenAiCompatConfig config() {
                return properties.toOpenAiConfig();
            }

            @Override
            public ChatResult completeStreaming(java.util.List<com.fasterxml.jackson.databind.node.ObjectNode> messages,
                                                java.util.List<ToolSpec> tools,
                                                StreamListener listener) {
                return new OpenAiCompatClient(properties.toOpenAiConfig(), objectMapper)
                        .completeStreaming(messages, tools, listener);
            }
        };
    }

    @Bean
    @ConditionalOnMissingBean
    public AssistantChatService assistantChatService(AiAssistantProperties properties,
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
        return new ErpAssistantChatService(properties, sessionStore, messageStore, searchService,
                promptProvider, suggestionProvider, llmClient, rateLimiter, piiSanitizer,
                toolRegistry, idGenerator, objectMapper);
    }
}
