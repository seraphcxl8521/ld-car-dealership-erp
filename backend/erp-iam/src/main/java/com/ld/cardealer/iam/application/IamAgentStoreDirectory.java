package com.ld.cardealer.iam.application;

import com.ld.cardealer.iam.infrastructure.IamRoleMapper;
import com.ld.cardealer.iam.infrastructure.IamStoreMapper;
import com.ld.cardealer.infra.port.AgentStoreDirectory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class IamAgentStoreDirectory implements AgentStoreDirectory {

    private final IamStoreMapper storeMapper;
    private final StoreAccessService storeAccessService;
    private final IamRoleMapper roleMapper;

    public IamAgentStoreDirectory(IamStoreMapper storeMapper, StoreAccessService storeAccessService,
                                  IamRoleMapper roleMapper) {
        this.storeMapper = storeMapper;
        this.storeAccessService = storeAccessService;
        this.roleMapper = roleMapper;
    }

    @Override
    public UserAccess userStoreAccess(long tenantId, long userId, long storeId) {
        List<String> scopes = roleMapper.dataScopes(tenantId, userId, storeId);
        String dataScope = scopes == null || scopes.isEmpty() ? "SELF" : scopes.getFirst();
        List<String> roleCodes = roleMapper.roleCodesAtStore(tenantId, userId, storeId);
        return new UserAccess(dataScope, roleCodes, permittedStores(tenantId, userId, dataScope));
    }

    @Override
    public List<StoreOption> permittedStores(long tenantId, long userId, String dataScope) {
        List<Long> storeIds = storeAccessService.permittedStores(tenantId, userId, dataScope);
        if (storeIds.isEmpty()) {
            return List.of();
        }
        Set<Long> permitted = Set.copyOf(storeIds);
        return storeMapper.listStores(tenantId).stream()
                .filter(row -> "OPEN".equals(String.valueOf(row.get("status"))))
                .filter(row -> permitted.contains(((Number) row.get("id")).longValue()))
                .map(this::toOption)
                .toList();
    }

    private StoreOption toOption(Map<String, Object> row) {
        return new StoreOption(
                ((Number) row.get("id")).longValue(),
                String.valueOf(row.get("store_code")),
                String.valueOf(row.get("store_name")));
    }
}
