package com.ld.cardealer.finance.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.DocumentTimeQuery;
import com.ld.cardealer.common.Money;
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
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class PayableService {

    public static final java.util.Map<String, DocumentTimeQuery.Field> TIME_FIELDS = java.util.Map.of(
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME),
            "dueDate", new DocumentTimeQuery.Field("dueDate", "due_date", DocumentTimeQuery.Kind.DATE),
            "paidAt", new DocumentTimeQuery.Field("paidAt", "paid_at", DocumentTimeQuery.Kind.DATETIME));

    public record PayablePaymentRequest(long amountCents, String voucherNote, Long voucherFileId) {
    }

    private final PayableMapper payableMapper;
    private final PayableFacade payableFacade;
    private final PaymentOrderMapper paymentOrderMapper;
    private final PaymentTxnMapper paymentTxnMapper;
    private final FinanceQueryMapper queryMapper;
    private final AuditService auditService;
    private final FinancePeriodGuard financePeriodGuard;
    private final PayableReferenceResolver referenceResolver;

    public PayableService(PayableMapper payableMapper, PayableFacade payableFacade,
                          PaymentOrderMapper paymentOrderMapper, PaymentTxnMapper paymentTxnMapper,
                          FinanceQueryMapper queryMapper, AuditService auditService,
                          FinancePeriodGuard financePeriodGuard,
                          PayableReferenceResolver referenceResolver) {
        this.payableMapper = payableMapper;
        this.payableFacade = payableFacade;
        this.paymentOrderMapper = paymentOrderMapper;
        this.paymentTxnMapper = paymentTxnMapper;
        this.queryMapper = queryMapper;
        this.auditService = auditService;
        this.financePeriodGuard = financePeriodGuard;
        this.referenceResolver = referenceResolver;
    }

    public List<Map<String, Object>> list() {
        return list(null, null, null);
    }

    public List<Map<String, Object>> list(String timeField, String startDate, String endDate) {
        TenantContext.CurrentUser current = TenantContext.require();
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve(timeField, startDate, endDate, TIME_FIELDS);
        boolean groupFinance = current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE");
        LambdaQueryWrapper<Payable> query = new LambdaQueryWrapper<Payable>()
                .eq(Payable::getTenantId, current.tenantId())
                .orderByDesc(Payable::getCreatedAt)
                .orderByDesc(Payable::getId);
        if (!groupFinance) {
            query.eq(Payable::getStoreId, current.currentStoreId());
        }
        DocumentTimeQuery.Range range = resolved.range();
        if (range.hasBound()) {
            switch (resolved.timeField()) {
                case "dueDate" -> query.ge(Payable::getDueDate, range.dateStart())
                        .le(Payable::getDueDate, range.dateEnd());
                case "paidAt" -> query.ge(Payable::getPaidAt, range.startInclusive())
                        .lt(Payable::getPaidAt, range.endExclusive());
                default -> query.ge(Payable::getCreatedAt, range.startInclusive())
                        .lt(Payable::getCreatedAt, range.endExclusive());
            }
        }
        List<Payable> payables = payableMapper.selectList(query);
        return enrich(current.tenantId(), payables);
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
        List<Map<String, Object>> result = new ArrayList<>();
        for (Payable payable : payables) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", payable.getId());
            row.put("tenant_id", payable.getTenantId());
            row.put("store_id", payable.getStoreId());
            row.put("payable_no", payable.getPayableNo());
            row.put("supplier_id", payable.getSupplierId());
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
                row.put("supplier_name", ref.supplierName());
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
