package com.ld.cardealer.iam.application;

import com.ld.cardealer.common.BizException;
import com.ld.cardealer.iam.infrastructure.IamRoleMapper;
import com.ld.cardealer.iam.infrastructure.IamStoreMapper;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class StoreAccessService {

    private final IamStoreMapper storeMapper;
    private final IamRoleMapper roleMapper;

    public StoreAccessService(IamStoreMapper storeMapper, IamRoleMapper roleMapper) {
        this.storeMapper = storeMapper;
        this.roleMapper = roleMapper;
    }

    public List<Long> permittedStores(long tenantId, long userId, String dataScope) {
        if ("ALL_TENANT".equals(dataScope)) {
            return storeMapper.openStoreIds(tenantId);
        }
        return roleMapper.permittedStoreIds(tenantId, userId);
    }

    public long requireStore(long tenantId, long userId, String dataScope, Long requestedStoreId) {
        List<Long> stores = permittedStores(tenantId, userId, dataScope);
        if (requestedStoreId == null) {
            if (stores.isEmpty()) {
                throw BizException.forbidden("No store is assigned to this user");
            }
            return stores.getFirst();
        }
        if (!stores.contains(requestedStoreId)) {
            throw BizException.forbidden("Store is outside the current user's data scope");
        }
        return requestedStoreId;
    }
}
