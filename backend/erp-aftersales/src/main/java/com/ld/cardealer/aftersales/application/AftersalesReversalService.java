package com.ld.cardealer.aftersales.application;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.approval.api.ApprovalCompletedEvent;
import com.ld.cardealer.approval.api.ApprovalFacade;
import com.ld.cardealer.aftersales.domain.AftWorkOrder;
import com.ld.cardealer.aftersales.domain.AftWorkOrderLabor;
import com.ld.cardealer.aftersales.domain.AftWorkOrderPart;
import com.ld.cardealer.aftersales.infrastructure.AftWorkOrderLaborMapper;
import com.ld.cardealer.aftersales.infrastructure.AftWorkOrderMapper;
import com.ld.cardealer.aftersales.infrastructure.AftWorkOrderPartMapper;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.Money;
import com.ld.cardealer.finance.api.ReceivableFacade;
import com.ld.cardealer.finance.api.RefundFacade;
import com.ld.cardealer.finance.domain.Receivable;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.period.PeriodGuard;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class AftersalesReversalService {

    public record CreateReversalRequest(long newDiscountCents, String reason) {
    }

    public record ReversalView(Map<String, Object> reversal, Map<String, Object> approval) {
    }

    private final JdbcTemplate jdbcTemplate;
    private final AftWorkOrderMapper workOrderMapper;
    private final AftWorkOrderLaborMapper laborMapper;
    private final AftWorkOrderPartMapper partMapper;
    private final ReceivableFacade receivableFacade;
    private final ApprovalFacade approvalFacade;
    private final AuditService auditService;
    private final ApplicationEventPublisher eventPublisher;
    private final RefundFacade refundFacade;

    public AftersalesReversalService(JdbcTemplate jdbcTemplate, AftWorkOrderMapper workOrderMapper,
                                     AftWorkOrderLaborMapper laborMapper,
                                     AftWorkOrderPartMapper partMapper,
                                     ReceivableFacade receivableFacade, ApprovalFacade approvalFacade,
                                     AuditService auditService,
                                     ApplicationEventPublisher eventPublisher,
                                     RefundFacade refundFacade) {
        this.jdbcTemplate = jdbcTemplate;
        this.workOrderMapper = workOrderMapper;
        this.laborMapper = laborMapper;
        this.partMapper = partMapper;
        this.receivableFacade = receivableFacade;
        this.approvalFacade = approvalFacade;
        this.auditService = auditService;
        this.eventPublisher = eventPublisher;
        this.refundFacade = refundFacade;
    }

    public List<Map<String, Object>> list(long woId) {
        TenantContext.CurrentUser current = TenantContext.require();
        return jdbcTemplate.queryForList("""
                SELECT * FROM aft_work_order_reversal
                WHERE tenant_id = ? AND store_id = ? AND wo_id = ?
                ORDER BY created_at DESC, id DESC
                """, current.tenantId(), current.currentStoreId(), woId);
    }

    @Transactional
    @PeriodGuard
    public ReversalView request(long woId, CreateReversalRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "SERVICE_ADVISOR", "AFTERSALES_MANAGER");
        AftWorkOrder wo = requireWorkOrder(current, woId);
        if (!List.of("SETTLED", "CLOSED").contains(wo.getStatus())) {
            throw BizException.conflict("Only SETTLED or CLOSED work orders can request reversal");
        }
        Money.requirePositive(request.newDiscountCents(), "newDiscountCents");
        List<Receivable> receivables = receivableFacade.listByBiz(
                current.tenantId(), current.currentStoreId(), "WORK_ORDER", woId);
        boolean customerUnpaid = receivables.stream()
                .filter(r -> r.getArNo().contains("-CUSTOMER-"))
                .anyMatch(r -> !"PAID".equals(r.getStatus()));
        if (customerUnpaid) {
            throw BizException.conflict("Customer self-pay receivable must be fully paid before reversal");
        }
        Long pending = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM aft_work_order_reversal
                WHERE tenant_id = ? AND wo_id = ? AND status = 'PENDING'
                """, Long.class, current.tenantId(), woId);
        if (pending != null && pending > 0) {
            throw BizException.conflict("A reversal request is already pending");
        }
        long originalTotal = receivables.stream().mapToLong(Receivable::getReceivableCents).sum();
        long received = receivables.stream().mapToLong(Receivable::getReceivedCents).sum();
        long newTotal = recalcTotal(wo, request.newDiscountCents());
        long refund = Math.max(0, received - newTotal);
        long supplement = Math.max(0, newTotal - received);
        long reversalId = IdWorker.getId();
        LocalDateTime now = LocalDateTime.now();
        jdbcTemplate.update("""
                        INSERT INTO aft_work_order_reversal
                        (id, tenant_id, store_id, wo_id, approval_instance_id, reason, status,
                         original_receivable_cents, new_receivable_cents, refund_cents,
                         supplement_cents, invoice_red_flush_note, created_at)
                        VALUES (?, ?, ?, ?, NULL, ?, 'PENDING', ?, ?, ?, ?, NULL, ?)
                        """,
                reversalId, current.tenantId(), current.currentStoreId(), woId,
                request.reason(), originalTotal, newTotal, refund, supplement, now);
        ApprovalFacade.ApprovalResult approval = approvalFacade.request(
                new ApprovalFacade.ApprovalRequest(
                        "AFTER_REVERSAL", reversalId, wo.getWoNo(),
                        "反结算 " + wo.getWoNo(),
                        "{\"wo_id\":" + woId + ",\"new_discount_cents\":" + request.newDiscountCents()
                                + ",\"reason\":" + jsonString(request.reason()) + "}",
                        Map.of("amount_cents", newTotal, "store_id", current.currentStoreId()),
                        "REJECT_PENDING", current.currentStoreId()));
        jdbcTemplate.update("""
                UPDATE aft_work_order_reversal SET approval_instance_id = ?
                WHERE tenant_id = ? AND id = ?
                """, approval.instanceId(), current.tenantId(), reversalId);
        auditService.record("WRITE", "AFT_REVERSAL_REQUESTED", "WORK_ORDER", woId, wo.getWoNo(),
                wo.getVin(), "Reversal requested: " + request.reason(), "SUCCESS");
        return new ReversalView(findReversal(current.tenantId(), reversalId),
                Map.of("instanceId", approval.instanceId(), "status", approval.status()));
    }

    @Transactional
    @PeriodGuard
    public ReversalView registerInvoiceRedFlush(long reversalId, String note) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "STORE_FINANCE", "AFTERSALES_MANAGER");
        Map<String, Object> reversal = findReversal(current.tenantId(), reversalId);
        if (reversal == null) {
            throw BizException.notFound("Reversal not found");
        }
        jdbcTemplate.update("""
                UPDATE aft_work_order_reversal SET invoice_red_flush_note = ?
                WHERE tenant_id = ? AND id = ?
                """, note, current.tenantId(), reversalId);
        auditService.record("WRITE", "AFT_REVERSAL_INVOICE_RED_FLUSH", "WORK_ORDER",
                ((Number) reversal.get("wo_id")).longValue(), String.valueOf(reversal.get("id")),
                null, "Invoice red flush registered: " + note, "SUCCESS");
        return new ReversalView(findReversal(current.tenantId(), reversalId), Map.of());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onApprovalCompleted(ApprovalCompletedEvent event) {
        if (!"AFTER_REVERSAL".equals(event.bizType())) {
            return;
        }
        TenantContext.CurrentUser previous = TenantContext.peek();
        TenantContext.set(new TenantContext.CurrentUser(
                event.tenantId(), 0L, "SYSTEM", event.storeId(),
                List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
        try {
            Map<String, Object> reversal = findReversal(event.tenantId(), event.bizId());
            if (reversal == null || !"PENDING".equals(reversal.get("status"))) {
                return;
            }
            if (!event.approved()) {
                jdbcTemplate.update("""
                        UPDATE aft_work_order_reversal SET status = 'REJECTED'
                        WHERE tenant_id = ? AND id = ?
                        """, event.tenantId(), event.bizId());
                return;
            }
            applyApproved(event, reversal);
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }

    private void applyApproved(ApprovalCompletedEvent event, Map<String, Object> reversal) {
        long woId = ((Number) reversal.get("wo_id")).longValue();
        AftWorkOrder wo = workOrderMapper.selectById(woId);
        if (wo == null) {
            return;
        }
        List<Receivable> receivables = receivableFacade.listByBiz(
                event.tenantId(), event.storeId(), "WORK_ORDER", woId);
        long received = receivables.stream().mapToLong(Receivable::getReceivedCents).sum();
        for (Receivable ar : receivables) {
            if (!"CLOSED".equals(ar.getStatus())) {
                jdbcTemplate.update("""
                        UPDATE fin_receivable SET status = 'CLOSED'
                        WHERE tenant_id = ? AND store_id = ? AND id = ?
                        """, event.tenantId(), event.storeId(), ar.getId());
            }
        }
        long newDiscount = readDiscount(reversal);
        wo.setDiscountCents(newDiscount);
        wo.setStatus("QC_PASSED");
        wo.setSettledAt(null);
        wo.setClosedAt(null);
        recalcTotals(wo);
        workOrderMapper.updateById(wo);
        long newTotal = wo.getReceivableTotalCents();
        long refund = Math.max(0, received - newTotal);
        long supplement = Math.max(0, newTotal - received);
        if (refund > 0) {
            refundFacade.createApprovedRefund(event.tenantId(), event.storeId(), "WORK_ORDER", woId,
                    refund, 0L, "Aftersales reversal refund for " + wo.getWoNo(), "BANK_TRANSFER");
        }
        jdbcTemplate.update("""
                        UPDATE aft_work_order_reversal
                        SET status = 'COMPLETED', new_receivable_cents = ?, refund_cents = ?,
                            supplement_cents = ?, completed_at = ?
                        WHERE tenant_id = ? AND id = ?
                        """,
                newTotal, refund, supplement, LocalDateTime.now(), event.tenantId(),
                reversal.get("id"));
        auditService.record("WRITE", "AFT_WORK_ORDER_REVERSED", "WORK_ORDER", woId,
                wo.getWoNo(), wo.getVin(),
                "Reversal approved; new receivable " + newTotal + ", refund " + refund
                        + ", supplement " + supplement, "SUCCESS");
        eventPublisher.publishEvent(new ReversalCompletedEvent(event.tenantId(), event.storeId(),
                woId, ((Number) reversal.get("id")).longValue()));
    }

    private long recalcTotal(AftWorkOrder wo, long newDiscount) {
        List<AftWorkOrderLabor> labors = laborMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<AftWorkOrderLabor>()
                        .eq(AftWorkOrderLabor::getWoId, wo.getId()));
        List<AftWorkOrderPart> parts = partMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<AftWorkOrderPart>()
                        .eq(AftWorkOrderPart::getWoId, wo.getId()));
        long laborTotal = labors.stream().mapToLong(l -> l.getAmountCents() - l.getDiscountCents()).sum();
        long partTotal = parts.stream().mapToLong(p -> p.getAmountCents() - p.getDiscountCents()).sum();
        if (newDiscount > laborTotal + partTotal) {
            throw BizException.badRequest("Discount exceeds subtotal");
        }
        return laborTotal + partTotal - newDiscount;
    }

    private void recalcTotals(AftWorkOrder wo) {
        List<AftWorkOrderLabor> labors = laborMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<AftWorkOrderLabor>()
                        .eq(AftWorkOrderLabor::getWoId, wo.getId()));
        List<AftWorkOrderPart> parts = partMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<AftWorkOrderPart>()
                        .eq(AftWorkOrderPart::getWoId, wo.getId()));
        long laborTotal = labors.stream().mapToLong(l -> l.getAmountCents() - l.getDiscountCents()).sum();
        long partTotal = parts.stream().mapToLong(p -> p.getAmountCents() - p.getDiscountCents()).sum();
        wo.setLaborTotalCents(laborTotal);
        wo.setPartTotalCents(partTotal);
        wo.setReceivableTotalCents(laborTotal + partTotal - (wo.getDiscountCents() == null ? 0 : wo.getDiscountCents()));
    }

    private long readDiscount(Map<String, Object> reversal) {
        Object raw = reversal.get("approval_instance_id");
        Long instanceId = raw == null ? null : ((Number) raw).longValue();
        if (instanceId == null) {
            return 0L;
        }
        List<String> summaries = jdbcTemplate.queryForList("""
                SELECT summary_json FROM apr_instance WHERE tenant_id = ? AND id = ?
                """, String.class, reversal.get("tenant_id"), instanceId);
        if (summaries.isEmpty() || summaries.getFirst() == null) {
            return 0L;
        }
        try {
            String json = summaries.getFirst();
            if (json.startsWith("\"") && json.endsWith("\"")) {
                json = new com.fasterxml.jackson.databind.ObjectMapper().readValue(json, String.class);
            }
            return new com.fasterxml.jackson.databind.ObjectMapper().readTree(json)
                    .path("new_discount_cents").asLong(0L);
        } catch (Exception ex) {
            return 0L;
        }
    }

    private Map<String, Object> findReversal(long tenantId, long id) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT * FROM aft_work_order_reversal WHERE tenant_id = ? AND id = ?
                """, tenantId, id);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private AftWorkOrder requireWorkOrder(TenantContext.CurrentUser current, long woId) {
        AftWorkOrder wo = workOrderMapper.selectById(woId);
        if (wo == null || !wo.getTenantId().equals(current.tenantId())
                || !wo.getStoreId().equals(current.currentStoreId())) {
            throw BizException.notFound("Work order not found in the current store");
        }
        return wo;
    }

    private void requireRole(TenantContext.CurrentUser current, String... roles) {
        if (!current.hasAnyRole(roles)) {
            throw BizException.forbidden("Current role cannot perform this action");
        }
    }

    private String jsonString(String value) {
        if (value == null) {
            return "null";
        }
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    public record ReversalCompletedEvent(long tenantId, long storeId, long woId, long reversalId) {
    }
}
