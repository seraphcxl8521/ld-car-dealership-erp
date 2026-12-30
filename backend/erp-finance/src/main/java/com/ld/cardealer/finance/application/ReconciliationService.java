package com.ld.cardealer.finance.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.DocumentTimeQuery;
import com.ld.cardealer.common.PageRequest;
import com.ld.cardealer.common.PageResult;
import com.ld.cardealer.finance.domain.PaymentOrder;
import com.ld.cardealer.finance.domain.PaymentTxn;
import com.ld.cardealer.finance.domain.ReconciliationBatch;
import com.ld.cardealer.finance.domain.ReconciliationDiff;
import com.ld.cardealer.finance.domain.Receivable;
import com.ld.cardealer.finance.api.ReceivablePaidEvent;
import com.ld.cardealer.finance.infrastructure.PaymentOrderMapper;
import com.ld.cardealer.finance.infrastructure.PaymentTxnMapper;
import com.ld.cardealer.finance.infrastructure.ReconciliationBatchMapper;
import com.ld.cardealer.finance.infrastructure.ReconciliationDiffMapper;
import com.ld.cardealer.finance.infrastructure.FinanceQueryMapper;
import com.ld.cardealer.finance.infrastructure.ReceivableMapper;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.event.AnalyticsRecalcRequestedEvent;
import com.ld.cardealer.infra.export.DocumentExportService;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

@Service
public class ReconciliationService {

