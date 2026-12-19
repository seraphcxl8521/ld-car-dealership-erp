package com.ld.cardealer.infra.audit;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
public class AuditService {

    private final JdbcTemplate jdbcTemplate;

    public AuditService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void record(String category, String action, String targetType, Long targetId,
                       String bizNo, String vin, String summary, String result) {
        TenantContext.CurrentUser user = TenantContext.require();
        jdbcTemplate.update("""
                        INSERT INTO sys_audit_log
                        (id, tenant_id, store_id, category, risk_level, operator_id, operator_name,
                         action, target_type, target_id, biz_no, vin, summary, result,
                         actor_type, delegated_by_user_id, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                IdWorker.getId(),
                user.tenantId(),
                user.currentStoreId(),
                category,
                "HIGH".equals(category) ? "HIGH" : "NORMAL",
                user.userId(),
                user.userName(),
                action,
                targetType,
                targetId,
                bizNo,
                vin,
                summary,
                result,
                user.actorType() == null ? "HUMAN" : user.actorType(),
                user.delegatedByUserId(),
                LocalDateTime.now()
        );
    }
}
