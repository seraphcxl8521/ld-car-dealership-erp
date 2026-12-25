package com.ld.cardealer.finance.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.approval.api.ApprovalCompletedEvent;
import com.ld.cardealer.approval.api.ApprovalFacade;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.DocumentTimeQuery;
import com.ld.cardealer.finance.domain.AccountingPeriod;
import com.ld.cardealer.finance.infrastructure.AccountingPeriodMapper;
import com.ld.cardealer.finance.infrastructure.FinanceQueryMapper;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.event.AnalyticsRecalcRequestedEvent;
import com.ld.cardealer.infra.period.PeriodPolicy;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

@Service
public class AccountingPeriodService implements PeriodPolicy {

    public static final java.util.Map<String, DocumentTimeQuery.Field> TIME_FIELDS = java.util.Map.of(
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME),
            "closedAt", new DocumentTimeQuery.Field("closedAt", "closed_at", DocumentTimeQuery.Kind.DATETIME));

    private final AccountingPeriodMapper accountingPeriodMapper;
    private final AuditService auditService;
    private final FinanceQueryMapper queryMapper;
    private final ApprovalFacade approvalFacade;
    private final ReconciliationService reconciliationService;
    private final ApplicationEventPublisher eventPublisher;

    public AccountingPeriodService(AccountingPeriodMapper accountingPeriodMapper, AuditService auditService,
                                   FinanceQueryMapper queryMapper, ApprovalFacade approvalFacade,
                                   ReconciliationService reconciliationService,
                                   ApplicationEventPublisher eventPublisher) {
        this.accountingPeriodMapper = accountingPeriodMapper;
        this.auditService = auditService;
        this.queryMapper = queryMapper;
        this.approvalFacade = approvalFacade;
        this.reconciliationService = reconciliationService;
        this.eventPublisher = eventPublisher;
    }

    @Override
    public PeriodState inspect(long storeId, String accountingPeriod) {
        AccountingPeriod period = withTenantWideRead(() -> find(storeId, accountingPeriod));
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

    private <T> T withTenantWideRead(java.util.function.Supplier<T> action) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (current.hasAllTenantScope()) {
            return action.get();
        }
        TenantContext.set(new TenantContext.CurrentUser(
                current.tenantId(), current.userId(), current.userName(), current.currentStoreId(),
                current.roleCodes(), "ALL_TENANT", current.actorType(), current.delegatedByUserId(),
                current.permittedStoreIds(), current.hasAllStores()));
        try {
            return action.get();
        } finally {
            TenantContext.set(current);
        }
    }

    public List<AccountingPeriod> listPeriods(String status) {
        return listPeriods(status, null, null, null, null);
    }

    public List<AccountingPeriod> listPeriods(String status, String timeField,
                                              String startDate, String endDate) {
        return listPeriods(status, timeField, startDate, endDate, null);
    }

    public List<AccountingPeriod> listPeriods(String status, String timeField,
                                              String startDate, String endDate,
                                              String periodMonth) {
        TenantContext.CurrentUser current = TenantContext.require();
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve(timeField, startDate, endDate, TIME_FIELDS);
        LambdaQueryWrapper<AccountingPeriod> query = new LambdaQueryWrapper<AccountingPeriod>()
                .eq(AccountingPeriod::getTenantId, current.tenantId())
                .orderByDesc(AccountingPeriod::getPeriodMonth)
                .orderByAsc(AccountingPeriod::getStoreId);
        if (!current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE")) {
            query.eq(AccountingPeriod::getStoreId, current.currentStoreId());
        }
        if (status != null && !status.isBlank()) {
            query.eq(AccountingPeriod::getStatus, status.trim().toUpperCase());
        }
        if (periodMonth != null && !periodMonth.isBlank()) {
            query.eq(AccountingPeriod::getPeriodMonth, periodMonth.trim());
        }
        DocumentTimeQuery.Range range = resolved.range();
        if (range.hasBound()) {
            if ("closedAt".equals(resolved.timeField())) {
                query.ge(AccountingPeriod::getClosedAt, range.startInclusive())
                        .lt(AccountingPeriod::getClosedAt, range.endExclusive());
            } else {
                query.ge(AccountingPeriod::getCreatedAt, range.startInclusive())
                        .lt(AccountingPeriod::getCreatedAt, range.endExclusive());
            }
        }
        return accountingPeriodMapper.selectList(query);
    }

    private AccountingPeriod createOpen(long storeId, String periodMonth) {
        TenantContext.CurrentUser current = TenantContext.require();
        synchronized (AccountingPeriodService.class) {
            AccountingPeriod existing = withTenantWideRead(() -> find(storeId, periodMonth));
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
            withTenantWideRead(() -> {
                accountingPeriodMapper.insert(period);
                return null;
            });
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
        Long pendingCashier = queryMapper.countPendingCashier(current.tenantId(), storeId,
                YearMonth.parse(periodMonth).atDay(1).atStartOfDay(),
                YearMonth.parse(periodMonth).plusMonths(1).atDay(1).atStartOfDay());
        if (pendingCashier != null && pendingCashier > 0) {
            throw BizException.conflict("Cannot close period with pending cashier confirmations");
        }
        long openDiffs = reconciliationService.openDiffCount(storeId, YearMonth.parse(periodMonth));
        if (openDiffs > 0) {
            throw BizException.conflict("Cannot close period with OPEN reconciliation differences");
        }
        period.setStatus("CLOSED");
        period.setClosedBy(current.userId());
        period.setClosedAt(LocalDateTime.now());
        accountingPeriodMapper.updateById(period);
        auditService.record("WRITE", "ACCOUNTING_PERIOD_CLOSED", "ACCOUNTING_PERIOD", period.getId(),
                periodMonth, null, "Accounting period closed", "SUCCESS");
        eventPublisher.publishEvent(new AnalyticsRecalcRequestedEvent(
                current.tenantId(), storeId, periodMonth, null));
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
        ApprovalFacade.ApprovalResult result = approvalFacade.request(
                new ApprovalFacade.ApprovalRequest(
                        "PERIOD_REOPEN", period.getId(), periodMonth,
                        "反关账 " + periodMonth,
                        "{\"reason\":" + jsonString(reason)
                                + ",\"period_month\":" + jsonString(periodMonth) + "}",
                        java.util.Map.of("store_id", storeId),
                        "REJECT_PENDING", storeId));
        period.setReopenApprovalId(result.instanceId());
        period.setReopenReason(reason);
        accountingPeriodMapper.updateById(period);
        return period;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onApprovalCompleted(ApprovalCompletedEvent event) {
        if (!"PERIOD_REOPEN".equals(event.bizType()) || !event.approved()) {
            return;
        }
        TenantContext.CurrentUser previous = TenantContext.peek();
        TenantContext.set(new TenantContext.CurrentUser(
                event.tenantId(), 0L, "SYSTEM", event.storeId(),
                List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
        try {
            AccountingPeriod period = accountingPeriodMapper.selectById(event.bizId());
            if (period == null || !period.getTenantId().equals(event.tenantId())
                    || !period.getStoreId().equals(event.storeId())) {
                return;
            }
            if (!"CLOSED".equals(period.getStatus())) {
                return;
            }
            period.setStatus("REOPENED");
            period.setReopenedAt(LocalDateTime.now());
            period.setReopenApprovalId(event.instanceId());
            accountingPeriodMapper.updateById(period);
            auditService.record("APPROVAL", "ACCOUNTING_PERIOD_REOPENED", "ACCOUNTING_PERIOD",
                    period.getId(), period.getPeriodMonth(), null,
                    "Accounting period reopened via approval " + event.instanceId(), "SUCCESS");
            eventPublisher.publishEvent(new AnalyticsRecalcRequestedEvent(
                    event.tenantId(), event.storeId(), period.getPeriodMonth(), null));
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }

    private String jsonString(String value) {
        if (value == null) {
            return "null";
        }
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