    public static final java.util.Map<String, DocumentTimeQuery.Field> TIME_FIELDS = java.util.Map.of(
            "billDate", new DocumentTimeQuery.Field("billDate", "bill_date", DocumentTimeQuery.Kind.DATE),
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME));

    public record ChannelBillItem(String payOrderNo, String extTradeNo, long amountCents) {
    }

    public record CreateBatchRequest(LocalDate billDate, String payChannel, List<ChannelBillItem> channelBills) {
    }

    public record DiffActionRequest(String action, String remark) {
    }

    public record BatchView(ReconciliationBatch batch, List<ReconciliationDiff> diffs) {
    }

    private static final Set<String> STATUSES = Set.of("MATCHED", "HAS_DIFF", "RESOLVED");

    public record ReconciliationQuery(String status, LocalDate billDate, String month,
                                      String timeField, String startDate, String endDate,
                                      String sortField, String sortOrder, Boolean withTotal) {
        public ReconciliationQuery(String status, LocalDate billDate, String month,
                                   String timeField, String startDate, String endDate) {
            this(status, billDate, month, timeField, startDate, endDate, null, null, null);
        }

        public ReconciliationQuery(String status, LocalDate billDate, String month,
                                   String timeField, String startDate, String endDate,
                                   String sortField, String sortOrder) {
            this(status, billDate, month, timeField, startDate, endDate, sortField, sortOrder, null);
        }
    }

    private static final Map<String, String> SORT_COLUMNS = Map.of(
            "batch.batchNo", "batch_no",
            "batch.billDate", "bill_date",
            "batch.payChannel", "pay_channel",
            "batch.localCount", "local_count",
            "batch.channelCount", "channel_count",
            "batch.diffCount", "diff_count",
            "status", "status");

    private final ReconciliationBatchMapper batchMapper;
    private final ReconciliationDiffMapper diffMapper;
    private final PaymentOrderMapper paymentOrderMapper;
    private final PaymentTxnMapper paymentTxnMapper;
    private final AuditService auditService;
    private final ReceivableMapper receivableMapper;
    private final FinanceQueryMapper queryMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final FinancePeriodGuard financePeriodGuard;
    private final DocumentExportService exportService;

    public ReconciliationService(ReconciliationBatchMapper batchMapper, ReconciliationDiffMapper diffMapper,
                                 PaymentOrderMapper paymentOrderMapper, PaymentTxnMapper paymentTxnMapper,
                                 AuditService auditService, ReceivableMapper receivableMapper,
                                 FinanceQueryMapper queryMapper, ApplicationEventPublisher eventPublisher,
                                 FinancePeriodGuard financePeriodGuard,
                                 DocumentExportService exportService) {
        this.batchMapper = batchMapper;
        this.diffMapper = diffMapper;
        this.paymentOrderMapper = paymentOrderMapper;
        this.paymentTxnMapper = paymentTxnMapper;
        this.auditService = auditService;
        this.receivableMapper = receivableMapper;
        this.queryMapper = queryMapper;
        this.eventPublisher = eventPublisher;
        this.financePeriodGuard = financePeriodGuard;
        this.exportService = exportService;
    }

    public PageResult<BatchView> page(PageRequest pageRequest, ReconciliationQuery filter) {
        TenantContext.CurrentUser current = TenantContext.require();
        boolean withTotal = filter.withTotal() == null || filter.withTotal();
        long total = withTotal ? count(current, filter) : 0L;
        List<BatchView> items = new ArrayList<>();
        if (!withTotal || (total > 0 && pageRequest.offset() < total)) {
            QueryWrapper<ReconciliationBatch> query = filterQuery(current, filter);
            FinanceQuerySupport.applySort(query, filter.sortField(), filter.sortOrder(),
                    SORT_COLUMNS, "bill_date", false, "id", false);
            List<ReconciliationBatch> batches = batchMapper.selectList(query
                    .last("LIMIT " + pageRequest.size() + " OFFSET " + pageRequest.offset()));
            for (ReconciliationBatch batch : batches) {
                items.add(toView(batch));
            }
        }
        return PageResult.of(items, total, pageRequest.page(), pageRequest.size());
    }

    public ResponseEntity<StreamingResponseBody> export(ReconciliationQuery filter) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> auditFilters = new LinkedHashMap<>();
        auditFilters.put("status", filter.status());
        auditFilters.put("billDate", filter.billDate());
        auditFilters.put("month", filter.month());
        auditFilters.put("timeField", filter.timeField());
        auditFilters.put("startDate", filter.startDate());
        auditFilters.put("endDate", filter.endDate());
        return exportService.export("FINANCE", "FIN_RECONCILIATION_BATCH", "finance_reconciliation_batches",
                auditFilters,
                List.of("批次号", "归属门店", "支付渠道", "账单日期", "通道笔数", "通道金额(元)",
                        "本地笔数", "本地金额(元)", "差异笔数", "状态", "差异全部处理时间", "创建时间"),
                (ReconciliationBatch batch) -> List.of(
                        FinanceQuerySupport.text(batch.getBatchNo()),
                        batch.getStoreId() == null ? "" : batch.getStoreId(),
                        FinanceQuerySupport.text(batch.getPayChannel()),
                        FinanceQuerySupport.date(batch.getBillDate()),
                        batch.getChannelCount() == null ? "" : batch.getChannelCount(),
                        FinanceQuerySupport.cents(batch.getChannelAmountCents()),
                        batch.getLocalCount() == null ? "" : batch.getLocalCount(),
                        FinanceQuerySupport.cents(batch.getLocalAmountCents()),
                        batch.getDiffCount() == null ? "" : batch.getDiffCount(),
                        FinanceQuerySupport.text(batch.getStatus()),
                        FinanceQuerySupport.dateTime(batch.getResolvedAt()),
                        FinanceQuerySupport.dateTime(batch.getCreatedAt())),
                () -> count(current, filter),
                (page, size) -> {
                    QueryWrapper<ReconciliationBatch> query = filterQuery(current, filter);
                    FinanceQuerySupport.applySort(query, filter.sortField(), filter.sortOrder(),
                            SORT_COLUMNS, "bill_date", false, "id", false);
                    return batchMapper.selectList(query
                            .last("LIMIT " + size + " OFFSET " + (long) (page - 1) * size));
                });
    }

    private long count(TenantContext.CurrentUser current, ReconciliationQuery filter) {
        Long count = batchMapper.selectCount(filterQuery(current, filter));
        return count == null ? 0L : count;
    }

    private QueryWrapper<ReconciliationBatch> filterQuery(TenantContext.CurrentUser current,
                                                          ReconciliationQuery filter) {
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve(filter.timeField(), filter.startDate(), filter.endDate(),
                        TIME_FIELDS, "billDate");
        QueryWrapper<ReconciliationBatch> query = new QueryWrapper<>();
        FinanceQuerySupport.applyTenantAndStoreScope(query, current);
        FinanceQuerySupport.applyStatus(query, filter.status(), STATUSES);
        if (filter.billDate() != null) {
            query.eq("bill_date", filter.billDate());
        }
        String month = FinanceQuerySupport.trimToNull(filter.month());
        if (month != null) {
            YearMonth ym;
            try {
                ym = YearMonth.parse(month);
            } catch (Exception ex) {
                throw BizException.badRequest("month must use YYYY-MM");
            }
            query.ge("bill_date", ym.atDay(1)).le("bill_date", ym.atEndOfMonth());
        }
        DocumentTimeQuery.Range range = resolved.range();
        if (range.hasBound()) {
            if ("createdAt".equals(resolved.timeField())) {
                FinanceQuerySupport.applyDateTimeRange(query, resolved, "created_at");
            } else {
                FinanceQuerySupport.applyDateRange(query, resolved, "bill_date");
            }
        }
        return query;
    }

    public BatchView detail(long batchId) {
        TenantContext.CurrentUser current = TenantContext.require();
        ReconciliationBatch batch = requireBatch(current, batchId);
        return toView(batch);
    }

    @Transactional
    public BatchView createBatch(CreateBatchRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE", "STORE_FINANCE")) {
            throw BizException.forbidden("Current role cannot run reconciliation");
        }
        LocalDate billDate = request.billDate() == null ? LocalDate.now().minusDays(1) : request.billDate();
        String payChannel = request.payChannel() == null || request.payChannel().isBlank()
                ? "BANK_TRANSFER" : request.payChannel();
        ReconciliationBatch existing = batchMapper.selectOne(new LambdaQueryWrapper<ReconciliationBatch>()
                .eq(ReconciliationBatch::getTenantId, current.tenantId())
                .eq(ReconciliationBatch::getStoreId, current.currentStoreId())
                .eq(ReconciliationBatch::getPayChannel, payChannel)
                .eq(ReconciliationBatch::getBillDate, billDate));
        if (existing != null) {
            return toView(existing);
        }
        LocalDateTime start = billDate.atStartOfDay();
        LocalDateTime end = billDate.plusDays(1).atStartOfDay();
        List<PaymentOrder> localOrders = paymentOrderMapper.selectList(new LambdaQueryWrapper<PaymentOrder>()
                .eq(PaymentOrder::getTenantId, current.tenantId())
                .eq(PaymentOrder::getStoreId, current.currentStoreId())
                .eq(PaymentOrder::getPayChannel, payChannel)
                .eq(PaymentOrder::getStatus, "SUCCESS")
                .ge(PaymentOrder::getConfirmedAt, start)
                .lt(PaymentOrder::getConfirmedAt, end)
                .orderByAsc(PaymentOrder::getPayOrderNo));
        List<PaymentTxn> localTxns = paymentTxnMapper.selectList(new LambdaQueryWrapper<PaymentTxn>()
                .eq(PaymentTxn::getTenantId, current.tenantId())
                .eq(PaymentTxn::getStoreId, current.currentStoreId())
                .eq(PaymentTxn::getPayChannel, payChannel)
                .ge(PaymentTxn::getOccurredAt, start)
                .lt(PaymentTxn::getOccurredAt, end)
                .orderByAsc(PaymentTxn::getId));
        Map<String, Long> txnByOrder = new HashMap<>();
        for (PaymentTxn txn : localTxns) {
            txnByOrder.put(String.valueOf(txn.getPayOrderId()), txn.getAmountCents());
        }
        Map<String, Long> localByNo = new HashMap<>();
        for (PaymentOrder order : localOrders) {
            localByNo.put(order.getPayOrderNo(), txnByOrder.getOrDefault(String.valueOf(order.getId()),
                    order.getAmountCents()));
        }
        Map<String, ChannelBillItem> channelByNo = new HashMap<>();
        if (request.channelBills() != null) {
            for (ChannelBillItem item : request.channelBills()) {
                if (item.payOrderNo() == null || item.payOrderNo().isBlank()) {
                    throw BizException.badRequest("payOrderNo is required in channel bill");
                }
                channelByNo.put(item.payOrderNo(), item);
            }
        }
        long batchId = IdWorker.getId();
        LocalDateTime now = LocalDateTime.now();
        ReconciliationBatch batch = new ReconciliationBatch();
        batch.setId(batchId);
        batch.setTenantId(current.tenantId());
        batch.setStoreId(current.currentStoreId());
        batch.setBatchNo("RCB-" + batchId);
        batch.setPayChannel(payChannel);
        batch.setBillDate(billDate);
        batch.setChannelCount(channelByNo.size());
        batch.setChannelAmountCents(channelByNo.values().stream().mapToLong(ChannelBillItem::amountCents).sum());
        batch.setLocalCount(localByNo.size());
        batch.setLocalAmountCents(localByNo.values().stream().mapToLong(Long::longValue).sum());
        batch.setCreatedBy(current.userId());
        batch.setCreatedAt(now);
        batch.setUpdatedAt(now);
        int diffCount = 0;
        for (Map.Entry<String, Long> entry : localByNo.entrySet()) {
            String payOrderNo = entry.getKey();
            long localAmount = entry.getValue();
            ChannelBillItem channel = channelByNo.get(payOrderNo);
            if (channel == null) {
                insertDiff(batch, "LOCAL_ONLY", payOrderNo, null, 0L, localAmount, now);
                diffCount++;
            } else if (channel.amountCents() != localAmount) {
                insertDiff(batch, "AMOUNT_MISMATCH", payOrderNo, channel.extTradeNo(),
                        channel.amountCents(), localAmount, now);
                diffCount++;
            }
        }
        for (Map.Entry<String, ChannelBillItem> entry : channelByNo.entrySet()) {
            if (!localByNo.containsKey(entry.getKey())) {
                ChannelBillItem item = entry.getValue();
                insertDiff(batch, "CHANNEL_ONLY", item.payOrderNo(), item.extTradeNo(),
                        item.amountCents(), 0L, now);
                diffCount++;
            }
        }
        batch.setDiffCount(diffCount);
        batch.setStatus(diffCount == 0 ? "MATCHED" : "HAS_DIFF");
        batch.setResolvedAt(diffCount == 0 ? now : null);
        batchMapper.insert(batch);
        auditService.record("WRITE", "RECONCILIATION_BATCH_CREATED", "RECONCILIATION_BATCH",
                batchId, batch.getBatchNo(), null,
                "Daily reconciliation created with " + diffCount + " diffs", "SUCCESS");
        return toView(batch);
    }

    @Transactional
    public ReconciliationDiff resolveDiff(long diffId, DiffActionRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE", "STORE_FINANCE")) {
            throw BizException.forbidden("Current role cannot resolve reconciliation diffs");
        }
        ReconciliationDiff diff = diffMapper.selectById(diffId);
        if (diff == null || !diff.getTenantId().equals(current.tenantId())
                || !diff.getStoreId().equals(current.currentStoreId())) {
            throw BizException.notFound("Reconciliation diff is not in the current store");
        }
        if (!"OPEN".equals(diff.getHandleStatus())) {
            throw BizException.conflict("Reconciliation diff is already handled");
        }
        String action = request == null || request.action() == null || request.action().isBlank()
                ? "RESOLVE" : request.action().trim().toUpperCase();
        if (!List.of("SUPPLEMENT", "ADJUST", "RESOLVE", "CLOSE").contains(action)) {
            throw BizException.badRequest("Unsupported reconciliation action");
        }
        if ("SUPPLEMENT".equals(action) && !"CHANNEL_ONLY".equals(diff.getDiffType())) {
            throw BizException.conflict("Only CHANNEL_ONLY long payment can be supplemented");
        }
        ReconciliationBatch batch = batchMapper.selectById(diff.getBatchId());
        if (batch == null || !batch.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Reconciliation batch not found");
        }
        LocalDateTime now = LocalDateTime.now();
        if ("SUPPLEMENT".equals(action)) {
            supplementChannelOnly(current, diff, batch, now, request == null ? null : request.remark());
        }
        diff.setHandleStatus("CLOSE".equals(action) ? "CLOSED" : "RESOLVED");
        diff.setHandleAction(action);
        diff.setHandleRemark(request == null ? null : request.remark());
        diff.setHandledBy(current.userId());
        diff.setHandledAt(now);
        diffMapper.updateById(diff);
        refreshBatchStatus(diff.getBatchId());
        auditService.record("WRITE", "RECONCILIATION_DIFF_" + action, "RECONCILIATION_DIFF",
                diffId, diff.getPayOrderNo(), null,
                "Reconciliation diff handled: " + action, "SUCCESS");
        return diff;
    }

    public long openDiffCount(long storeId, YearMonth month) {
        TenantContext.CurrentUser current = TenantContext.require();
        Long count = queryMapper.countOpenReconciliationDiffs(current.tenantId(), storeId,
                month.atDay(1), month.atEndOfMonth());
        return count == null ? 0L : count;
    }

    private void supplementChannelOnly(TenantContext.CurrentUser current, ReconciliationDiff diff,
                                       ReconciliationBatch batch, LocalDateTime now, String remark) {
        financePeriodGuard.requireOpen(diff.getStoreId(), YearMonth.from(now).toString());
        Long existing = queryMapper.countPaymentOrderByNo(current.tenantId(), diff.getPayOrderNo());
        if (existing != null && existing > 0) {
            throw BizException.conflict("Supplement payment order already exists for " + diff.getPayOrderNo());
        }
        Long arCount = queryMapper.countSupplementReceivable(current.tenantId(),
                diff.getStoreId(), diff.getId());
        if (arCount != null && arCount > 0) {
            throw BizException.conflict("Reconciliation diff has already been supplemented");
        }
        long amountCents = diff.getChannelAmountCents() == null ? 0L : diff.getChannelAmountCents();
        if (amountCents <= 0) {
            throw BizException.conflict("Supplement amount must be positive");
        }
        Receivable receivable = new Receivable();
        receivable.setId(IdWorker.getId());
        receivable.setStoreId(diff.getStoreId());
        receivable.setArNo("AR-RECON-" + diff.getId());
        receivable.setBizType("RECONCILIATION_SUPPLEMENT");
        receivable.setBizId(diff.getId());
        receivable.setPayerName("对账长款补单-" + batch.getPayChannel());
        receivable.setFeeCategory("RECON_SUPPLEMENT");
        receivable.setReceivableCents(amountCents);
        receivable.setReceivedCents(amountCents);
        receivable.setStatus("PAID");
        receivable.setPaidAt(now);
        receivable.setCreatedAt(now);
        receivableMapper.insert(receivable);

        PaymentOrder pay = new PaymentOrder();
        pay.setId(IdWorker.getId());
        pay.setStoreId(diff.getStoreId());
        pay.setPayOrderNo(diff.getPayOrderNo());
        pay.setArId(receivable.getId());
        pay.setBizType("RECONCILIATION_SUPPLEMENT");
        pay.setBizId(diff.getId());
        pay.setPayChannel(batch.getPayChannel());
        pay.setAmountCents(amountCents);
        pay.setStatus("SUCCESS");
        pay.setVoucherNote("RECON_SUPPLEMENT:" + diff.getId()
                + (remark == null || remark.isBlank() ? "" : " " + remark.trim()));
        pay.setConfirmedBy(current.userId());
        pay.setConfirmedAt(now);
        pay.setPaidAt(now);
        pay.setCreatedAt(now);
        paymentOrderMapper.insert(pay);

        PaymentTxn txn = new PaymentTxn();
        txn.setId(IdWorker.getId());
        txn.setStoreId(diff.getStoreId());
        txn.setTxnNo("TXN-RECON-" + diff.getId());
        txn.setDirection("IN");
        txn.setPayChannel(batch.getPayChannel());
        txn.setPayOrderId(pay.getId());
        txn.setArId(receivable.getId());
        txn.setAmountCents(amountCents);
        txn.setOperatorId(current.userId());
        txn.setOccurredAt(now);
        txn.setAccountingPeriod(YearMonth.from(now).toString());
        paymentTxnMapper.insert(txn);

        auditService.record("WRITE", "RECONCILIATION_SUPPLEMENT_CREATED", "PAYMENT_ORDER",
                pay.getId(), pay.getPayOrderNo(), null,
                "Channel-only long payment supplemented for diff " + diff.getId(), "SUCCESS");
        eventPublisher.publishEvent(new ReceivablePaidEvent(
                current.tenantId(), diff.getStoreId(), "RECONCILIATION_SUPPLEMENT", diff.getId()));
        eventPublisher.publishEvent(new AnalyticsRecalcRequestedEvent(
                current.tenantId(), diff.getStoreId(), YearMonth.from(now).toString(), null));
    }

    private void insertDiff(ReconciliationBatch batch, String diffType, String payOrderNo,
                            String extTradeNo, long channelAmountCents, long localAmountCents,
                            LocalDateTime now) {
        ReconciliationDiff diff = new ReconciliationDiff();
        diff.setId(IdWorker.getId());
        diff.setTenantId(batch.getTenantId());
        diff.setStoreId(batch.getStoreId());
        diff.setBatchId(batch.getId());
        diff.setDiffType(diffType);
        diff.setPayOrderNo(payOrderNo);
        diff.setExtTradeNo(extTradeNo);
        diff.setChannelAmountCents(channelAmountCents);
        diff.setLocalAmountCents(localAmountCents);
        diff.setHandleStatus("OPEN");
        diff.setCreatedAt(now);
        diffMapper.insert(diff);
    }

    private void refreshBatchStatus(long batchId) {
        Long open = diffMapper.selectCount(new LambdaQueryWrapper<ReconciliationDiff>()
                .eq(ReconciliationDiff::getBatchId, batchId)
                .eq(ReconciliationDiff::getHandleStatus, "OPEN"));
        ReconciliationBatch batch = batchMapper.selectById(batchId);
        if (batch == null) {
            return;
        }
        batch.setStatus(open != null && open > 0 ? "HAS_DIFF" : "RESOLVED");
        batch.setResolvedAt(open != null && open > 0 ? null : LocalDateTime.now());
        batch.setUpdatedAt(LocalDateTime.now());
        batchMapper.updateById(batch);
    }

    private BatchView toView(ReconciliationBatch batch) {
        List<ReconciliationDiff> diffs = diffMapper.selectList(new LambdaQueryWrapper<ReconciliationDiff>()
                .eq(ReconciliationDiff::getBatchId, batch.getId())
                .orderByAsc(ReconciliationDiff::getId));
        return new BatchView(batch, diffs);
    }

    private ReconciliationBatch requireBatch(TenantContext.CurrentUser current, long batchId) {
        ReconciliationBatch batch = batchMapper.selectById(batchId);
        if (batch == null || !batch.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Reconciliation batch not found");
        }
        if (!current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE")
                && !batch.getStoreId().equals(current.currentStoreId())) {
            throw BizException.notFound("Reconciliation batch is not in the current store");
        }
        return batch;
    }
}
