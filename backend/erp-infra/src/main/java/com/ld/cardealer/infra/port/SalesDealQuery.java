package com.ld.cardealer.infra.port;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public interface SalesDealQuery {

    record DealAttribution(long orderId, long storeId, Long channelId, Long campaignId,
                           long customerId, LocalDateTime deliveredAt) {
    }

    boolean hasDeliveredDeal(long tenantId, long customerId, long excludeStoreId);

    List<DealAttribution> listDeliveredAttributions(long tenantId, List<Long> storeIds,
                                                    LocalDate from, LocalDate to);
}
