package com.ld.cardealer.iam.application;

import com.ld.cardealer.infra.audit.AuditFieldDiff;
import com.ld.cardealer.infra.audit.AuditRequestContext;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.event.EmployeeResignedEvent;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.LocalDateTime;
import java.util.List;

@Component
public class EmployeeResignedListener {

    private final JdbcTemplate jdbcTemplate;
    private final AuthService authService;
    private final AuditService auditService;

    public EmployeeResignedListener(JdbcTemplate jdbcTemplate, AuthService authService,
                                    AuditService auditService) {
        this.jdbcTemplate = jdbcTemplate;
        this.authService = authService;
        this.auditService = auditService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void onEmployeeResigned(EmployeeResignedEvent event) {
        if (event.userId() <= 0) {
            return;
        }
        int updated = jdbcTemplate.update("""
                UPDATE sys_user SET status = 'RESIGNED'
                WHERE tenant_id = ? AND id = ?
                """, event.tenantId(), event.userId());
        if (updated == 0) {
            return;
        }
        long tokenVersion = authService.revokeUserTokens(event.tenantId(), event.userId());
        jdbcTemplate.update("""
                        INSERT INTO sys_audit_log
                        (id, tenant_id, store_id, category, risk_level, operator_id, operator_name,
                         action, target_type, target_id, biz_no, summary, result, actor_type,
                         client_ip, trace_id, changed_fields_json, created_at, updated_at)
                        VALUES (?, ?, 0, 'AUTH', 'HIGH', ?, 'SYSTEM', 'EMPLOYEE_RESIGNED_LOGOUT', 'USER', ?,
                                ?, ?, 'SUCCESS', 'SYSTEM', ?, ?, ?, ?, ?)
                        """,
                com.baomidou.mybatisplus.core.toolkit.IdWorker.getId(), event.tenantId(),
                event.employeeId(), event.userId(), event.employeeNo(),
                "Employee resigned; sys_user set RESIGNED and token_version=" + tokenVersion,
                AuditRequestContext.clientIp(),
                AuditRequestContext.traceId(),
                com.ld.cardealer.infra.audit.AuditSanitizer.sanitizeChangedFields(
                        new com.fasterxml.jackson.databind.ObjectMapper(),
                        List.of(AuditFieldDiff.of("status", "账号状态", "ACTIVE", "RESIGNED"),
                                AuditFieldDiff.of("token_version", "令牌版本", tokenVersion - 1, tokenVersion))),
                LocalDateTime.now(), LocalDateTime.now());
    }
}
