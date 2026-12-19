package com.ld.cardealer.finance.api;

import java.util.Collection;
import java.util.Map;

public interface PayableReferenceResolver {

    Map<Long, PayableReference> resolve(long tenantId, Collection<Long> receiptIds);

    Long findStoreId(long tenantId, long receiptId);

    record PayableReference(String receiptNo, Long poId, String poNo, String purchaseScope,
                            Long targetStoreId, String receivedAt, String supplierName) {
    }
}
