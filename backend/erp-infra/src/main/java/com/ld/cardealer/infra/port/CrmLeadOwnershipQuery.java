package com.ld.cardealer.infra.port;

public interface CrmLeadOwnershipQuery {

    boolean hasLeadOwnedByCustomer(long tenantId, long customerId, long ownerUserId);
}
