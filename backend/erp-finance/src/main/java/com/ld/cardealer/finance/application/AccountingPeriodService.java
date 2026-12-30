package com.ld.cardealer.finance.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.approval.api.ApprovalCompletedEvent;
import com.ld.cardealer.approval.api.ApprovalFacade;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.DocumentTimeQuery;
import com.ld.cardealer.common.PageRequest;
import com.ld.cardealer.common.PageResult;
import com.ld.cardealer.finance.domain.AccountingPeriod;
import com.ld.cardealer.finance.infrastructure.AccountingPeriodMapper;
import com.ld.cardealer.finance.infrastructure.FinanceQueryMapper;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.event.AnalyticsRecalcRequestedEvent;
import com.ld.cardealer.infra.export.DocumentExportService;
import com.ld.cardealer.infra.period.PeriodPolicy;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class AccountingPeriodService implements PeriodPolicy {

    public static final java.util.Map<String, DocumentTimeQuery.Field> TIME_FIELDS = java.util.Map.of(
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME),
            "closedAt", new DocumentTimeQuery.Field("closedAt", "closed_at", DocumentTimeQuery.Kind.DATETIME));

    private static final Set<String> STATUSES = Set.of("OPEN", "CLOSED", "REOPENED");

    public record PeriodQuery(String status, String periodMonth, String keyword,
                              String timeField, String startDate, String endDate,
                              String sortField, String sortOrder, Boolean withTotal) {
        public PeriodQuery(String status, String periodMonth, String keyword,
                           String timeField, String startDate, String endDate) {
            this(status, periodMonth, keyword, timeField, startDate, endDate, null, null, null);
        }

        public PeriodQuery(String status, String periodMonth, String keyword,
                           String timeField, String startDate, String endDate,
                           String sortField, String sortOrder) {
            this(status, periodMonth, keyword, timeField, startDate, endDate, sortField, sortOrder, null);
        }
    }

    private static final Map<String, String> SORT_COLUMNS = Map.of(
            "storeId", "store_id",
            "periodMonth", "period_month",
            "status", "status",
            "closedAt", "closed_at",
            "reopenReason", "reopen_reason");

    private final AccountingPeriodMapper accountingPeriodMapper;
    private final AuditService auditService;
    private final FinanceQueryMapper queryMapper;
    private final ApprovalFacade approvalFacade;
    private final ReconciliationService reconciliationService;
    private final ApplicationEventPublisher eventPublisher;
    private final DocumentExportService exportService;

    public AccountingPeriodService(AccountingPeriodMapper accountingPeriodMapper, AuditService auditService,
                                   FinanceQueryMapper queryMapper, ApprovalFacade approvalFacade,
                                   ReconciliationService reconciliationService,
                                   ApplicationEventPublisher eventPublisher,
                                   DocumentExportService exportService) {
        this.accountingPeriodMapper = accountingPeriodMapper;
        this.auditService = auditService;
        this.queryMapper = queryMapper;
        this.approvalFacade = approvalFacade;
        this.reconciliationService = reconciliationService;
        this.eventPublisher = eventPublisher;
        this.exportService = exportService;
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

    public PageResult<AccountingPeriod> pagePeriods(PageRequest pageRequest, PeriodQuery filter) {
        TenantContext.CurrentUser current = TenantContext.require();
        boolean withTotal = filter.withTotal() == null || filter.withTotal();
        long total = withTotal ? countPeriods(current, filter) : 0L;
        List<AccountingPeriod> items = List.of();
        if (!withTotal || (total > 0 && pageRequest.offset() < total)) {
            QueryWrapper<AccountingPeriod> query = filterQuery(current, filter);
            FinanceQuerySupport.applySort(query, filter.sortField(), filter.sortOrder(),
                    SORT_COLUMNS, "period_month", false, "store_id", true);
            items = accountingPeriodMapper.selectList(query
                    .last("LIMIT " + pageRequest.size() + " OFFSET " + pageRequest.offset()));
        }
        return PageResult.of(items, total, pageRequest.page(), pageRequest.size());
    }

    public ResponseEntity<StreamingResponseBody> exportPeriods(PeriodQuery filter) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> auditFilters = new LinkedHashMap<>();
        auditFilters.put("status", filter.status());
        auditFilters.put("periodMonth", filter.periodMonth());
        auditFilters.put("keyword", filter.keyword());
        auditFilters.put("timeField", filter.timeField());
        auditFilters.put("startDate", filter.startDate());
        auditFilters.put("endDate", filter.endDate());
        return exportService.export("FINANCE", "FIN_ACCOUNTING_PERIOD", "finance_accounting_periods",
                auditFilters,
                List.of("门店ID", "账期", "状态", "关账人ID", "关账时间", "反关账时间",
                        "反关账原因", "创建时间"),
                (AccountingPeriod period) -> List.of(
                        period.getStoreId() == null ? "" : period.getStoreId(),
                        FinanceQuerySupport.text(period.getPeriodMonth()),
                        FinanceQuerySupport.text(period.getStatus()),
                        period.getClosedBy() == null ? "" : period.getClosedBy(),
                        FinanceQuerySupport.dateTime(period.getClosedAt()),
                        FinanceQuerySupport.dateTime(period.getReopenedAt()),
                        FinanceQuerySupport.text(period.getReopenReason()),
                        FinanceQuerySupport.dateTime(period.getCreatedAt())),
                () -> countPeriods(current, filter),
                (page, size) -> {
                    QueryWrapper<AccountingPeriod> query = filterQuery(current, filter);
                    FinanceQuerySupport.applySort(query, filter.sortField(), filter.sortOrder(),
                            SORT_COLUMNS, "period_month", false, "store_id", true);
                    return accountingPeriodMapper.selectList(query
                            .last("LIMIT " + size + " OFFSET " + (long) (page - 1) * size));
                });
    }

    private long countPeriods(TenantContext.CurrentUser current, PeriodQuery filter) {
        Long count = accountingPeriodMapper.selectCount(filterQuery(current, filter));
        return count == null ? 0L : count;
    }

    private QueryWrapper<AccountingPeriod> filterQuery(TenantContext.CurrentUser current,
                                                       PeriodQuery filter) {
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve(filter.timeField(), filter.startDate(), filter.endDate(),
                        TIME_FIELDS);
        QueryWrapper<AccountingPeriod> query = new QueryWrapper<>();
        FinanceQuerySupport.applyTenantAndStoreScope(query, current);
        FinanceQuerySupport.applyStatus(query, filter.status(), STATUSES);
        String periodMonth = FinanceQuerySupport.trimToNull(filter.periodMonth());
        if (periodMonth != null) {
            query.eq("period_month", periodMonth);
        }
        String keyword = FinanceQuerySupport.trimToNull(filter.keyword());
        if (keyword != null) {
            query.like("period_month", keyword);
        }
        DocumentTimeQuery.Range range = resolved.range();
        if (range.hasBound()) {
            if ("closedAt".equals(resolved.timeField())) {
                FinanceQuerySupport.applyDateTimeRange(query, resolved, "closed_at");
            } else {
                FinanceQuerySupport.applyDateTimeRange(query, resolved, "created_at");
            }
        }
        return query;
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
