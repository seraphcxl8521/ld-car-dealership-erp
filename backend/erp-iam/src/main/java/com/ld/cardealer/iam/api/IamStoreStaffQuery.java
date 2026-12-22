package com.ld.cardealer.iam.api;

import com.ld.cardealer.infra.port.StoreStaffQuery;
import com.ld.cardealer.iam.infrastructure.IamRoleMapper;
import com.ld.cardealer.iam.infrastructure.IamStoreMapper;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class IamStoreStaffQuery implements StoreStaffQuery {

    private final IamRoleMapper roleMapper;
    private final IamStoreMapper storeMapper;

    public IamStoreStaffQuery(IamRoleMapper roleMapper, IamStoreMapper storeMapper) {
        this.roleMapper = roleMapper;
        this.storeMapper = storeMapper;
    }

    @Override
    public List<Long> activeUserIdsByRole(long tenantId, long storeId, String roleCode) {
        return roleMapper.activeUserIdsByRole(tenantId, roleCode, storeId);
    }

    @Override
    public boolean isActiveStaff(long tenantId, long storeId, long userId) {
        Long count = roleMapper.countActiveStaff(tenantId, userId, storeId);
        return count != null && count > 0;
    }

    @Override
    public List<Long> storeIds(long tenantId) {
        return storeMapper.allStoreIds(tenantId);
    }
}
