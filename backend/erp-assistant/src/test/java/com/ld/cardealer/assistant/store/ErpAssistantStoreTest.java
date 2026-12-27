package com.ld.cardealer.assistant.store;

import com.cxl.ai.copilot.assistant.store.AssistantMessage;
import com.cxl.ai.copilot.assistant.store.AssistantSession;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.ld.cardealer.assistant.domain.AiAssistantMessage;
import com.ld.cardealer.assistant.domain.AiAssistantSession;
import com.ld.cardealer.assistant.infrastructure.AssistantMessageMapper;
import com.ld.cardealer.assistant.infrastructure.AssistantSessionMapper;
import com.ld.cardealer.infra.port.ActiveTenantQuery;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ErpAssistantStoreTest {

    @Test
    void sessionStoreMapsStringIdsToBigintAndBackWithDefaultAudience() {
        AssistantSessionMapper sessionMapper = mock(AssistantSessionMapper.class);
        AssistantMessageMapper messageMapper = mock(AssistantMessageMapper.class);
        ActiveTenantQuery activeTenantQuery = mock(ActiveTenantQuery.class);
        ErpAssistantSessionStore store = new ErpAssistantSessionStore(sessionMapper, messageMapper, activeTenantQuery);
        LocalDateTime now = LocalDateTime.now();

        store.save(new AssistantSession(9001L, "1001", "3002", PrincipalContext.DEFAULT_AUDIENCE,
                "新会话", "/sales-orders", 0, false, null, now, now));

        ArgumentCaptor<AiAssistantSession> saved = ArgumentCaptor.forClass(AiAssistantSession.class);
        verify(sessionMapper).insert(saved.capture());
        assertThat(saved.getValue().getTenantId()).isEqualTo(1001L);
        assertThat(saved.getValue().getUserId()).isEqualTo(3002L);
        assertThat(saved.getValue().getLastPagePath()).isEqualTo("/sales-orders");

        AiAssistantSession entity = new AiAssistantSession();
        entity.setId(9001L);
        entity.setTenantId(1001L);
        entity.setUserId(3002L);
        entity.setTitle("历史");
        entity.setMessageCount(2);
        entity.setDeleted(false);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        when(sessionMapper.selectOne(any())).thenReturn(entity);

        Optional<AssistantSession> found = store.findById("1001", 9001L);

        assertThat(found).isPresent();
        assertThat(found.get().tenantId()).isEqualTo("1001");
        assertThat(found.get().userId()).isEqualTo("3002");
        assertThat(found.get().audience()).isEqualTo(PrincipalContext.DEFAULT_AUDIENCE);
        assertThat(found.get().messageCount()).isEqualTo(2);
    }

    @Test
    void messageStoreMapsFieldsAndTruncatesByLimit() {
        AssistantMessageMapper messageMapper = mock(AssistantMessageMapper.class);
        ErpAssistantMessageStore store = new ErpAssistantMessageStore(messageMapper);
        LocalDateTime now = LocalDateTime.now();

        store.save(new AssistantMessage(7001L, "1001", 9001L, "3002", "USER", "问题", "/sales-orders",
                "[]", "[]", null, 0, 0, 0, "LLM", null, null, null, now, now));

        ArgumentCaptor<AiAssistantMessage> saved = ArgumentCaptor.forClass(AiAssistantMessage.class);
        verify(messageMapper).insert(saved.capture());
        assertThat(saved.getValue().getTenantId()).isEqualTo(1001L);
        assertThat(saved.getValue().getUserId()).isEqualTo(3002L);
        assertThat(saved.getValue().getSessionId()).isEqualTo(9001L);
        assertThat(saved.getValue().getContent()).isEqualTo("问题");

        AiAssistantMessage entity = new AiAssistantMessage();
        entity.setId(7001L);
        entity.setTenantId(1001L);
        entity.setSessionId(9001L);
        entity.setUserId(3002L);
        entity.setRole("ASSISTANT");
        entity.setContent("回答");
        entity.setPromptTokens(10);
        entity.setCompletionTokens(20);
        entity.setLatencyMs(30);
        entity.setFallbackMode("OFFLINE_SEARCH");
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        when(messageMapper.selectList(any())).thenReturn(List.of(entity));

        List<AssistantMessage> latest = store.latestBySession("1001", "3002", 9001L, 5);

        assertThat(latest).hasSize(1);
        assertThat(latest.getFirst().tenantId()).isEqualTo("1001");
        assertThat(latest.getFirst().userId()).isEqualTo("3002");
        assertThat(latest.getFirst().content()).isEqualTo("回答");
        assertThat(latest.getFirst().promptTokens()).isEqualTo(10);
        assertThat(store.latestBySession("1001", "3002", 9001L, 0)).isEmpty();
    }
}
