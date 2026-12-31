package com.ld.cardealer.assistant.config;

import com.cxl.ai.copilot.assistant.api.AssistantController;
import com.cxl.ai.copilot.assistant.application.AssistantChatService;
import com.cxl.ai.copilot.assistant.autoconfigure.AiAssistantAutoConfiguration;
import com.cxl.ai.copilot.runtime.autoconfigure.AiRuntimeAutoConfiguration;
import com.cxl.ai.copilot.assistant.autoconfigure.AiAssistantProperties;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeBundleLoader;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeSearchService;
import com.cxl.ai.copilot.assistant.prompt.PromptTemplateProvider;
import com.cxl.ai.copilot.assistant.prompt.SuggestionProvider;
import com.cxl.ai.copilot.assistant.store.AssistantMessageStore;
import com.cxl.ai.copilot.assistant.store.AssistantSessionStore;
import com.cxl.ai.copilot.core.principal.PrincipalResolver;
import com.cxl.ai.copilot.core.security.AiRateLimiter;
import com.cxl.ai.copilot.core.support.IdGenerator;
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
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.simple.JdbcClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class AssistantConfigWiringTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class, AiRuntimeAutoConfiguration.class, AiAssistantAutoConfiguration.class))
            .withUserConfiguration(AssistantConfig.class)
            .withBean(ObjectMapper.class, ObjectMapper::new)
            .withBean(AssistantSessionMapper.class, () -> mock(AssistantSessionMapper.class))
            .withBean(AssistantMessageMapper.class, () -> mock(AssistantMessageMapper.class))
            .withBean(ActiveTenantQuery.class, () -> mock(ActiveTenantQuery.class))
            .withBean(JdbcClient.class, () -> mock(JdbcClient.class));

    @Test
    void hostAdaptersOverrideKitDefaultsAndKeepAssistantController() {
        runner.withBean(RedissonClient.class, () -> mock(RedissonClient.class)).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(AssistantSessionStore.class)).isInstanceOf(ErpAssistantSessionStore.class);
            assertThat(context.getBean(AssistantMessageStore.class)).isInstanceOf(ErpAssistantMessageStore.class);
            assertThat(context.getBean(PrincipalResolver.class)).isInstanceOf(ErpPrincipalResolver.class);
            assertThat(context.getBean(AiRateLimiter.class)).isInstanceOf(ErpAiRateLimiter.class);
            assertThat(context.getBean(IdGenerator.class)).isInstanceOf(ErpIdGenerator.class);
            assertThat(context.getBean(AssistantChatService.class)).isInstanceOf(ErpAssistantChatService.class);
            assertThat(context.getBean(KnowledgeSearchService.class)).isNotNull();
            assertThat(context.getBean(KnowledgeBundleLoader.class)).isInstanceOf(ErpKnowledgeBundleLoader.class);
            assertThat(context.getBean(PromptTemplateProvider.class)).isInstanceOf(ErpPromptTemplateProvider.class);
            assertThat(context.getBean(SuggestionProvider.class)).isInstanceOf(ErpSuggestionProvider.class);
            assertThat(context.getBean(AssistantController.class)).isNotNull();
            assertThat(context.getBean(AiAssistantProperties.class).getBasePath()).isEqualTo("/api/assistant");
            assertThat(context.getBean(AiAssistantProperties.class).getAssistantTools()).isEmpty();
        });
    }

    @Test
    void failsFastWhenRedissonClientIsMissing() {
        runner.run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(IllegalStateException.class);
        });
    }
}
