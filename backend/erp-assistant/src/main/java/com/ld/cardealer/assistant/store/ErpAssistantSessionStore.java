package com.ld.cardealer.assistant.store;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.cxl.ai.copilot.assistant.store.AssistantSession;
import com.cxl.ai.copilot.assistant.store.AssistantSessionStore;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.ld.cardealer.assistant.domain.AiAssistantSession;
import com.ld.cardealer.assistant.infrastructure.AssistantMessageMapper;
import com.ld.cardealer.assistant.infrastructure.AssistantSessionMapper;
import com.ld.cardealer.assistant.domain.AiAssistantMessage;
import com.ld.cardealer.infra.port.ActiveTenantQuery;
import com.ld.cardealer.infra.tenant.TenantContext;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 基于 MyBatis-Plus 的会话存储适配：保留既有 ai_assistant_session BIGINT 租户/用户模型。
 */
public class ErpAssistantSessionStore implements AssistantSessionStore {

    private final AssistantSessionMapper sessionMapper;
    private final AssistantMessageMapper messageMapper;
    private final ActiveTenantQuery activeTenantQuery;

    public ErpAssistantSessionStore(AssistantSessionMapper sessionMapper,
                                    AssistantMessageMapper messageMapper,
                                    ActiveTenantQuery activeTenantQuery) {
        this.sessionMapper = sessionMapper;
        this.messageMapper = messageMapper;
        this.activeTenantQuery = activeTenantQuery;
    }

    @Override
    public void save(AssistantSession session) {
        AiAssistantSession entity = new AiAssistantSession();
        entity.setId(session.id());
        entity.setTenantId(Long.valueOf(session.tenantId()));
        entity.setUserId(Long.valueOf(session.userId()));
        entity.setTitle(session.title() == null ? "新会话" : session.title());
        entity.setLastPagePath(session.lastPagePath());
        entity.setMessageCount(session.messageCount());
        entity.setDeleted(session.deleted());
        entity.setCreatedAt(session.createdAt());
        entity.setUpdatedAt(session.updatedAt());
        sessionMapper.insert(entity);
    }

    @Override
    public void update(AssistantSession session) {
        sessionMapper.update(null, new LambdaUpdateWrapper<AiAssistantSession>()
                .eq(AiAssistantSession::getTenantId, Long.valueOf(session.tenantId()))
                .eq(AiAssistantSession::getId, session.id())
                .set(AiAssistantSession::getTitle, session.title())
                .set(AiAssistantSession::getLastPagePath, session.lastPagePath())
                .set(AiAssistantSession::getMessageCount, session.messageCount())
                .set(AiAssistantSession::getDeleted, session.deleted())
                .set(AiAssistantSession::getUpdatedAt,
                        session.updatedAt() == null ? LocalDateTime.now() : session.updatedAt()));
    }

    @Override
    public Optional<AssistantSession> findById(String tenantId, Long id) {
        AiAssistantSession entity = sessionMapper.selectOne(new LambdaQueryWrapper<AiAssistantSession>()
                .eq(AiAssistantSession::getTenantId, Long.valueOf(tenantId))
                .eq(AiAssistantSession::getId, id));
        return Optional.ofNullable(entity).map(ErpAssistantSessionStore::toRecord);
    }

    @Override
    public List<AssistantSession> listActive(String tenantId, String userId, String audience) {
        return sessionMapper.selectList(new LambdaQueryWrapper<AiAssistantSession>()
                        .eq(AiAssistantSession::getTenantId, Long.valueOf(tenantId))
                        .eq(AiAssistantSession::getUserId, Long.valueOf(userId))
                        .eq(AiAssistantSession::getDeleted, false)
                        .orderByDesc(AiAssistantSession::getUpdatedAt)
                        .orderByDesc(AiAssistantSession::getId))
                .stream().map(ErpAssistantSessionStore::toRecord).toList();
    }

    @Override
    public int purgeExpired(LocalDateTime before) {
        int removed = 0;
        TenantContext.CurrentUser previous = TenantContext.peek();
        try {
            for (Long tenantId : activeTenantQuery.activeTenantIds()) {
                TenantContext.set(new TenantContext.CurrentUser(tenantId, 0L, "SYSTEM", 0L,
                        List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
                List<AiAssistantSession> expired = sessionMapper.selectList(
                        new LambdaQueryWrapper<AiAssistantSession>().eq(AiAssistantSession::getTenantId, tenantId));
                for (AiAssistantSession session : expired) {
                    LocalDateTime reference = session.getUpdatedAt() != null
                            ? session.getUpdatedAt() : session.getCreatedAt();
                    if (reference != null && reference.isBefore(before)) {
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

    private static AssistantSession toRecord(AiAssistantSession entity) {
        return new AssistantSession(
                entity.getId(),
                String.valueOf(entity.getTenantId()),
                String.valueOf(entity.getUserId()),
                PrincipalContext.DEFAULT_AUDIENCE,
                entity.getTitle(),
                entity.getLastPagePath(),
                entity.getMessageCount() == null ? 0 : entity.getMessageCount(),
                Boolean.TRUE.equals(entity.getDeleted()),
                null,
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}
