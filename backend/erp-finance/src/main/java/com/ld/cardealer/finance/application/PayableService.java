package com.ld.cardealer.finance.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.DocumentTimeQuery;
import com.ld.cardealer.common.Money;
import com.ld.cardealer.common.PageRequest;
import com.ld.cardealer.common.PageResult;
import com.ld.cardealer.finance.api.PayableFacade;
import com.ld.cardealer.finance.api.PayableReferenceResolver;
import com.ld.cardealer.finance.domain.Payable;
import com.ld.cardealer.finance.domain.PaymentOrder;
import com.ld.cardealer.finance.domain.PaymentTxn;
import com.ld.cardealer.finance.infrastructure.PayableMapper;
import com.ld.cardealer.finance.infrastructure.PaymentOrderMapper;
import com.ld.cardealer.finance.infrastructure.PaymentTxnMapper;
import com.ld.cardealer.finance.infrastructure.FinanceQueryMapper;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.export.DocumentExportService;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.master.api.SupplierFacade;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class PayableService {

    public static final java.util.Map<String, DocumentTimeQuery.Field> TIME_FIELDS = java.util.Map.of(
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME),
            "dueDate", new DocumentTimeQuery.Field("dueDate", "due_date", DocumentTimeQuery.Kind.DATE),
            "paidAt", new DocumentTimeQuery.Field("paidAt", "paid_at", DocumentTimeQuery.Kind.DATETIME));

    private static final Set<String> STATUSES = Set.of("UNPAID", "PARTIAL_PAID", "PAID", "CLOSED");

    public record PayableQuery(String status, Long supplierId, Boolean overdueOnly, String keyword,
                               String timeField, String startDate, String endDate,
                               String sortField, String sortOrder, Boolean withTotal) {
        public PayableQuery(String status, Long supplierId, Boolean overdueOnly, String keyword,
                            String timeField, String startDate, String endDate) {
            this(status, supplierId, overdueOnly, keyword, timeField, startDate, endDate, null, null, null);
        }

        public PayableQuery(String status, Long supplierId, Boolean overdueOnly, String keyword,
                            String timeField, String startDate, String endDate,
                            String sortField, String sortOrder) {
            this(status, supplierId, overdueOnly, keyword, timeField, startDate, endDate,
                    sortField, sortOrder, null);
        }
    }

    private static final Map<String, String> SORT_COLUMNS = Map.of(
            "payable_no", "payable_no",
            "store_id", "store_id",
            "adjusted_amount_cents", "adjusted_amount_cents",
            "paid_amount_cents", "paid_amount_cents",
            "outstanding", "(adjusted_amount_cents - paid_amount_cents)",
            "status", "status");

    public record PayablePaymentRequest(long amountCents, String voucherNote, Long voucherFileId) {
    }

    private record PayableExportRow(Payable payable, PayableReferenceResolver.PayableReference ref) {
    }

    private final PayableMapper payableMapper;
    private final PayableFacade payableFacade;
    private final PaymentOrderMapper paymentOrderMapper;
    private final PaymentTxnMapper paymentTxnMapper;
    private final FinanceQueryMapper queryMapper;
    private final AuditService auditService;
    private final FinancePeriodGuard financePeriodGuard;
    private final PayableReferenceResolver referenceResolver;
    private final DocumentExportService exportService;
    private final SupplierFacade supplierFacade;

    public PayableService(PayableMapper payableMapper, PayableFacade payableFacade,
                          PaymentOrderMapper paymentOrderMapper, PaymentTxnMapper paymentTxnMapper,
                          FinanceQueryMapper queryMapper, AuditService auditService,
                          FinancePeriodGuard financePeriodGuard,
                          PayableReferenceResolver referenceResolver,
                          DocumentExportService exportService,
                          SupplierFacade supplierFacade) {
        this.payableMapper = payableMapper;
        this.payableFacade = payableFacade;
        this.paymentOrderMapper = paymentOrderMapper;
        this.paymentTxnMapper = paymentTxnMapper;
        this.queryMapper = queryMapper;
        this.auditService = auditService;
        this.financePeriodGuard = financePeriodGuard;
        this.referenceResolver = referenceResolver;
        this.exportService = exportService;
        this.supplierFacade = supplierFacade;
    }

    public PageResult<Map<String, Object>> page(PageRequest pageRequest, PayableQuery filter) {
        TenantContext.CurrentUser current = TenantContext.require();
        boolean withTotal = filter.withTotal() == null || filter.withTotal();
        long total = withTotal ? count(current, filter) : 0L;
        List<Map<String, Object>> items = List.of();
        if (!withTotal || (total > 0 && pageRequest.offset() < total)) {
            QueryWrapper<Payable> query = filterQuery(current, filter);
            FinanceQuerySupport.applySort(query, filter.sortField(), filter.sortOrder(),
                    SORT_COLUMNS, "created_at", false, "id", false);
            List<Payable> payables = payableMapper.selectList(query
                    .last("LIMIT " + pageRequest.size() + " OFFSET " + pageRequest.offset()));
            items = enrich(current.tenantId(), payables);
        }
        Map<String, Object> summary = summary(current, filter, withTotal ? total : null);
        return PageResult.of(items, total, pageRequest.page(), pageRequest.size(), summary);
    }

    public ResponseEntity<StreamingResponseBody> export(PayableQuery filter) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> auditFilters = new LinkedHashMap<>();
        auditFilters.put("status", filter.status());
        auditFilters.put("supplierId", filter.supplierId());
        auditFilters.put("overdueOnly", filter.overdueOnly());
        auditFilters.put("keyword", filter.keyword());
        auditFilters.put("timeField", filter.timeField());
        auditFilters.put("startDate", filter.startDate());
        auditFilters.put("endDate", filter.endDate());
        return exportService.export("FINANCE", "FIN_PAYABLE", "finance_payables", auditFilters,
                List.of("应付单号", "归属门店", "供应商", "业务类型", "业务单据ID", "采购单号",
                        "收货单号", "应付金额(元)", "已付金额(元)", "未付金额(元)", "状态",
                        "到期日", "付清时间", "创建时间"),
                (PayableExportRow row) -> {
                    Payable payable = row.payable();
                    PayableReferenceResolver.PayableReference ref = row.ref();
                    return List.of(
                            FinanceQuerySupport.text(payable.getPayableNo()),
                            payable.getStoreId() == null ? "" : payable.getStoreId(),
                            ref == null ? "" : FinanceQuerySupport.text(ref.supplierName()),
                            FinanceQuerySupport.text(payable.getBizType()),
                            payable.getBizId() == null ? "" : payable.getBizId(),
                            ref == null ? "" : FinanceQuerySupport.text(ref.poNo()),
                            ref == null ? "" : FinanceQuerySupport.text(ref.receiptNo()),
                            FinanceQuerySupport.cents(payable.getAdjustedAmountCents()),
                            FinanceQuerySupport.cents(payable.getPaidAmountCents()),
                            FinanceQuerySupport.cents(outstanding(payable)),
                            FinanceQuerySupport.text(payable.getStatus()),
                            FinanceQuerySupport.date(payable.getDueDate()),
                            FinanceQuerySupport.dateTime(payable.getPaidAt()),
                            FinanceQuerySupport.dateTime(payable.getCreatedAt()));
                },
                () -> count(current, filter),
                (page, size) -> {
                    QueryWrapper<Payable> query = filterQuery(current, filter);
                    FinanceQuerySupport.applySort(query, filter.sortField(), filter.sortOrder(),
                            SORT_COLUMNS, "created_at", false, "id", false);
                    List<Payable> payables = payableMapper.selectList(query
                            .last("LIMIT " + size + " OFFSET " + (long) (page - 1) * size));
                    Collection<Long> receiptIds = new ArrayList<>();
                    for (Payable payable : payables) {
                        if ("PART_PURCHASE_RECEIPT".equals(payable.getBizType())) {
                            receiptIds.add(payable.getBizId());
                        }
                    }
                    Map<Long, PayableReferenceResolver.PayableReference> refs =
                            referenceResolver.resolve(current.tenantId(), receiptIds);
                    List<PayableExportRow> rows = new ArrayList<>();
                    for (Payable payable : payables) {
                        PayableReferenceResolver.PayableReference ref =
                                "PART_PURCHASE_RECEIPT".equals(payable.getBizType())
                                        ? refs.get(payable.getBizId()) : null;
                        rows.add(new PayableExportRow(payable, ref));
                    }
                    return rows;
                });
    }

    private long count(TenantContext.CurrentUser current, PayableQuery filter) {
        Long count = payableMapper.selectCount(filterQuery(current, filter));
        return count == null ? 0L : count;
    }

    private Map<String, Object> summary(TenantContext.CurrentUser current, PayableQuery filter,
                                        Long total) {
        QueryWrapper<Payable> query = baseQuery(current, filter)
                .select("COALESCE(SUM(adjusted_amount_cents), 0) AS total_payable_cents",
                        "COALESCE(SUM(paid_amount_cents), 0) AS total_paid_cents",
                        "COALESCE(SUM(adjusted_amount_cents - paid_amount_cents), 0) AS total_outstanding_cents");
        List<Map<String, Object>> rows = payableMapper.selectMaps(query);
        Map<String, Object> row = rows.isEmpty() ? Map.of() : rows.getFirst();
        return FinanceQuerySupport.summary(total,
                "totalPayableCents", FinanceQuerySupport.longValue(row, "total_payable_cents"),
                "totalPaidCents", FinanceQuerySupport.longValue(row, "total_paid_cents"),
                "totalOutstandingCents", FinanceQuerySupport.longValue(row, "total_outstanding_cents"));
    }

    private QueryWrapper<Payable> filterQuery(TenantContext.CurrentUser current, PayableQuery filter) {
        return baseQuery(current, filter);
    }

    private QueryWrapper<Payable> baseQuery(TenantContext.CurrentUser current, PayableQuery filter) {
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve(filter.timeField(), filter.startDate(), filter.endDate(),
                        TIME_FIELDS);
        QueryWrapper<Payable> query = new QueryWrapper<>();
        FinanceQuerySupport.applyTenantAndStoreScope(query, current);
        FinanceQuerySupport.applyStatus(query, filter.status(), STATUSES);
        if (filter.supplierId() != null) {
            query.eq("supplier_id", filter.supplierId());
        }
        if (Boolean.TRUE.equals(filter.overdueOnly())) {
            query.apply("due_date < CURRENT_DATE")
                    .in("status", List.of("UNPAID", "PARTIAL_PAID"));
        }
        String keyword = FinanceQuerySupport.trimToNull(filter.keyword());
        if (keyword != null) {
            List<Long> supplierIds = matchingSupplierIds(keyword);
            Long numericId = FinanceQuerySupport.parseNumericId(keyword);
            query.and(w -> {
                w.like("payable_no", keyword);
                if (!supplierIds.isEmpty()) {
                    w.or().in("supplier_id", supplierIds);
                }
                if (numericId != null) {
                    w.or().eq("biz_id", numericId);
                }
            });
        }
        DocumentTimeQuery.Range range = resolved.range();
        if (range.hasBound()) {
            switch (resolved.timeField()) {
                case "dueDate" -> FinanceQuerySupport.applyDateRange(query, resolved, "due_date");
                case "paidAt" -> FinanceQuerySupport.applyDateTimeRange(query, resolved, "paid_at");
                default -> FinanceQuerySupport.applyDateTimeRange(query, resolved, "created_at");
            }
        }
        return query;
    }

    private List<Long> matchingSupplierIds(String keyword) {
        List<Long> ids = new ArrayList<>();
        String lower = keyword.toLowerCase(java.util.Locale.ROOT);
        for (com.ld.cardealer.master.domain.Supplier supplier : supplierFacade.list(null)) {
            String name = supplier.getSupplierName();
            if (name != null && name.toLowerCase(java.util.Locale.ROOT).contains(lower)) {
                ids.add(supplier.getId());
            }
        }
        return ids;
    }

    private static long outstanding(Payable payable) {
        long adjusted = payable.getAdjustedAmountCents() == null ? 0L : payable.getAdjustedAmountCents();
        long paid = payable.getPaidAmountCents() == null ? 0L : payable.getPaidAmountCents();
        return adjusted - paid;
    }

    public Map<String, Object> detail(long id) {
        TenantContext.CurrentUser current = TenantContext.require();
        boolean groupFinance = current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE");
        Payable payable = payableFacade.requireById(current.tenantId(), current.currentStoreId(), id, groupFinance);
        Map<String, Object> result = enrich(current.tenantId(), List.of(payable)).getFirst();
        result.put("payments", queryMapper.listPayablePaymentOrders(current.tenantId(), payable.getId()));
        return result;
    }

    @Transactional
    public Map<String, Object> recordPayment(long payableId, PayablePaymentRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE", "STORE_FINANCE")) {
            throw BizException.forbidden("Current role cannot record payable payments");
        }
        Money.requirePositive(request.amountCents(), "amountCents");
        boolean groupFinance = current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE");
        Payable payable = payableFacade.requireByIdForUpdate(current.tenantId(), current.currentStoreId(),
                payableId, groupFinance);
        if (!"UNPAID".equals(payable.getStatus()) && !"PARTIAL_PAID".equals(payable.getStatus())) {
            throw BizException.conflict("Payable is not open for payment");
        }
        financePeriodGuard.requireOpen(payable.getStoreId(), YearMonth.now().toString());
        long outstanding = payable.getAdjustedAmountCents() - payable.getPaidAmountCents();
        if (request.amountCents() > outstanding) {
            throw BizException.badRequest("Payment amount exceeds outstanding payable");
        }
        int applied = payableMapper.applyPayment(current.tenantId(), payable.getStoreId(),
                payable.getId(), request.amountCents());
        if (applied == 0) {
            throw BizException.conflict("Payable was changed by another payment; retry");
        }
        LocalDateTime now = LocalDateTime.now();
        PaymentOrder order = new PaymentOrder();
        order.setId(IdWorker.getId());
        order.setTenantId(current.tenantId());
        order.setStoreId(payable.getStoreId());
        order.setPayOrderNo("PAY-" + IdWorker.getId());
        order.setArId(null);
        order.setPayableId(payable.getId());
        order.setBizType(payable.getBizType());
        order.setBizId(payable.getBizId());
        order.setPayChannel("BANK_TRANSFER");
        order.setAmountCents(request.amountCents());
        order.setStatus("SUCCESS");
        order.setVoucherNote(request.voucherNote());
        order.setVoucherFileId(request.voucherFileId());
        order.setConfirmedBy(current.userId());
        order.setConfirmedAt(now);
        order.setPaidAt(now);
        order.setCreatedAt(now);
        paymentOrderMapper.insert(order);

        PaymentTxn txn = new PaymentTxn();
        txn.setId(IdWorker.getId());
        txn.setTenantId(current.tenantId());
        txn.setStoreId(payable.getStoreId());
        txn.setTxnNo("TXN-" + IdWorker.getId());
        txn.setDirection("OUT");
        txn.setPayChannel("BANK_TRANSFER");
        txn.setPayOrderId(order.getId());
        txn.setArId(null);
        txn.setPayableId(payable.getId());
        txn.setAmountCents(request.amountCents());
        txn.setOperatorId(current.userId());
        txn.setOccurredAt(now);
        txn.setAccountingPeriod(YearMonth.now().toString());
        paymentTxnMapper.insert(txn);

        auditService.record("WRITE", "PAYABLE_PAYMENT_RECORDED", "PAYABLE", payable.getId(),
                payable.getPayableNo(), null,
                "Payable payment " + request.amountCents() + " cents", "SUCCESS");
        return detail(payable.getId());
    }

    private List<Map<String, Object>> enrich(long tenantId, List<Payable> payables) {
        Collection<Long> receiptIds = new ArrayList<>();
        for (Payable payable : payables) {
            if ("PART_PURCHASE_RECEIPT".equals(payable.getBizType())) {
                receiptIds.add(payable.getBizId());
            }
        }
        Map<Long, PayableReferenceResolver.PayableReference> refs =
                referenceResolver.resolve(tenantId, receiptIds);
        Map<Long, String> supplierNames = new LinkedHashMap<>();
        for (com.ld.cardealer.master.domain.Supplier supplier : supplierFacade.list(null)) {
            supplierNames.put(supplier.getId(), supplier.getSupplierName());
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Payable payable : payables) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", payable.getId());
            row.put("tenant_id", payable.getTenantId());
            row.put("store_id", payable.getStoreId());
            row.put("payable_no", payable.getPayableNo());
            row.put("supplier_id", payable.getSupplierId());
            row.put("supplier_name", supplierNames.get(payable.getSupplierId()));
            row.put("biz_type", payable.getBizType());
            row.put("biz_id", payable.getBizId());
            row.put("original_amount_cents", payable.getOriginalAmountCents());
            row.put("adjusted_amount_cents", payable.getAdjustedAmountCents());
            row.put("paid_amount_cents", payable.getPaidAmountCents());
            row.put("status", payable.getStatus());
            row.put("created_at", payable.getCreatedAt());
            row.put("updated_at", payable.getUpdatedAt());
            PayableReferenceResolver.PayableReference ref = refs.get(payable.getBizId());
            if (ref != null) {
                if (ref.supplierName() != null) {
                    row.put("supplier_name", ref.supplierName());
                }
                row.put("receipt_no", ref.receiptNo());
                row.put("po_id", ref.poId());
                row.put("po_no", ref.poNo());
                row.put("purchase_scope", ref.purchaseScope());
                row.put("target_store_id", ref.targetStoreId());
                row.put("received_at", ref.receivedAt());
            }
            result.add(row);
        }
        return result;
    }
}
