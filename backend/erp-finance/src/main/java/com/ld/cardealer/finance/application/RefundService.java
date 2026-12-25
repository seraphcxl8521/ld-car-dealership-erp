package com.ld.cardealer.finance.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.approval.api.ApprovalCompletedEvent;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.DocumentTimeQuery;
import com.ld.cardealer.common.Money;
import com.ld.cardealer.finance.api.RefundApprovedEvent;
import com.ld.cardealer.finance.domain.PaymentOrder;
import com.ld.cardealer.finance.domain.PaymentTxn;
import com.ld.cardealer.finance.domain.Receivable;
import com.ld.cardealer.finance.domain.RefundOrder;
import com.ld.cardealer.finance.infrastructure.PaymentOrderMapper;
import com.ld.cardealer.finance.infrastructure.PaymentTxnMapper;
import com.ld.cardealer.finance.infrastructure.ReceivableMapper;
import com.ld.cardealer.finance.infrastructure.RefundOrderMapper;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.event.AnalyticsRecalcRequestedEvent;
import com.ld.cardealer.infra.period.PeriodGuard;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

@Service
public class RefundService {

    public static final java.util.Map<String, DocumentTimeQuery.Field> TIME_FIELDS = java.util.Map.of(
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME),
            "refundedAt", new DocumentTimeQuery.Field("refundedAt", "refunded_at", DocumentTimeQuery.Kind.DATETIME));

    private final RefundOrderMapper refundOrderMapper;
    private final ReceivableMapper receivableMapper;
    private final PaymentOrderMapper paymentOrderMapper;
    private final PaymentTxnMapper paymentTxnMapper;
    private final AuditService auditService;
    private final ApplicationEventPublisher eventPublisher;

    public RefundService(RefundOrderMapper refundOrderMapper, ReceivableMapper receivableMapper,
                         PaymentOrderMapper paymentOrderMapper, PaymentTxnMapper paymentTxnMapper,
                         AuditService auditService, ApplicationEventPublisher eventPublisher) {
        this.refundOrderMapper = refundOrderMapper;
        this.receivableMapper = receivableMapper;
        this.paymentOrderMapper = paymentOrderMapper;
        this.paymentTxnMapper = paymentTxnMapper;
        this.auditService = auditService;
        this.eventPublisher = eventPublisher;
    }

    public List<RefundOrder> list() {
        return list(null, null, null);
    }

    public List<RefundOrder> list(String timeField, String startDate, String endDate) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireFinanceRole(current, "Current role cannot view refund orders");
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve(timeField, startDate, endDate, TIME_FIELDS);
        LambdaQueryWrapper<RefundOrder> query = new LambdaQueryWrapper<RefundOrder>()
                .eq(RefundOrder::getTenantId, current.tenantId())
                .orderByDesc(RefundOrder::getCreatedAt)
                .orderByDesc(RefundOrder::getId);
        if (!current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE")) {
            query.eq(RefundOrder::getStoreId, current.currentStoreId());
        }
        DocumentTimeQuery.Range range = resolved.range();
        if (range.hasBound()) {
            if ("refundedAt".equals(resolved.timeField())) {
                query.ge(RefundOrder::getRefundedAt, range.startInclusive())
                        .lt(RefundOrder::getRefundedAt, range.endExclusive());
            } else {
                query.ge(RefundOrder::getCreatedAt, range.startInclusive())
                        .lt(RefundOrder::getCreatedAt, range.endExclusive());
            }
        }
        return refundOrderMapper.selectList(query);
    }

    public RefundOrder findById(long id) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireFinanceRole(current, "Current role cannot view refund orders");
        RefundOrder refund = refundOrderMapper.selectById(id);
        if (refund == null || !refund.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Refund order not found");
        }
        if (!current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE")
                && !refund.getStoreId().equals(current.currentStoreId())) {
            throw BizException.notFound("Refund order is not in the current store");
        }
        return refund;
    }

    public long createApprovedRefund(long tenantId, long storeId, String bizType, long bizId,
                                     long refundCents, long penaltyCents, String reason,
                                     String payChannel) {
        if (refundCents <= 0) {
            throw BizException.badRequest("refundCents must be positive");
        }
        if (penaltyCents < 0) {
            throw BizException.badRequest("penaltyCents cannot be negative");
        }
        Long existing = refundOrderMapper.selectCount(new LambdaQueryWrapper<RefundOrder>()
                .eq(RefundOrder::getTenantId, tenantId)
                .eq(RefundOrder::getBizType, bizType)
                .eq(RefundOrder::getBizId, bizId)
                .in(RefundOrder::getStatus, List.of("APPROVED", "PROCESSING", "SUCCESS")));
        if (existing != null && existing > 0) {
            RefundOrder duplicate = refundOrderMapper.selectOne(new LambdaQueryWrapper<RefundOrder>()
                    .eq(RefundOrder::getTenantId, tenantId)
                    .eq(RefundOrder::getBizType, bizType)
                    .eq(RefundOrder::getBizId, bizId)
                    .in(RefundOrder::getStatus, List.of("APPROVED", "PROCESSING", "SUCCESS"))
                    .last("LIMIT 1"));
            return duplicate.getId();
        }
        List<Receivable> receivables = receivableMapper.selectList(new LambdaQueryWrapper<Receivable>()
                .eq(Receivable::getTenantId, tenantId)
                .eq(Receivable::getStoreId, storeId)
                .eq(Receivable::getBizType, bizType)
                .eq(Receivable::getBizId, bizId)
                .orderByAsc(Receivable::getId));
        if (receivables.isEmpty()) {
            throw BizException.notFound("Receivable not found for refund");
        }
        Receivable ar = receivables.getFirst();
        PaymentOrder origPay = paymentOrderMapper.selectOne(new LambdaQueryWrapper<PaymentOrder>()
                .eq(PaymentOrder::getTenantId, tenantId)
                .eq(PaymentOrder::getStoreId, storeId)
                .eq(PaymentOrder::getArId, ar.getId())
                .eq(PaymentOrder::getStatus, "SUCCESS")
                .orderByDesc(PaymentOrder::getConfirmedAt)
                .last("LIMIT 1"));
        long origPayOrderId = origPay == null ? 0L : origPay.getId();
        LocalDateTime now = LocalDateTime.now();
        RefundOrder refund = new RefundOrder();
        long id = IdWorker.getId();
        refund.setId(id);
        refund.setTenantId(tenantId);
        refund.setStoreId(storeId);
        refund.setRefundNo("RF-" + id);
        refund.setBizType(bizType);
        refund.setBizId(bizId);
        refund.setArId(ar.getId());
        refund.setOrigPayOrderId(origPayOrderId);
        refund.setRefundCents(refundCents);
        refund.setPenaltyCents(penaltyCents);
        refund.setReason(reason);
        refund.setPayChannel(payChannel == null || payChannel.isBlank() ? "BANK_TRANSFER" : payChannel);
        refund.setStatus("APPROVED");
        refund.setApprovedAt(now);
        TenantContext.CurrentUser current = TenantContext.peek();
        refund.setCreatedBy(current == null ? 0L : current.userId());
        refund.setAccountingPeriod(YearMonth.now().toString());
        refund.setCreatedAt(now);
        refund.setUpdatedAt(now);
        refundOrderMapper.insert(refund);
        return id;
    }

    public long createPendingSalesRefund(long tenantId, long storeId, long orderId,
                                         long refundCents, long penaltyCents, String reason,
                                         long approvalInstanceId) {
        if (refundCents < 0) {
            throw BizException.badRequest("refundCents cannot be negative");
        }
        if (penaltyCents < 0) {
            throw BizException.badRequest("penaltyCents cannot be negative");
        }
        List<Receivable> receivables = receivableMapper.selectList(new LambdaQueryWrapper<Receivable>()
                .eq(Receivable::getTenantId, tenantId)
                .eq(Receivable::getStoreId, storeId)
                .eq(Receivable::getBizType, "VEHICLE_SALES")
                .eq(Receivable::getBizId, orderId)
                .orderByAsc(Receivable::getId));
        if (receivables.isEmpty()) {
            throw BizException.notFound("Receivable not found for sales order");
        }
        Receivable ar = receivables.getFirst();
        LocalDateTime now = LocalDateTime.now();
        RefundOrder refund = new RefundOrder();
        long id = IdWorker.getId();
        refund.setId(id);
        refund.setTenantId(tenantId);
        refund.setStoreId(storeId);
        refund.setRefundNo("RF-" + id);
        refund.setBizType("VEHICLE_SALES");
        refund.setBizId(orderId);
        refund.setArId(ar.getId());
        refund.setOrigPayOrderId(0L);
        refund.setApprovalInstanceId(approvalInstanceId);
        refund.setRefundCents(refundCents);
        refund.setPenaltyCents(penaltyCents);
        refund.setReason(reason);
        refund.setPayChannel("BANK_TRANSFER");
        refund.setStatus("PENDING_APPROVAL");
        TenantContext.CurrentUser current = TenantContext.peek();
        refund.setCreatedBy(current == null ? 0L : current.userId());
        refund.setAccountingPeriod(YearMonth.now().toString());
        refund.setCreatedAt(now);
        refund.setUpdatedAt(now);
        refundOrderMapper.insert(refund);
        return id;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onApprovalCompleted(ApprovalCompletedEvent event) {
        if (!"SALES_REFUND".equals(event.bizType()) || !event.approved()) {
            return;
        }
        TenantContext.CurrentUser previous = TenantContext.peek();
        TenantContext.set(new TenantContext.CurrentUser(event.tenantId(), 0L, "SYSTEM",
                event.storeId(), List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
        try {
            RefundOrder refund = refundOrderMapper.selectOne(new LambdaQueryWrapper<RefundOrder>()
                    .eq(RefundOrder::getTenantId, event.tenantId())
                    .eq(RefundOrder::getBizType, "VEHICLE_SALES")
                    .eq(RefundOrder::getBizId, event.bizId())
                    .eq(RefundOrder::getStatus, "PENDING_APPROVAL")
                    .last("LIMIT 1"));
            if (refund == null) {
                return;
            }
            refund.setStatus("APPROVED");
            refund.setApprovedAt(LocalDateTime.now());
            refund.setUpdatedAt(LocalDateTime.now());
            refundOrderMapper.updateById(refund);
            auditService.record("APPROVAL", "SALES_REFUND_APPROVED", "REFUND_ORDER", refund.getId(),
                    refund.getRefundNo(), null,
                    "Sales refund approved via instance " + event.instanceId(), "SUCCESS");
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }

    @Transactional
    @PeriodGuard
    public RefundOrder disburse(long refundId, String extRefundNo) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireFinanceRole(current, "Current role cannot disburse refunds");
        RefundOrder refund = refundOrderMapper.selectById(refundId);
        if (refund == null || !refund.getTenantId().equals(current.tenantId())
                || !refund.getStoreId().equals(current.currentStoreId())) {
            throw BizException.notFound("Refund order is not in the current store");
        }
        if (!"APPROVED".equals(refund.getStatus())) {
            throw BizException.conflict("Refund order must be APPROVED before disbursement");
        }
        if (refund.getRefundCents() == null || refund.getRefundCents() < 0) {
            throw BizException.badRequest("refundCents cannot be negative");
        }
        long openRefund = refundOrderMapper.selectList(new LambdaQueryWrapper<RefundOrder>()
                        .eq(RefundOrder::getTenantId, current.tenantId())
                        .eq(RefundOrder::getStoreId, refund.getStoreId())
                        .eq(RefundOrder::getBizType, refund.getBizType())
                        .eq(RefundOrder::getBizId, refund.getBizId())
                        .in(RefundOrder::getStatus, List.of("APPROVED", "PROCESSING")))
                .stream().mapToLong(RefundOrder::getRefundCents).sum();
        long totalReceived = receivableMapper.selectList(new LambdaQueryWrapper<Receivable>()
                        .eq(Receivable::getTenantId, current.tenantId())
                        .eq(Receivable::getStoreId, refund.getStoreId())
                        .eq(Receivable::getBizType, refund.getBizType())
                        .eq(Receivable::getBizId, refund.getBizId()))
                .stream().mapToLong(Receivable::getReceivedCents).sum();
        if (openRefund > totalReceived) {
            throw BizException.conflict("Refund amount exceeds received amount");
        }
        LocalDateTime now = LocalDateTime.now();
        boolean zeroRefund = refund.getRefundCents() == 0;
        PaymentOrder paymentOrder = new PaymentOrder();
        paymentOrder.setId(IdWorker.getId());
        paymentOrder.setTenantId(current.tenantId());
        paymentOrder.setStoreId(refund.getStoreId());
        paymentOrder.setPayOrderNo(refund.getRefundNo());
        paymentOrder.setArId(refund.getArId());
        paymentOrder.setBizType(refund.getBizType());
        paymentOrder.setBizId(refund.getBizId());
        paymentOrder.setPayChannel(refund.getPayChannel());
        paymentOrder.setAmountCents(refund.getRefundCents());
        paymentOrder.setStatus("SUCCESS");
        paymentOrder.setVoucherNote("Refund disbursement");
        paymentOrder.setConfirmedBy(current.userId());
        paymentOrder.setConfirmedAt(now);
        paymentOrder.setCreatedAt(now);
        paymentOrderMapper.insert(paymentOrder);

        if (!zeroRefund) {
            PaymentTxn txn = new PaymentTxn();
            txn.setId(IdWorker.getId());
            txn.setTenantId(current.tenantId());
            txn.setStoreId(refund.getStoreId());
            txn.setTxnNo("TXN-" + IdWorker.getId());
            txn.setDirection("OUT");
            txn.setPayChannel(refund.getPayChannel());
            txn.setPayOrderId(paymentOrder.getId());
            txn.setArId(refund.getArId());
            txn.setAmountCents(refund.getRefundCents());
            txn.setOperatorId(current.userId());
            txn.setOccurredAt(now);
            txn.setAccountingPeriod(YearMonth.now().toString());
            paymentTxnMapper.insert(txn);
        }

        for (Receivable ar : receivableMapper.selectList(new LambdaQueryWrapper<Receivable>()
                .eq(Receivable::getTenantId, current.tenantId())
                .eq(Receivable::getStoreId, refund.getStoreId())
                .eq(Receivable::getBizType, refund.getBizType())
                .eq(Receivable::getBizId, refund.getBizId()))) {
            if (!"CLOSED".equals(ar.getStatus()) && !"REFUNDED".equals(ar.getStatus())) {
                ar.setStatus("REFUNDED");
                receivableMapper.updateById(ar);
            }
        }

        refund.setStatus("SUCCESS");
        refund.setExtRefundNo(extRefundNo);
        if (refund.getApprovedAt() == null) {
            refund.setApprovedAt(now);
        }
        refund.setRefundedAt(now);
        refund.setAccountingPeriod(YearMonth.now().toString());
        refund.setUpdatedAt(now);
        refundOrderMapper.updateById(refund);
        auditService.record("WRITE", "REFUND_DISBURSED", "REFUND_ORDER", refund.getId(),
                refund.getRefundNo(), null,
                "Refund disbursed " + refund.getRefundCents() + " cents", "SUCCESS");
        eventPublisher.publishEvent(new RefundApprovedEvent(
                current.tenantId(), refund.getStoreId(), refund.getBizType(), refund.getBizId(),
                refund.getId()));
        eventPublisher.publishEvent(new AnalyticsRecalcRequestedEvent(
                current.tenantId(), refund.getStoreId(), YearMonth.now().toString(), null));
        return refund;
    }

    @Transactional
    public void approveOrReject(long refundId, boolean approve, String reason) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireFinanceRole(current, "Current role cannot review refund orders");
        RefundOrder refund = refundOrderMapper.selectById(refundId);
        if (refund == null || !refund.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Refund order not found");
        }
        if (!"PENDING_APPROVAL".equals(refund.getStatus())) {
            throw BizException.conflict("Refund order is not waiting for review");
        }
        if (refund.getApprovalInstanceId() != null) {
            throw BizException.conflict("This refund requires approval workflow");
        }
        refund.setStatus(approve ? "APPROVED" : "REJECTED");
        if (approve) {
            refund.setApprovedAt(LocalDateTime.now());
        }
        if (!approve && reason != null && !reason.isBlank()) {
            refund.setReason((refund.getReason() == null ? "" : refund.getReason()) + " | REJECTED: " + reason);
        }
        refund.setUpdatedAt(LocalDateTime.now());
        refundOrderMapper.updateById(refund);
        auditService.record("WRITE", approve ? "REFUND_REVIEW_APPROVED" : "REFUND_REVIEW_REJECTED",
                "REFUND_ORDER", refund.getId(), refund.getRefundNo(), null,
                "Refund review " + (approve ? "approved" : "rejected"), "SUCCESS");
    }

    private void requireFinanceRole(TenantContext.CurrentUser current, String message) {
        if (!current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE", "STORE_FINANCE")) {
            throw BizException.forbidden(message);
        }
    }
}
