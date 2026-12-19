package com.ld.cardealer.finance.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.finance.domain.InvoiceRecord;
import com.ld.cardealer.finance.infrastructure.InvoiceRecordMapper;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class InvoiceFacade {

    private final InvoiceRecordMapper invoiceRecordMapper;

    public InvoiceFacade(InvoiceRecordMapper invoiceRecordMapper) {
        this.invoiceRecordMapper = invoiceRecordMapper;
    }

    public List<InvoiceRecord> listByBiz(long tenantId, long storeId, String bizType, long bizId) {
        return invoiceRecordMapper.selectList(new LambdaQueryWrapper<InvoiceRecord>()
                .eq(InvoiceRecord::getTenantId, tenantId)
                .eq(InvoiceRecord::getStoreId, storeId)
                .eq(InvoiceRecord::getBizType, bizType)
                .eq(InvoiceRecord::getBizId, bizId)
                .eq(InvoiceRecord::getInvoiceDirection, "OUTPUT")
                .orderByAsc(InvoiceRecord::getCreatedAt));
    }

    public void assertNoIssuedInvoice(long tenantId, long storeId, String bizType, long bizId) {
        Long count = invoiceRecordMapper.selectCount(new LambdaQueryWrapper<InvoiceRecord>()
                .eq(InvoiceRecord::getTenantId, tenantId)
                .eq(InvoiceRecord::getStoreId, storeId)
                .eq(InvoiceRecord::getBizType, bizType)
                .eq(InvoiceRecord::getBizId, bizId)
                .eq(InvoiceRecord::getInvoiceDirection, "OUTPUT")
                .eq(InvoiceRecord::getStatus, "ISSUED"));
        if (count != null && count > 0) {
            throw BizException.conflict("Issued invoice must be red-flushed or voided before approval");
        }
    }
}
