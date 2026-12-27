package com.ld.cardealer.assistant.store;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.cxl.ai.copilot.assistant.store.AssistantMessage;
import com.cxl.ai.copilot.assistant.store.AssistantMessageStore;
import com.ld.cardealer.assistant.domain.AiAssistantMessage;
import com.ld.cardealer.assistant.infrastructure.AssistantMessageMapper;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * 基于 MyBatis-Plus 的消息存储适配：保留既有 ai_assistant_message 表结构。
 */
public class ErpAssistantMessageStore implements AssistantMessageStore {

    private final AssistantMessageMapper messageMapper;

    public ErpAssistantMessageStore(AssistantMessageMapper messageMapper) {
        this.messageMapper = messageMapper;
    }

    @Override
    public void save(AssistantMessage message) {
        AiAssistantMessage entity = new AiAssistantMessage();
        entity.setId(message.id());
        entity.setTenantId(Long.valueOf(message.tenantId()));
        entity.setSessionId(message.sessionId());
        entity.setUserId(Long.valueOf(message.userId()));
        entity.setRole(message.role());
        entity.setContent(message.content());
        entity.setPagePath(message.pagePath());
        entity.setReferencesJson(message.referencesJson());
        entity.setRoutesJson(message.routesJson());
        entity.setModel(message.model());
        entity.setPromptTokens(message.promptTokens());
        entity.setCompletionTokens(message.completionTokens());
        entity.setLatencyMs(message.latencyMs());
        entity.setFallbackMode(message.fallbackMode());
        entity.setFeedback(message.feedback());
        entity.setFeedbackReason(message.feedbackReason());
        entity.setCreatedAt(message.createdAt());
        entity.setUpdatedAt(message.updatedAt());
        messageMapper.insert(entity);
    }

    @Override
    public void updateFeedback(String tenantId, Long messageId, String feedback, String reason) {
        messageMapper.update(null, new LambdaUpdateWrapper<AiAssistantMessage>()
                .eq(AiAssistantMessage::getTenantId, Long.valueOf(tenantId))
                .eq(AiAssistantMessage::getId, messageId)
                .set(AiAssistantMessage::getFeedback, feedback)
                .set(AiAssistantMessage::getFeedbackReason, reason)
                .set(AiAssistantMessage::getUpdatedAt, LocalDateTime.now()));
    }

    @Override
    public Optional<AssistantMessage> findById(String tenantId, Long id) {
        AiAssistantMessage entity = messageMapper.selectOne(new LambdaQueryWrapper<AiAssistantMessage>()
                .eq(AiAssistantMessage::getTenantId, Long.valueOf(tenantId))
                .eq(AiAssistantMessage::getId, id));
        return Optional.ofNullable(entity).map(ErpAssistantMessageStore::toRecord);
    }

    @Override
    public List<AssistantMessage> listBySession(String tenantId, String userId, Long sessionId) {
        return messageMapper.selectList(new LambdaQueryWrapper<AiAssistantMessage>()
                        .eq(AiAssistantMessage::getTenantId, Long.valueOf(tenantId))
                        .eq(AiAssistantMessage::getUserId, Long.valueOf(userId))
                        .eq(AiAssistantMessage::getSessionId, sessionId)
                        .orderByAsc(AiAssistantMessage::getCreatedAt)
                        .orderByAsc(AiAssistantMessage::getId))
                .stream().map(ErpAssistantMessageStore::toRecord).toList();
    }

    @Override
    public List<AssistantMessage> latestBySession(String tenantId, String userId, Long sessionId, int limit) {
        if (limit <= 0) {
            return List.of();
        }
        List<AiAssistantMessage> rows = messageMapper.selectList(new LambdaQueryWrapper<AiAssistantMessage>()
                .eq(AiAssistantMessage::getTenantId, Long.valueOf(tenantId))
                .eq(AiAssistantMessage::getUserId, Long.valueOf(userId))
                .eq(AiAssistantMessage::getSessionId, sessionId)
                .orderByDesc(AiAssistantMessage::getCreatedAt)
                .orderByDesc(AiAssistantMessage::getId)
                .last("LIMIT " + limit));
        List<AssistantMessage> ordered = new ArrayList<>();
        for (AiAssistantMessage row : rows) {
            ordered.add(ErpAssistantMessageStore.toRecord(row));
        }
        Collections.reverse(ordered);
        return ordered;
    }

    @Override
    public int deleteBySession(String tenantId, Long sessionId) {
        return messageMapper.delete(new LambdaQueryWrapper<AiAssistantMessage>()
                .eq(AiAssistantMessage::getTenantId, Long.valueOf(tenantId))
                .eq(AiAssistantMessage::getSessionId, sessionId));
    }

    private static AssistantMessage toRecord(AiAssistantMessage entity) {
        return new AssistantMessage(
                entity.getId(),
                String.valueOf(entity.getTenantId()),
                entity.getSessionId(),
                String.valueOf(entity.getUserId()),
                entity.getRole(),
                entity.getContent(),
                entity.getPagePath(),
                entity.getReferencesJson(),
                entity.getRoutesJson(),
                entity.getModel(),
                entity.getPromptTokens() == null ? 0 : entity.getPromptTokens(),
                entity.getCompletionTokens() == null ? 0 : entity.getCompletionTokens(),
                entity.getLatencyMs() == null ? 0 : entity.getLatencyMs(),
                entity.getFallbackMode(),
                entity.getFeedback(),
                entity.getFeedbackReason(),
                null,
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}
