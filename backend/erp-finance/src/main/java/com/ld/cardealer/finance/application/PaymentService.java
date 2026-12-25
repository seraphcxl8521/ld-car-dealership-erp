package com.ld.cardealer.finance.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.DocumentTimeQuery;
import com.ld.cardealer.common.Money;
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
import com.ld.cardealer.infra.period.PeriodGuard;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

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

    public record CreateTransferRequest(long arId, long amountCents, String voucherNote) {
    }

    private final PaymentOrderMapper paymentOrderMapper;
    private final PaymentTxnMapper paymentTxnMapper;
    private final ReceivableMapper receivableMapper;
    private final ReceivableFacade receivableFacade;
    private final AuditService auditService;
    private final ApplicationEventPublisher eventPublisher;
    private final VehicleMarginFacade vehicleMarginFacade;

    public PaymentService(PaymentOrderMapper paymentOrderMapper, PaymentTxnMapper paymentTxnMapper,
                          ReceivableMapper receivableMapper, ReceivableFacade receivableFacade,
                          AuditService auditService, ApplicationEventPublisher eventPublisher,
                          VehicleMarginFacade vehicleMarginFacade) {
        this.paymentOrderMapper = paymentOrderMapper;
        this.paymentTxnMapper = paymentTxnMapper;
        this.receivableMapper = receivableMapper;
        this.receivableFacade = receivableFacade;
        this.auditService = auditService;
        this.eventPublisher = eventPublisher;
        this.vehicleMarginFacade = vehicleMarginFacade;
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

    public List<PaymentOrder> listPaymentOrders(String timeField, String startDate, String endDate) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireFinanceRole(current);
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve(timeField, startDate, endDate, PAYMENT_ORDER_TIME_FIELDS);
        LambdaQueryWrapper<PaymentOrder> query = new LambdaQueryWrapper<PaymentOrder>()
                .eq(PaymentOrder::getTenantId, current.tenantId())
                .orderByDesc(PaymentOrder::getCreatedAt)
                .orderByDesc(PaymentOrder::getId);
        if (!current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE")) {
            query.eq(PaymentOrder::getStoreId, current.currentStoreId());
        }
        DocumentTimeQuery.Range range = resolved.range();
        if (range.hasBound()) {
            switch (resolved.timeField()) {
                case "paidAt" -> query.ge(PaymentOrder::getPaidAt, range.startInclusive())
                        .lt(PaymentOrder::getPaidAt, range.endExclusive());
                case "confirmedAt" -> query.ge(PaymentOrder::getConfirmedAt, range.startInclusive())
                        .lt(PaymentOrder::getConfirmedAt, range.endExclusive());
                default -> query.ge(PaymentOrder::getCreatedAt, range.startInclusive())
                        .lt(PaymentOrder::getCreatedAt, range.endExclusive());
            }
        }
        return paymentOrderMapper.selectList(query);
    }

    public List<PaymentTxn> listPaymentTxns(String timeField, String startDate, String endDate) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireFinanceRole(current);
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve(timeField, startDate, endDate, PAYMENT_TXN_TIME_FIELDS,
                        "occurredAt");
        LambdaQueryWrapper<PaymentTxn> query = new LambdaQueryWrapper<PaymentTxn>()
                .eq(PaymentTxn::getTenantId, current.tenantId())
                .orderByDesc(PaymentTxn::getOccurredAt)
                .orderByDesc(PaymentTxn::getId);
        if (!current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE")) {
            query.eq(PaymentTxn::getStoreId, current.currentStoreId());
        }
        DocumentTimeQuery.Range range = resolved.range();
        if (range.hasBound()) {
            if ("createdAt".equals(resolved.timeField())) {
                query.ge(PaymentTxn::getCreatedAt, range.startInclusive())
                        .lt(PaymentTxn::getCreatedAt, range.endExclusive());
            } else {
                query.ge(PaymentTxn::getOccurredAt, range.startInclusive())
                        .lt(PaymentTxn::getOccurredAt, range.endExclusive());
            }
        }
        return paymentTxnMapper.selectList(query);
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
