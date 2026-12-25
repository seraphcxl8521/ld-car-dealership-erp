package com.ld.cardealer.finance.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.finance.domain.Payable;
import com.ld.cardealer.finance.infrastructure.PayableMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
public class PayableFacade {

    private final PayableMapper payableMapper;

    public PayableFacade(PayableMapper payableMapper) {
        this.payableMapper = payableMapper;
    }

    public Payable createForPurchaseReceipt(long tenantId, long storeId, long supplierId,
                                            long receiptId, long amountCents) {
        Payable payable = new Payable();
        payable.setId(IdWorker.getId());
        payable.setTenantId(tenantId);
        payable.setStoreId(storeId);
        payable.setPayableNo("AP-" + receiptId);
        payable.setSupplierId(supplierId);
        payable.setBizType("PART_PURCHASE_RECEIPT");
        payable.setBizId(receiptId);
        payable.setOriginalAmountCents(amountCents);
        payable.setAdjustedAmountCents(amountCents);
        payable.setPaidAmountCents(0L);
        payable.setStatus("UNPAID");
        payable.setDueDate(java.time.LocalDate.now().plusDays(30));
        payable.setCreatedAt(LocalDateTime.now());
        payable.setUpdatedAt(LocalDateTime.now());
        payableMapper.insert(payable);
        return payable;
    }

    public Payable createForTransfer(long tenantId, long storeId, long fromStoreId,
                                     long transferId, long amountCents) {
        Payable payable = new Payable();
        payable.setId(IdWorker.getId());
        payable.setTenantId(tenantId);
        payable.setStoreId(storeId);
        payable.setPayableNo("AP-TRANSFER-" + transferId);
        payable.setSupplierId(fromStoreId);
        payable.setBizType("TRANSFER");
        payable.setBizId(transferId);
        payable.setOriginalAmountCents(amountCents);
        payable.setAdjustedAmountCents(amountCents);
        payable.setPaidAmountCents(0L);
        payable.setStatus("UNPAID");
        payable.setDueDate(java.time.LocalDate.now().plusDays(30));
        payable.setCreatedAt(LocalDateTime.now());
        payable.setUpdatedAt(LocalDateTime.now());
        payableMapper.insert(payable);
        return payable;
    }

    public Payable createForVehiclePurchase(long tenantId, long storeId, long poId,
                                            String supplierName, long amountCents) {
        Payable existing = payableMapper.selectOne(new LambdaQueryWrapper<Payable>()
                .eq(Payable::getTenantId, tenantId)
                .eq(Payable::getBizType, "VEHICLE_PURCHASE")
                .eq(Payable::getBizId, poId)
                .last("LIMIT 1"));
        if (existing != null) {
            return existing;
        }
        Payable payable = new Payable();
        payable.setId(IdWorker.getId());
        payable.setTenantId(tenantId);
        payable.setStoreId(storeId);
        payable.setPayableNo("AP-VEH-" + poId);
        payable.setSupplierId(0L);
        payable.setBizType("VEHICLE_PURCHASE");
        payable.setBizId(poId);
        payable.setOriginalAmountCents(amountCents);
        payable.setAdjustedAmountCents(amountCents);
        payable.setPaidAmountCents(0L);
        payable.setStatus("UNPAID");
        payable.setDueDate(java.time.LocalDate.now().plusDays(30));
        payable.setCreatedAt(LocalDateTime.now());
        payable.setUpdatedAt(LocalDateTime.now());
        payableMapper.insert(payable);
        return payable;
    }

    public Payable requireById(long tenantId, long storeId, long payableId, boolean allowGroup) {
        Payable payable = payableMapper.selectById(payableId);
        if (payable == null || !payable.getTenantId().equals(tenantId)
                || (!allowGroup && !payable.getStoreId().equals(storeId))) {
            throw BizException.notFound("Payable not found in the current store");
        }
        return payable;
    }

    public Payable requireByIdForUpdate(long tenantId, long storeId, long payableId, boolean allowGroup) {
        Payable payable = payableMapper.selectOne(new LambdaQueryWrapper<Payable>()
                .eq(Payable::getId, payableId)
                .last("FOR UPDATE"));
        if (payable == null || !payable.getTenantId().equals(tenantId)
                || (!allowGroup && !payable.getStoreId().equals(storeId))) {
            throw BizException.notFound("Payable not found in the current store");
        }
        return payable;
    }

    public Payable requireForReceipt(long tenantId, long receiptId) {
        Payable payable = payableMapper.selectOne(new LambdaQueryWrapper<Payable>()
                .eq(Payable::getTenantId, tenantId)
                .eq(Payable::getBizType, "PART_PURCHASE_RECEIPT")
                .eq(Payable::getBizId, receiptId));
        if (payable == null) {
            throw BizException.notFound("Payable not found for receipt");
        }
        return payable;
    }

    @Transactional
    public Payable reduceUnpaid(long tenantId, long receiptId, long reductionCents) {
        if (reductionCents <= 0) {
            throw BizException.badRequest("Payable reduction must be positive");
        }
        Payable payable = requireForReceipt(tenantId, receiptId);
        int updated = payableMapper.reduceUnpaid(tenantId, payable.getId(), reductionCents);
        if (updated == 0) {
            throw BizException.conflict("Purchase return exceeds unpaid payable balance");
        }
        payable = payableMapper.selectById(payable.getId());
        return payable;
    }
}
