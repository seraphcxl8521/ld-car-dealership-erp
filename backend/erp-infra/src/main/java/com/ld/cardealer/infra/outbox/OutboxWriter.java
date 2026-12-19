package com.ld.cardealer.infra.outbox;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
public class OutboxWriter {

    private final JdbcTemplate jdbcTemplate;

    public OutboxWriter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public long append(long tenantId, long storeId, String eventType, String bizKey, String payloadJson) {
        long id = IdWorker.getId();
        LocalDateTime now = LocalDateTime.now();
        jdbcTemplate.update("""
                INSERT INTO sys_outbox_event
                (id, tenant_id, store_id, event_type, biz_key, payload_json, status,
                 retry_count, max_retries, next_retry_at, last_error, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, 'PENDING', 0, 5, ?, NULL, ?, ?)
                """, id, tenantId, storeId, eventType, bizKey, payloadJson, now, now, now);
        return id;
    }
}
