package com.ld.cardealer.finance.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.DocumentTimeQuery;
import com.ld.cardealer.common.Money;
import com.ld.cardealer.common.PageRequest;
import com.ld.cardealer.common.PageResult;
import com.ld.cardealer.finance.api.ReceivableFacade;
import com.ld.cardealer.finance.api.ReceivablePaidEvent;
import com.ld.cardealer.finance.api.VehicleMarginFacade;
import com.ld.cardealer.finance.domain.PaymentOrder;
import com.ld.cardealer.finance.domain.PaymentTxn;
import com.ld.cardealer.finance.domain.Receivable;
import com.ld.cardealer.finance.infrastructure.PaymentOrderMapper;
import com.ld.cardealer.finance.infrastructure.PaymentTxnMapper;
import com.ld.cardealer.finance.infrastructure.ReceivableMapper;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.event.AnalyticsRecalcRequestedEvent;
import com.ld.cardealer.infra.export.DocumentExportService;
import com.ld.cardealer.infra.period.PeriodGuard;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class PaymentService {

    public static final java.util.Map<String, DocumentTimeQuery.Field> PAYMENT_ORDER_TIME_FIELDS =
            java.util.Map.of(
                    "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at",
                            DocumentTimeQuery.Kind.DATETIME),
                    "paidAt", new DocumentTimeQuery.Field("paidAt", "paid_at",
                            DocumentTimeQuery.Kind.DATETIME),
                    "confirmedAt", new DocumentTimeQuery.Field("confirmedAt", "confirmed_at",
                            DocumentTimeQuery.Kind.DATETIME));
    public static final java.util.Map<String, DocumentTimeQuery.Field> PAYMENT_TXN_TIME_FIELDS =
            java.util.Map.of(
                    "occurredAt", new DocumentTimeQuery.Field("occurredAt", "occurred_at",
                            DocumentTimeQuery.Kind.DATETIME),
                    "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at",
                            DocumentTimeQuery.Kind.DATETIME));

    private static final Set<String> PAYMENT_ORDER_STATUSES = Set.of(
            "INIT", "PAYING", "PENDING_CASHIER_CONFIRM", "SUCCESS", "REJECTED", "FAILED", "CLOSED");
    private static final Set<String> TXN_DIRECTIONS = Set.of("IN", "OUT");

    public record PaymentOrderQuery(String status, String payChannel, String keyword,
                                    String timeField, String startDate, String endDate,
                                    String sortField, String sortOrder, Boolean withTotal) {
        public PaymentOrderQuery(String status, String payChannel, String keyword,
                                 String timeField, String startDate, String endDate) {
            this(status, payChannel, keyword, timeField, startDate, endDate, null, null, null);
        }

        public PaymentOrderQuery(String status, String payChannel, String keyword,
                                 String timeField, String startDate, String endDate,
                                 String sortField, String sortOrder) {
            this(status, payChannel, keyword, timeField, startDate, endDate, sortField, sortOrder, null);
        }
    }

    public record PaymentTxnQuery(String direction, String payChannel, String accountingPeriod,
                                  String keyword, String timeField, String startDate, String endDate,
                                  String sortField, String sortOrder, Boolean withTotal) {
        public PaymentTxnQuery(String direction, String payChannel, String accountingPeriod,
                               String keyword, String timeField, String startDate, String endDate) {
            this(direction, payChannel, accountingPeriod, keyword, timeField, startDate, endDate,
                    null, null, null);
        }

        public PaymentTxnQuery(String direction, String payChannel, String accountingPeriod,
                               String keyword, String timeField, String startDate, String endDate,
                               String sortField, String sortOrder) {
            this(direction, payChannel, accountingPeriod, keyword, timeField, startDate, endDate,
                    sortField, sortOrder, null);
        }
    }

    private static final Map<String, String> PAYMENT_ORDER_SORT_COLUMNS = Map.of(
            "payOrderNo", "pay_order_no",
            "bizType", "biz_type",
            "bizId", "biz_id",
            "payChannel", "pay_channel",
            "amountCents", "amount_cents",
            "status", "status",
            "voucherNote", "voucher_note",
            "createdAt", "created_at");

    private static final Map<String, String> PAYMENT_TXN_SORT_COLUMNS = Map.of(
            "txnNo", "txn_no",
            "direction", "direction",
            "payChannel", "pay_channel",
            "amountCents", "amount_cents",
            "accountingPeriod", "accounting_period",
            "payOrderId", "pay_order_id",
            "occurredAt", "occurred_at");

    public record CreateTransferRequest(long arId, long amountCents, String voucherNote) {
    }

    private final PaymentOrderMapper paymentOrderMapper;
    private final PaymentTxnMapper paymentTxnMapper;
    private final ReceivableMapper receivableMapper;
    private final ReceivableFacade receivableFacade;
    private final AuditService auditService;
    private final ApplicationEventPublisher eventPublisher;
    private final VehicleMarginFacade vehicleMarginFacade;
    private final DocumentExportService exportService;

    public PaymentService(PaymentOrderMapper paymentOrderMapper, PaymentTxnMapper paymentTxnMapper,
                          ReceivableMapper receivableMapper,
                          ReceivableFacade receivableFacade,
                          AuditService auditService, ApplicationEventPublisher eventPublisher,
                          VehicleMarginFacade vehicleMarginFacade,
                          DocumentExportService exportService) {
        this.paymentOrderMapper = paymentOrderMapper;
        this.paymentTxnMapper = paymentTxnMapper;
        this.receivableMapper = receivableMapper;
        this.receivableFacade = receivableFacade;
        this.auditService = auditService;
        this.eventPublisher = eventPublisher;
        this.vehicleMarginFacade = vehicleMarginFacade;
        this.exportService = exportService;
    }

    public List<PaymentOrder> pendingCashierQueue() {
        return pendingCashierQueue(null, null, null);
    }

    public List<PaymentOrder> pendingCashierQueue(String timeField, String startDate, String endDate) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireFinanceRole(current);
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve(timeField, startDate, endDate, PAYMENT_ORDER_TIME_FIELDS);
        LambdaQueryWrapper<PaymentOrder> query = new LambdaQueryWrapper<PaymentOrder>()
                .eq(PaymentOrder::getTenantId, current.tenantId())
                .eq(PaymentOrder::getStoreId, current.currentStoreId())
                .eq(PaymentOrder::getStatus, "PENDING_CASHIER_CONFIRM")
                .orderByAsc(PaymentOrder::getCreatedAt);
        DocumentTimeQuery.Range range = resolved.range();
        if (range.hasBound()) {
            switch (resolved.timeField()) {
                case "confirmedAt" -> query.ge(PaymentOrder::getConfirmedAt, range.startInclusive())
                        .lt(PaymentOrder::getConfirmedAt, range.endExclusive());
                case "paidAt" -> query.ge(PaymentOrder::getPaidAt, range.startInclusive())
                        .lt(PaymentOrder::getPaidAt, range.endExclusive());
                default -> query.ge(PaymentOrder::getCreatedAt, range.startInclusive())
                        .lt(PaymentOrder::getCreatedAt, range.endExclusive());
            }
        }
        return paymentOrderMapper.selectList(query);
    }

    public PageResult<PaymentOrder> pagePaymentOrders(PageRequest pageRequest, PaymentOrderQuery filter) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireFinanceRole(current);
        boolean withTotal = filter.withTotal() == null || filter.withTotal();
        long total = withTotal ? countPaymentOrders(current, filter) : 0L;
        List<PaymentOrder> items = List.of();
        if (!withTotal || (total > 0 && pageRequest.offset() < total)) {
            QueryWrapper<PaymentOrder> query = paymentOrderQuery(current, filter);
            FinanceQuerySupport.applySort(query, filter.sortField(), filter.sortOrder(),
                    PAYMENT_ORDER_SORT_COLUMNS, "created_at", false, "id", false);
            items = paymentOrderMapper.selectList(query
                    .last("LIMIT " + pageRequest.size() + " OFFSET " + pageRequest.offset()));
        }
        Map<String, Object> summary = paymentOrderSummary(current, filter, withTotal ? total : null);
        return PageResult.of(items, total, pageRequest.page(), pageRequest.size(), summary);
    }

    public ResponseEntity<StreamingResponseBody> exportPaymentOrders(PaymentOrderQuery filter) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireFinanceRole(current);
        Map<String, Object> auditFilters = new LinkedHashMap<>();
        auditFilters.put("status", filter.status());
        auditFilters.put("payChannel", filter.payChannel());
        auditFilters.put("keyword", filter.keyword());
        auditFilters.put("timeField", filter.timeField());
        auditFilters.put("startDate", filter.startDate());
        auditFilters.put("endDate", filter.endDate());
        return exportService.export("FINANCE", "FIN_PAYMENT_ORDER", "finance_payment_orders",
                auditFilters,
                List.of("支付单号", "归属门店", "业务类型", "业务单据ID", "支付渠道", "金额(元)",
                        "状态", "回单备注", "确认人ID", "确认时间", "支付成功时间", "创建时间"),
                (PaymentOrder order) -> List.of(
                        FinanceQuerySupport.text(order.getPayOrderNo()),
                        order.getStoreId() == null ? "" : order.getStoreId(),
                        FinanceQuerySupport.text(order.getBizType()),
                        order.getBizId() == null ? "" : order.getBizId(),
                        FinanceQuerySupport.text(order.getPayChannel()),
                        FinanceQuerySupport.cents(order.getAmountCents()),
                        FinanceQuerySupport.text(order.getStatus()),
                        FinanceQuerySupport.text(order.getVoucherNote()),
                        order.getConfirmedBy() == null ? "" : order.getConfirmedBy(),
                        FinanceQuerySupport.dateTime(order.getConfirmedAt()),
                        FinanceQuerySupport.dateTime(order.getPaidAt()),
                        FinanceQuerySupport.dateTime(order.getCreatedAt())),
                () -> countPaymentOrders(current, filter),
                (page, size) -> {
                    QueryWrapper<PaymentOrder> query = paymentOrderQuery(current, filter);
                    FinanceQuerySupport.applySort(query, filter.sortField(), filter.sortOrder(),
                            PAYMENT_ORDER_SORT_COLUMNS, "created_at", false, "id", false);
                    return paymentOrderMapper.selectList(query
                            .last("LIMIT " + size + " OFFSET " + (long) (page - 1) * size));
                });
    }

    public PageResult<PaymentTxn> pagePaymentTxns(PageRequest pageRequest, PaymentTxnQuery filter) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireFinanceRole(current);
        boolean withTotal = filter.withTotal() == null || filter.withTotal();
        long total = withTotal ? countPaymentTxns(current, filter) : 0L;
        List<PaymentTxn> items = List.of();
        if (!withTotal || (total > 0 && pageRequest.offset() < total)) {
            QueryWrapper<PaymentTxn> query = paymentTxnQuery(current, filter);
            FinanceQuerySupport.applySort(query, filter.sortField(), filter.sortOrder(),
                    PAYMENT_TXN_SORT_COLUMNS, "occurred_at", false, "id", false);
            items = paymentTxnMapper.selectList(query
                    .last("LIMIT " + pageRequest.size() + " OFFSET " + pageRequest.offset()));
        }
        Map<String, Object> summary = paymentTxnSummary(current, filter, withTotal ? total : null);
        return PageResult.of(items, total, pageRequest.page(), pageRequest.size(), summary);
    }

    public ResponseEntity<StreamingResponseBody> exportPaymentTxns(PaymentTxnQuery filter) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireFinanceRole(current);
        Map<String, Object> auditFilters = new LinkedHashMap<>();
        auditFilters.put("direction", filter.direction());
        auditFilters.put("payChannel", filter.payChannel());
        auditFilters.put("accountingPeriod", filter.accountingPeriod());
        auditFilters.put("keyword", filter.keyword());
        auditFilters.put("timeField", filter.timeField());
        auditFilters.put("startDate", filter.startDate());
        auditFilters.put("endDate", filter.endDate());
        return exportService.export("FINANCE", "FIN_PAYMENT_TXN", "finance_payment_txns",
                auditFilters,
                List.of("流水号", "归属门店", "方向", "支付渠道", "金额(元)", "账期",
                        "支付单ID", "应收单ID", "应付单ID", "操作人ID", "发生时间", "创建时间"),
                (PaymentTxn txn) -> List.of(
                        FinanceQuerySupport.text(txn.getTxnNo()),
                        txn.getStoreId() == null ? "" : txn.getStoreId(),
                        FinanceQuerySupport.text(txn.getDirection()),
                        FinanceQuerySupport.text(txn.getPayChannel()),
                        FinanceQuerySupport.cents(txn.getAmountCents()),
                        FinanceQuerySupport.text(txn.getAccountingPeriod()),
                        txn.getPayOrderId() == null ? "" : txn.getPayOrderId(),
                        txn.getArId() == null ? "" : txn.getArId(),
                        txn.getPayableId() == null ? "" : txn.getPayableId(),
                        txn.getOperatorId() == null ? "" : txn.getOperatorId(),
                        FinanceQuerySupport.dateTime(txn.getOccurredAt()),
                        FinanceQuerySupport.dateTime(txn.getCreatedAt())),
                () -> countPaymentTxns(current, filter),
                (page, size) -> {
                    QueryWrapper<PaymentTxn> query = paymentTxnQuery(current, filter);
                    FinanceQuerySupport.applySort(query, filter.sortField(), filter.sortOrder(),
                            PAYMENT_TXN_SORT_COLUMNS, "occurred_at", false, "id", false);
                    return paymentTxnMapper.selectList(query
                            .last("LIMIT " + size + " OFFSET " + (long) (page - 1) * size));
                });
    }

    private long countPaymentOrders(TenantContext.CurrentUser current, PaymentOrderQuery filter) {
        Long count = paymentOrderMapper.selectCount(paymentOrderQuery(current, filter));
        return count == null ? 0L : count;
    }

    private Map<String, Object> paymentOrderSummary(TenantContext.CurrentUser current,
                                                    PaymentOrderQuery filter, Long total) {
        QueryWrapper<PaymentOrder> query = paymentOrderBaseQuery(current, filter)
                .select("COALESCE(SUM(amount_cents), 0) AS total_amount_cents");
        List<Map<String, Object>> rows = paymentOrderMapper.selectMaps(query);
        Map<String, Object> row = rows.isEmpty() ? Map.of() : rows.getFirst();
        return FinanceQuerySupport.summary(total,
                "totalAmountCents", FinanceQuerySupport.longValue(row, "total_amount_cents"));
    }

    private QueryWrapper<PaymentOrder> paymentOrderQuery(TenantContext.CurrentUser current,
                                                         PaymentOrderQuery filter) {
        return paymentOrderBaseQuery(current, filter);
    }

    private QueryWrapper<PaymentOrder> paymentOrderBaseQuery(TenantContext.CurrentUser current,
                                                             PaymentOrderQuery filter) {
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve(filter.timeField(), filter.startDate(), filter.endDate(),
                        PAYMENT_ORDER_TIME_FIELDS);
        QueryWrapper<PaymentOrder> query = new QueryWrapper<>();
        FinanceQuerySupport.applyTenantAndStoreScope(query, current);
        FinanceQuerySupport.applyStatus(query, filter.status(), PAYMENT_ORDER_STATUSES);
        String payChannel = FinanceQuerySupport.upperToNull(filter.payChannel());
        if (payChannel != null) {
            query.eq("pay_channel", payChannel);
        }
        String keyword = FinanceQuerySupport.trimToNull(filter.keyword());
        if (keyword != null) {
            query.and(w -> w.like("pay_order_no", keyword).or().like("voucher_note", keyword));
        }
        DocumentTimeQuery.Range range = resolved.range();
        if (range.hasBound()) {
            switch (resolved.timeField()) {
                case "paidAt" -> FinanceQuerySupport.applyDateTimeRange(query, resolved, "paid_at");
                case "confirmedAt" ->
                        FinanceQuerySupport.applyDateTimeRange(query, resolved, "confirmed_at");
                default -> FinanceQuerySupport.applyDateTimeRange(query, resolved, "created_at");
            }
        }
        return query;
    }

    private long countPaymentTxns(TenantContext.CurrentUser current, PaymentTxnQuery filter) {
        Long count = paymentTxnMapper.selectCount(paymentTxnQuery(current, filter));
        return count == null ? 0L : count;
    }

    private Map<String, Object> paymentTxnSummary(TenantContext.CurrentUser current,
                                                  PaymentTxnQuery filter, Long total) {
        QueryWrapper<PaymentTxn> query = paymentTxnBaseQuery(current, filter)
                .select("COALESCE(SUM(CASE WHEN direction = 'IN' THEN amount_cents ELSE 0 END), 0) AS total_in_cents",
                        "COALESCE(SUM(CASE WHEN direction = 'OUT' THEN amount_cents ELSE 0 END), 0) AS total_out_cents");
        List<Map<String, Object>> rows = paymentTxnMapper.selectMaps(query);
        Map<String, Object> row = rows.isEmpty() ? Map.of() : rows.getFirst();
        return FinanceQuerySupport.summary(total,
                "totalInCents", FinanceQuerySupport.longValue(row, "total_in_cents"),
                "totalOutCents", FinanceQuerySupport.longValue(row, "total_out_cents"));
    }

    private QueryWrapper<PaymentTxn> paymentTxnQuery(TenantContext.CurrentUser current,
                                                     PaymentTxnQuery filter) {
        return paymentTxnBaseQuery(current, filter);
    }

    private QueryWrapper<PaymentTxn> paymentTxnBaseQuery(TenantContext.CurrentUser current,
                                                         PaymentTxnQuery filter) {
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve(filter.timeField(), filter.startDate(), filter.endDate(),
                        PAYMENT_TXN_TIME_FIELDS, "occurredAt");
        QueryWrapper<PaymentTxn> query = new QueryWrapper<>();
        FinanceQuerySupport.applyTenantAndStoreScope(query, current);
        String direction = FinanceQuerySupport.upperToNull(filter.direction());
        if (direction != null) {
            if (!TXN_DIRECTIONS.contains(direction)) {
                throw BizException.badRequest("Invalid direction: " + direction);
            }
            query.eq("direction", direction);
        }
        String payChannel = FinanceQuerySupport.upperToNull(filter.payChannel());
        if (payChannel != null) {
            query.eq("pay_channel", payChannel);
        }
        String accountingPeriod = FinanceQuerySupport.trimToNull(filter.accountingPeriod());
        if (accountingPeriod != null) {
            query.eq("accounting_period", accountingPeriod);
        }
        String keyword = FinanceQuerySupport.trimToNull(filter.keyword());
        if (keyword != null) {
            Long numericId = FinanceQuerySupport.parseNumericId(keyword);
            query.and(w -> {
                w.like("txn_no", keyword);
                if (numericId != null) {
                    w.or().eq("pay_order_id", numericId);
                }
            });
        }
        DocumentTimeQuery.Range range = resolved.range();
        if (range.hasBound()) {
            if ("createdAt".equals(resolved.timeField())) {
                FinanceQuerySupport.applyDateTimeRange(query, resolved, "created_at");
            } else {
                FinanceQuerySupport.applyDateTimeRange(query, resolved, "occurred_at");
            }
        }
        return query;
    }

    @Transactional
    public PaymentOrder createTransfer(CreateTransferRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "SALES_CONSULTANT", "SERVICE_ADVISOR")) {
            throw BizException.forbidden("Current role cannot create a transfer payment");
        }
        Money.requirePositive(request.amountCents(), "amountCents");
        Receivable ar = receivableFacade.requireForStore(
                current.tenantId(), current.currentStoreId(), request.arId());
        long outstanding = ar.getReceivableCents() - ar.getReceivedCents();
        if (request.amountCents() > outstanding) {
            throw BizException.badRequest("Transfer amount exceeds outstanding receivable");
        }

        PaymentOrder pay = new PaymentOrder();
        pay.setId(IdWorker.getId());
        pay.setStoreId(current.currentStoreId());
        pay.setPayOrderNo("PAY-" + IdWorker.getId());
        pay.setArId(ar.getId());
        pay.setBizType(ar.getBizType());
        pay.setBizId(ar.getBizId());
        pay.setPayChannel("BANK_TRANSFER");
        pay.setAmountCents(request.amountCents());
        pay.setStatus("PENDING_CASHIER_CONFIRM");
        pay.setVoucherNote(request.voucherNote());
        LocalDateTime now = LocalDateTime.now();
        pay.setExpiresAt(now.plusHours(24));
        pay.setCreatedAt(now);
        paymentOrderMapper.insert(pay);

        auditService.record("WRITE", "TRANSFER_PAYMENT_CREATED", "PAYMENT_ORDER", pay.getId(),
                pay.getPayOrderNo(), null,
                "Transfer submitted, waiting for cashier confirmation", "SUCCESS");
        return pay;
    }

    @Transactional
    @PeriodGuard
    public PaymentOrder confirm(long paymentOrderId) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireFinanceRole(current);
        PaymentOrder pay = paymentOrderMapper.selectById(paymentOrderId);
        if (pay == null || !pay.getStoreId().equals(current.currentStoreId())
                || !pay.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Payment order is not in the current store");
        }
        int confirmed = paymentOrderMapper.confirmPending(
                current.tenantId(), current.currentStoreId(), pay.getId(),
                current.userId(), LocalDateTime.now());
        if (confirmed == 0) {
            throw BizException.conflict("Payment order is not waiting for cashier confirmation");
        }
        pay.setStatus("SUCCESS");
        pay.setConfirmedBy(current.userId());
        pay.setConfirmedAt(LocalDateTime.now());
        pay.setPaidAt(pay.getConfirmedAt());

        Receivable ar = receivableFacade.requireForStore(
                current.tenantId(), current.currentStoreId(), pay.getArId());
        if (ar.getReceivedCents() + pay.getAmountCents() > ar.getReceivableCents()) {
            throw BizException.badRequest("Confirmed amount exceeds receivable");
        }
        int applied = receivableMapper.applyPayment(
                current.tenantId(), current.currentStoreId(), ar.getId(), pay.getAmountCents());
        if (applied == 0) {
            throw BizException.conflict("Receivable was changed by another confirmation; retry");
        }

        PaymentTxn txn = new PaymentTxn();
        txn.setId(IdWorker.getId());
        txn.setStoreId(current.currentStoreId());
        txn.setTxnNo("TXN-" + IdWorker.getId());
        txn.setDirection("IN");
        txn.setPayChannel(pay.getPayChannel());
        txn.setPayOrderId(pay.getId());
        txn.setArId(ar.getId());
        txn.setAmountCents(pay.getAmountCents());
        txn.setOperatorId(current.userId());
        txn.setOccurredAt(LocalDateTime.now());
        txn.setAccountingPeriod(YearMonth.now().toString());
        paymentTxnMapper.insert(txn);

        eventPublisher.publishEvent(new ReceivablePaidEvent(
                current.tenantId(), current.currentStoreId(), ar.getBizType(), ar.getBizId()));
        eventPublisher.publishEvent(new AnalyticsRecalcRequestedEvent(
                current.tenantId(), current.currentStoreId(), YearMonth.now().toString(), null));

        auditService.record("WRITE", "CASHIER_CONFIRMED_PAYMENT", "PAYMENT_ORDER", pay.getId(),
                pay.getPayOrderNo(), null, "Cashier confirmed bank transfer", "SUCCESS");
        return pay;
    }

    @Transactional
    public PaymentOrder reject(long paymentOrderId, String reason) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireFinanceRole(current);
        if (reason == null || reason.isBlank()) {
            throw BizException.badRequest("Reject reason is required");
        }
        PaymentOrder pay = paymentOrderMapper.selectById(paymentOrderId);
        if (pay == null || !pay.getStoreId().equals(current.currentStoreId())
                || !pay.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Payment order is not in the current store");
        }
        int rejected = paymentOrderMapper.rejectPending(current.tenantId(), current.currentStoreId(),
                pay.getId(), current.userId(), LocalDateTime.now(), reason.trim());
        if (rejected == 0) {
            throw BizException.conflict("Payment order is not waiting for cashier confirmation");
        }
        pay.setStatus("REJECTED");
        pay.setVoucherNote(pay.getVoucherNote() == null ? "REJECTED: " + reason.trim()
                : pay.getVoucherNote() + " | REJECTED: " + reason.trim());
        pay.setConfirmedBy(current.userId());
        pay.setConfirmedAt(LocalDateTime.now());
        auditService.record("WRITE", "CASHIER_REJECTED_PAYMENT", "PAYMENT_ORDER", pay.getId(),
                pay.getPayOrderNo(), null, "Cashier rejected bank transfer: " + reason.trim(), "SUCCESS");
        return pay;
    }

    private void requireFinanceRole(TenantContext.CurrentUser current) {
        if (!current.hasAnyRole("GROUP_ADMIN", "STORE_FINANCE")) {
            throw BizException.forbidden("Current role cannot review cashier payments");
        }
    }
}
