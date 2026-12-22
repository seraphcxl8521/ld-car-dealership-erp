package com.ld.cardealer.master.application;

import com.ld.cardealer.infra.port.MasterBrandQuery;
import com.ld.cardealer.infra.port.IamRoleLookupQuery;
import com.ld.cardealer.master.infrastructure.MasterBrandQueryMapper;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class MasterBrandQueryAdapter implements MasterBrandQuery {

    private final MasterBrandQueryMapper mapper;
    private final IamRoleLookupQuery iamRoleLookupQuery;

    public MasterBrandQueryAdapter(MasterBrandQueryMapper mapper,
                                   IamRoleLookupQuery iamRoleLookupQuery) {
        this.mapper = mapper;
        this.iamRoleLookupQuery = iamRoleLookupQuery;
    }

    @Override
    public boolean brandExists(long tenantId, long brandId) {
        Long count = mapper.countBrand(tenantId, brandId);
        return count != null && count > 0;
    }

    @Override
    public List<Map<String, Object>> storeBrandAuthorization(long tenantId, long storeId) {
        List<Map<String, Object>> rows = mapper.storeBrandAuthorization(tenantId, storeId);
        for (Map<String, Object> row : rows) {
            long brandId = ((Number) row.get("brand_id")).longValue();
            row.put("status", iamRoleLookupQuery.isStoreAuthorizedForBrand(
                    tenantId, storeId, brandId) ? "ACTIVE" : "INACTIVE");
        }
        return rows;
    }
}
