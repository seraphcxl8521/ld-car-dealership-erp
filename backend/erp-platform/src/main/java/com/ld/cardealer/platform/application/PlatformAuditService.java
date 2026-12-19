package com.ld.cardealer.platform.application;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.infra.platform.PlatformContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
public class PlatformAuditService {

    private final JdbcTemplate jdbcTemplate;

    public PlatformAuditService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void recordPlatform(String action, Long targetTenantId, String targetType, Long targetId,
                               String summary, String result) {
        PlatformContext.PlatformUser user = PlatformContext.get();
        jdbcTemplate.update("""
                        INSERT INTO plt_audit_log
                        (id, platform_user_id, platform_user_name, action, target_tenant_id,
                         target_type, target_id, summary, result, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                IdWorker.getId(),
                user == null ? null : user.platformUserId(),
                user == null ? "SYSTEM" : user.realName(),
                action, targetTenantId, targetType, targetId, summary, result, LocalDateTime.now());
    }

    public void recordTenantInitiated(String operatorName, String action, Long targetTenantId,
                                      String targetType, Long targetId, String summary, String result) {
        jdbcTemplate.update("""
                        INSERT INTO plt_audit_log
                        (id, platform_user_id, platform_user_name, action, target_tenant_id,
                         target_type, target_id, summary, result, created_at)
                        VALUES (?, NULL, ?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                IdWorker.getId(), operatorName, action, targetTenantId, targetType, targetId,
                summary, result, LocalDateTime.now());
    }
}
