package com.ld.cardealer.infra.outbox;

import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class OutboxDispatcher {

    private final JdbcTemplate jdbcTemplate;
    private final ApplicationEventPublisher eventPublisher;
    private final TransactionTemplate transactionTemplate;
    private final AuditService auditService;
    private final boolean autoDispatch;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public OutboxDispatcher(JdbcTemplate jdbcTemplate, ApplicationEventPublisher eventPublisher,
                            PlatformTransactionManager transactionManager, AuditService auditService,
                            @Value("${demo.outbox.auto-dispatch:true}") boolean autoDispatch) {
        this.jdbcTemplate = jdbcTemplate;
        this.eventPublisher = eventPublisher;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.auditService = auditService;
        this.autoDispatch = autoDispatch;
    }

    @Scheduled(fixedDelayString = "${demo.outbox.scan-delay-ms:1000}")
    @SchedulerLock(name = "erp:outbox:dispatch", lockAtMostFor = "PT2M", lockAtLeastFor = "PT1S")
    public void poll() {
        if (!autoDispatch) {
            return;
        }
        drain();
    }

    public int drain() {
        if (!running.compareAndSet(false, true)) {
            return 0;
        }
        try {
            int processed = 0;
            LocalDateTime now = LocalDateTime.now();
            List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                    SELECT id, tenant_id, store_id, event_type, biz_key, payload_json,
                           retry_count, max_retries
                    FROM sys_outbox_event
                    WHERE status = 'PENDING' AND (next_retry_at IS NULL OR next_retry_at <= ?)
                    ORDER BY id ASC LIMIT 50
                    """, now);
            for (Map<String, Object> row : rows) {
                long id = ((Number) row.get("id")).longValue();
                int claimed = jdbcTemplate.update("""
                        UPDATE sys_outbox_event SET status = 'PROCESSING', updated_at = ?
                        WHERE id = ? AND status = 'PENDING'
                        """, LocalDateTime.now(), id);
                if (claimed == 0) {
                    continue;
                }
                process(id, row);
                processed++;
            }
            return processed;
        } finally {
            running.set(false);
        }
    }

    private void process(long id, Map<String, Object> row) {
        long tenantId = ((Number) row.get("tenant_id")).longValue();
        long storeId = ((Number) row.get("store_id")).longValue();
        String eventType = String.valueOf(row.get("event_type"));
        String bizKey = String.valueOf(row.get("biz_key"));
        String payload = readPayload(row.get("payload_json"));
        int retryCount = ((Number) row.get("retry_count")).intValue();
        int maxRetries = ((Number) row.get("max_retries")).intValue();
        TenantContext.CurrentUser previous = TenantContext.peek();
        TenantContext.set(new TenantContext.CurrentUser(
                tenantId, 0L, "SYSTEM", storeId, List.of("SYSTEM"),
                "ALL_TENANT", "SYSTEM", null));
        try {
            transactionTemplate.executeWithoutResult(status ->
                    eventPublisher.publishEvent(new OutboxEvent(id, tenantId, storeId,
                            eventType, bizKey, payload)));
            jdbcTemplate.update("""
                    UPDATE sys_outbox_event SET status = 'SENT', last_error = NULL, updated_at = ?
                    WHERE id = ?
                    """, LocalDateTime.now(), id);
        } catch (RuntimeException ex) {
            int nextRetry = retryCount + 1;
            String error = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
            if (error.length() > 500) {
                error = error.substring(0, 500);
            }
            if (nextRetry >= maxRetries) {
                jdbcTemplate.update("""
                        UPDATE sys_outbox_event
                        SET status = 'DEAD_LETTER', retry_count = ?, last_error = ?, updated_at = ?
                        WHERE id = ?
                        """, nextRetry, error, LocalDateTime.now(), id);
            } else {
                long delayMinutes = (long) Math.pow(2, Math.min(nextRetry, 6));
                jdbcTemplate.update("""
                        UPDATE sys_outbox_event
                        SET status = 'PENDING', retry_count = ?, next_retry_at = ?,
                            last_error = ?, updated_at = ?
                        WHERE id = ?
                        """, nextRetry, LocalDateTime.now().plusMinutes(delayMinutes),
                        error, LocalDateTime.now(), id);
            }
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }

    public List<Map<String, Object>> listDeadLetters() {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasRole("GROUP_ADMIN")) {
            throw com.ld.cardealer.common.BizException.forbidden("Only GROUP_ADMIN can view dead letters");
        }
        return jdbcTemplate.queryForList("""
                SELECT id, tenant_id, store_id, event_type, biz_key, payload_json, status,
                       retry_count, max_retries, next_retry_at, last_error, created_at, updated_at
                FROM sys_outbox_event
                WHERE tenant_id = ? AND status = 'DEAD_LETTER'
                ORDER BY id DESC
                """, current.tenantId());
    }

    public void redeliver(long eventId) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasRole("GROUP_ADMIN")) {
            throw com.ld.cardealer.common.BizException.forbidden("Only GROUP_ADMIN can redeliver events");
        }
        int updated = jdbcTemplate.update("""
                UPDATE sys_outbox_event
                SET status = 'PENDING', retry_count = 0, next_retry_at = ?, updated_at = ?
                WHERE id = ? AND tenant_id = ? AND status = 'DEAD_LETTER'
                """, LocalDateTime.now(), LocalDateTime.now(), eventId, current.tenantId());
        if (updated == 0) {
            throw com.ld.cardealer.common.BizException.conflict("Event is not a dead letter");
        }
        auditService.record("WRITE", "OUTBOX_REDELIVERED", "OUTBOX_EVENT", eventId,
                null, null, "Dead-letter event requeued", "SUCCESS");
    }

    private String readPayload(Object raw) {
        if (raw == null) {
            return "{}";
        }
        if (raw instanceof byte[] bytes) {
            return new String(bytes, StandardCharsets.UTF_8);
        }
        if (raw instanceof java.sql.Clob clob) {
            try {
                return clob.getSubString(1, (int) clob.length());
            } catch (java.sql.SQLException ex) {
                throw new IllegalStateException("Failed to read outbox payload", ex);
            }
        }
        return String.valueOf(raw);
    }
}
