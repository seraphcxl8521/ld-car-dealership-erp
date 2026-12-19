package com.ld.cardealer.finance.api;

import com.ld.cardealer.finance.application.RefundService;
import org.springframework.stereotype.Service;

@Service
public class RefundFacade {

    private final RefundService refundService;

    public RefundFacade(RefundService refundService) {
        this.refundService = refundService;
    }

    public long createApprovedRefund(long tenantId, long storeId, String bizType, long bizId,
                                     long refundCents, long penaltyCents, String reason,
                                     String payChannel) {
        return refundService.createApprovedRefund(tenantId, storeId, bizType, bizId,
                refundCents, penaltyCents, reason, payChannel);
    }

    public long createPendingSalesRefund(long tenantId, long storeId, long orderId,
                                         long refundCents, long penaltyCents, String reason,
                                         long approvalInstanceId) {
        return refundService.createPendingSalesRefund(tenantId, storeId, orderId, refundCents,
                penaltyCents, reason, approvalInstanceId);
    }
}
