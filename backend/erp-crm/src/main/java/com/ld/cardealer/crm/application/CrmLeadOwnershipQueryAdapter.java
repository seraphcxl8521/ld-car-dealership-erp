package com.ld.cardealer.crm.application;

import com.ld.cardealer.crm.infrastructure.CrmQueryMapper;
import com.ld.cardealer.infra.port.CrmLeadOwnershipQuery;
import org.springframework.stereotype.Component;

@Component
public class CrmLeadOwnershipQueryAdapter implements CrmLeadOwnershipQuery {

    private final CrmQueryMapper queryMapper;

    public CrmLeadOwnershipQueryAdapter(CrmQueryMapper queryMapper) {
        this.queryMapper = queryMapper;
    }

    @Override
    public boolean hasLeadOwnedByCustomer(long tenantId, long customerId, long ownerUserId) {
        Long count = queryMapper.countLeadsOwnedByCustomer(tenantId, customerId, ownerUserId);
        return count != null && count > 0;
    }
}
