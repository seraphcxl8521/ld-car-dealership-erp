package com.ld.cardealer.finance.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.finance.domain.AccountingPeriod;
import com.ld.cardealer.finance.infrastructure.AccountingPeriodMapper;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.period.PeriodPolicy;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.YearMonth;

@Service
public class AccountingPeriodService implements PeriodPolicy {

    private final AccountingPeriodMapper accountingPeriodMapper;
    private final AuditService auditService;
    private final JdbcTemplate jdbcTemplate;

    public AccountingPeriodService(AccountingPeriodMapper accountingPeriodMapper, AuditService auditService,
                                   JdbcTemplate jdbcTemplate) {
        this.accountingPeriodMapper = accountingPeriodMapper;
        this.auditService = auditService;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public PeriodState inspect(long storeId, String accountingPeriod) {
        AccountingPeriod period = find(storeId, accountingPeriod);
        if (period == null) {
            if (!YearMonth.now().toString().equals(accountingPeriod)) {
                return null;
            }
            period = createOpen(storeId, accountingPeriod);
        }
        return PeriodState.valueOf(period.getStatus());
    }

    @Override
    public void recordAudit(long storeId, String accountingPeriod, String action) {
        TenantContext.CurrentUser current = TenantContext.require();
        boolean switched = current.currentStoreId() != storeId;
        TenantContext.CurrentUser original = current;
        try {
            if (switched) {
                TenantContext.set(new TenantContext.CurrentUser(
                        current.tenantId(), current.userId(), current.userName(), storeId,
                        current.roleCodes(), current.dataScope(), current.actorType(),
                        current.delegatedByUserId()));
            }
            auditService.record("WRITE", "PERIOD_REOPENED_WRITE", "ACCOUNTING_PERIOD", null,
                    accountingPeriod, null, action, "SUCCESS");
        } finally {
            if (switched) {
                TenantContext.set(original);
            }
        }
    }

    public AccountingPeriod find(long storeId, String periodMonth) {
        TenantContext.CurrentUser current = TenantContext.require();
        return accountingPeriodMapper.selectOne(new LambdaQueryWrapper<AccountingPeriod>()
                .eq(AccountingPeriod::getTenantId, current.tenantId())
                .eq(AccountingPeriod::getStoreId, storeId)
                .eq(AccountingPeriod::getPeriodMonth, periodMonth));
    }

    private AccountingPeriod createOpen(long storeId, String periodMonth) {
        TenantContext.CurrentUser current = TenantContext.require();
        synchronized (AccountingPeriodService.class) {
            AccountingPeriod existing = find(storeId, periodMonth);
            if (existing != null) {
                return existing;
            }
            AccountingPeriod period = new AccountingPeriod();
            period.setId(IdWorker.getId());
            period.setTenantId(current.tenantId());
            period.setStoreId(storeId);
            period.setPeriodMonth(periodMonth);
            period.setStatus("OPEN");
            period.setCreatedAt(LocalDateTime.now());
            accountingPeriodMapper.insert(period);
            return period;
        }
    }

    public AccountingPeriod close(long storeId, String periodMonth) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_FINANCE", "STORE_FINANCE", "GROUP_ADMIN")) {
            throw BizException.forbidden("Current role cannot close accounting period");
        }
        AccountingPeriod period = find(storeId, periodMonth);
        if (period == null) {
            throw BizException.notFound("Accounting period not found");
        }
        if (!"OPEN".equals(period.getStatus()) && !"REOPENED".equals(period.getStatus())) {
            throw BizException.conflict("Accounting period cannot be closed from " + period.getStatus());
        }
        period.setStatus("CLOSED");
        period.setClosedBy(current.userId());
        period.setClosedAt(LocalDateTime.now());
        accountingPeriodMapper.updateById(period);
        auditService.record("WRITE", "ACCOUNTING_PERIOD_CLOSED", "ACCOUNTING_PERIOD", period.getId(),
                periodMonth, null, "Accounting period closed", "SUCCESS");
        return period;
    }

    public AccountingPeriod reopen(long storeId, String periodMonth, String reason) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_FINANCE", "GROUP_ADMIN")) {
            throw BizException.forbidden("Current role cannot reopen accounting period");
        }
        if (current.currentStoreId() != storeId) {
            throw BizException.forbidden("Store is outside the current user's data scope");
        }
        if (reason == null || reason.isBlank()) {
            throw BizException.badRequest("Reopen reason is required");
        }
        AccountingPeriod period = find(storeId, periodMonth);
        if (period == null) {
            throw BizException.notFound("Accounting period not found");
        }
        if (!"CLOSED".equals(period.getStatus())) {
            throw BizException.conflict("Only CLOSED period can be reopened");
        }
        long approvalId = IdWorker.getId();
        jdbcTemplate.update("""
                        INSERT INTO apr_instance
                        (id, tenant_id, store_id, biz_type, biz_id, biz_no, rule_id, applicant_id,
                         title, summary_json, current_step, total_steps, status, finished_at, created_at)
                        VALUES (?, ?, ?, 'PERIOD_REOPEN', ?, ?, NULL, ?, ?, NULL, 1, 1, 'APPROVED', ?, ?)
                        """,
                approvalId, current.tenantId(), storeId, period.getId(), periodMonth,
                current.userId(), "反关账 " + periodMonth, LocalDateTime.now(), LocalDateTime.now());
        period.setStatus("REOPENED");
        period.setReopenApprovalId(approvalId);
        period.setReopenReason(reason);
        accountingPeriodMapper.updateById(period);
        auditService.record("APPROVAL", "ACCOUNTING_PERIOD_REOPENED", "ACCOUNTING_PERIOD", period.getId(),
                periodMonth, null, reason, "SUCCESS");
        return period;
    }
}
