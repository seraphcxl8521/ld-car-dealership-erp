package com.ld.cardealer.iam.application;

import com.ld.cardealer.infra.audit.AuditFieldDiff;
import com.ld.cardealer.infra.audit.AuditRequestContext;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.event.EmployeeResignedEvent;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.iam.infrastructure.IamUserMapper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.List;

@Component
public class EmployeeResignedListener {

    private final IamUserMapper userMapper;
    private final AuthService authService;
    private final AuditService auditService;

    public EmployeeResignedListener(IamUserMapper userMapper, AuthService authService,
                                    AuditService auditService) {
        this.userMapper = userMapper;
        this.authService = authService;
        this.auditService = auditService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void onEmployeeResigned(EmployeeResignedEvent event) {
        if (event.userId() <= 0) {
            return;
        }
        TenantContext.CurrentUser previous = TenantContext.peek();
        if (previous == null) {
            TenantContext.set(new TenantContext.CurrentUser(event.tenantId(), 0L, "SYSTEM", 0L,
                    List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
        }
        try {
            int updated = userMapper.updateStatus(event.tenantId(), event.userId(), "RESIGNED");
            if (updated == 0) {
                return;
            }
            long tokenVersion = authService.revokeUserTokens(event.tenantId(), event.userId());
            auditService.recordSystem("AUTH", "EMPLOYEE_RESIGNED_LOGOUT", "USER", event.userId(),
                    event.employeeNo(), null,
                    "Employee resigned; sys_user set RESIGNED and token_version=" + tokenVersion,
                    "SUCCESS", "HIGH", event.tenantId(), 0L, event.employeeId(), "SYSTEM",
                    AuditRequestContext.clientIp(), AuditRequestContext.traceId(),
                    List.of(AuditFieldDiff.of("status", "账号状态", "ACTIVE", "RESIGNED"),
                            AuditFieldDiff.of("token_version", "令牌版本",
                                    tokenVersion - 1, tokenVersion)));
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }
}
