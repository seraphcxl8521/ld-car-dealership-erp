package com.ld.cardealer.finance.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.DocumentTimeQuery;
import com.ld.cardealer.finance.domain.Receivable;
import com.ld.cardealer.finance.infrastructure.ReceivableMapper;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Service
public class ReceivableFacade {

    public static final Map<String, DocumentTimeQuery.Field> TIME_FIELDS = Map.of(
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME),
            "dueDate", new DocumentTimeQuery.Field("dueDate", "due_date", DocumentTimeQuery.Kind.DATE),
            "paidAt", new DocumentTimeQuery.Field("paidAt", "paid_at", DocumentTimeQuery.Kind.DATETIME));

    private final ReceivableMapper receivableMapper;

    public ReceivableFacade(ReceivableMapper receivableMapper) {
        this.receivableMapper = receivableMapper;
    }

    public Receivable createForOrder(long tenantId, long storeId, long orderId, long amountCents,
                                     String payerName, String feeCategory) {
        Receivable ar = new Receivable();
        ar.setId(IdWorker.getId());
        ar.setStoreId(storeId);
        ar.setArNo("AR-" + orderId + "-" + feeCategory);
        ar.setBizType("VEHICLE_SALES");
        ar.setBizId(orderId);
        ar.setPayerName(payerName);
        ar.setFeeCategory(feeCategory);
        ar.setReceivableCents(amountCents);
        ar.setReceivedCents(0L);
        ar.setStatus("UNPAID");
        ar.setDueDate(java.time.LocalDate.now().plusDays(30));
        ar.setCreatedAt(LocalDateTime.now());
        receivableMapper.insert(ar);
        return ar;
    }

    public Receivable createForFinanceOrder(long tenantId, long storeId, long orderId, long totalCents,
                                            long downPaymentCents, long loanCents, String payerName) {
        Receivable down = createForOrder(tenantId, storeId, orderId, downPaymentCents, payerName, "DOWN_PAYMENT");
        Receivable loan = new Receivable();
        loan.setId(IdWorker.getId());
        loan.setStoreId(storeId);
        loan.setArNo("AR-" + orderId + "-LOAN_BALANCE");
        loan.setBizType("VEHICLE_SALES");
        loan.setBizId(orderId);
        loan.setPayerName(payerName);
        loan.setFeeCategory("LOAN_BALANCE");
        loan.setReceivableCents(loanCents);
        loan.setReceivedCents(0L);
        loan.setStatus("UNPAID");
        loan.setDueDate(java.time.LocalDate.now().plusDays(30));
        loan.setCreatedAt(LocalDateTime.now());
        receivableMapper.insert(loan);
        return down;
    }

    public Receivable requireForStore(long tenantId, long storeId, long arId) {
        Receivable ar = receivableMapper.selectById(arId);
        if (ar == null || !ar.getTenantId().equals(tenantId) || !ar.getStoreId().equals(storeId)) {
            throw BizException.notFound("Receivable is not in the current store");
        }
        return ar;
    }

    public void close(long tenantId, long storeId, long arId) {
        receivableMapper.closeById(tenantId, storeId, arId);
    }

    public boolean isPaid(long tenantId, long storeId, long orderId) {
        Long count = receivableMapper.selectCount(new LambdaQueryWrapper<Receivable>()
                .eq(Receivable::getBizType, "VEHICLE_SALES")
                .eq(Receivable::getBizId, orderId)
                .ne(Receivable::getStatus, "PAID"));
        return count == 0;
    }

    public List<Receivable> listForOrder(long tenantId, long storeId, long orderId) {
        return receivableMapper.selectList(new LambdaQueryWrapper<Receivable>()
                .eq(Receivable::getBizType, "VEHICLE_SALES")
                .eq(Receivable::getBizId, orderId)
                .eq(Receivable::getStoreId, storeId)
                .orderByAsc(Receivable::getId));
    }

    public List<Receivable> list(String timeField, String startDate, String endDate) {
        TenantContext.CurrentUser current = TenantContext.require();
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve(timeField, startDate, endDate, TIME_FIELDS);
        LambdaQueryWrapper<Receivable> query = new LambdaQueryWrapper<Receivable>()
                .eq(Receivable::getTenantId, current.tenantId())
                .orderByDesc(Receivable::getCreatedAt)
                .orderByDesc(Receivable::getId);
        if (!current.hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE")) {
            query.eq(Receivable::getStoreId, current.currentStoreId());
        }
        DocumentTimeQuery.Range range = resolved.range();
        if (range.hasBound()) {
            switch (resolved.timeField()) {
                case "dueDate" -> query.ge(Receivable::getDueDate, range.dateStart())
                        .le(Receivable::getDueDate, range.dateEnd());
                case "paidAt" -> query.ge(Receivable::getPaidAt, range.startInclusive())
                        .lt(Receivable::getPaidAt, range.endExclusive());
                default -> query.ge(Receivable::getCreatedAt, range.startInclusive())
                        .lt(Receivable::getCreatedAt, range.endExclusive());
            }
        }
        return receivableMapper.selectList(query);
    }

    public List<Receivable> syncOrderTotal(long tenantId, long storeId, long orderId,
                                           long newTotalCents) {
        if (newTotalCents <= 0) {
            throw BizException.badRequest("newTotalCents must be positive");
        }
        List<Receivable> receivables = listForOrder(tenantId, storeId, orderId);
        if (receivables.isEmpty()) {
            throw BizException.conflict("Sales order has no receivable to adjust");
        }
        long receivedTotal = receivables.stream().mapToLong(Receivable::getReceivedCents).sum();
        if (receivedTotal > newTotalCents) {
            throw BizException.conflict("Received amount exceeds the new sale price");
        }
        long currentTotal = receivables.stream().mapToLong(Receivable::getReceivableCents).sum();
        long delta = newTotalCents - currentTotal;
        if (delta == 0) {
            return receivables;
        }
        Receivable target = receivables.stream()
                .filter(receivable -> "BALANCE".equals(receivable.getFeeCategory()))
                .findFirst()
                .orElseGet(() -> receivables.stream()
                        .filter(receivable -> "LOAN_BALANCE".equals(receivable.getFeeCategory()))
                        .findFirst()
                        .orElse(receivables.getFirst()));
        long adjusted = target.getReceivableCents() + delta;
        if (adjusted < target.getReceivedCents()) {
            throw BizException.conflict("Received amount exceeds the new sale price");
        }
        target.setReceivableCents(adjusted);
        target.setStatus(adjusted == target.getReceivedCents() ? "PAID"
                : target.getReceivedCents() > 0 ? "PARTIAL_PAID" : "UNPAID");
        receivableMapper.updateById(target);
        return listForOrder(tenantId, storeId, orderId);
    }

    public List<Receivable> listByBiz(long tenantId, long storeId, String bizType, long bizId) {
        return receivableMapper.selectList(new LambdaQueryWrapper<Receivable>()
                .eq(Receivable::getBizType, bizType)
                .eq(Receivable::getBizId, bizId)
                .eq(Receivable::getStoreId, storeId)
                .orderByAsc(Receivable::getId));
    }

    public Receivable createForTransfer(long tenantId, long storeId, long fromStoreId,
                                        long transferId, long amountCents) {
        Receivable ar = new Receivable();
        ar.setId(IdWorker.getId());
        ar.setStoreId(storeId);
        ar.setArNo("AR-TRANSFER-" + transferId);
        ar.setBizType("TRANSFER");
        ar.setBizId(transferId);
        ar.setPayerName("内部应收-门店" + fromStoreId);
        ar.setFeeCategory("INTERNAL_TRANSFER");
        ar.setReceivableCents(amountCents);
        ar.setReceivedCents(0L);
        ar.setStatus("UNPAID");
        ar.setDueDate(java.time.LocalDate.now().plusDays(30));
        ar.setCreatedAt(LocalDateTime.now());
        receivableMapper.insert(ar);
        return ar;
    }

    public Receivable createForWorkOrder(long tenantId, long storeId, long woId, String arNo,
                                         String payerName, long amountCents) {
        Receivable ar = new Receivable();
        ar.setId(IdWorker.getId());
        ar.setStoreId(storeId);
        ar.setArNo(arNo);
        ar.setBizType("WORK_ORDER");
        ar.setBizId(woId);
        ar.setPayerName(payerName);
        ar.setFeeCategory("AFTERSALES_SETTLE");
        ar.setReceivableCents(amountCents);
        ar.setReceivedCents(0L);
        ar.setStatus("UNPAID");
        ar.setDueDate(java.time.LocalDate.now().plusDays(30));
        ar.setCreatedAt(LocalDateTime.now());
        receivableMapper.insert(ar);
        return ar;
    }
}
