package com.ld.cardealer.iam.application;

import com.ld.cardealer.iam.infrastructure.IamApprovalReferenceMapper;
import com.ld.cardealer.iam.infrastructure.IamStoreMapper;
import com.ld.cardealer.infra.port.IamApprovalReferenceQuery;
import com.ld.cardealer.infra.port.IamRoleLookupQuery;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Map;

@Component
public class IamApprovalReferenceQueryAdapter implements IamApprovalReferenceQuery, IamRoleLookupQuery {

    private final IamApprovalReferenceMapper mapper;
    private final IamStoreMapper storeMapper;

    public IamApprovalReferenceQueryAdapter(IamApprovalReferenceMapper mapper, IamStoreMapper storeMapper) {
        this.mapper = mapper;
        this.storeMapper = storeMapper;
    }

    @Override
    public RoleInfo role(long tenantId, long roleId) {
        Map<String, Object> row = mapper.role(tenantId, roleId);
        return row == null ? null : toRole(row);
    }

    @Override
    public List<RoleInfo> roles(long tenantId, Collection<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return List.of();
        }
        return mapper.roles(tenantId, roleIds).stream().map(this::toRole).toList();
    }

    @Override
    public Long roleIdByCode(long tenantId, String roleCode) {
        return mapper.roleIdByCode(tenantId, roleCode);
    }

    @Override
    public boolean roleExists(long tenantId, String roleCode) {
        Long count = mapper.countRoleByCode(tenantId, roleCode);
        return count != null && count > 0;
    }

    @Override
    public boolean userExists(long tenantId, long userId) {
        Long count = mapper.countUser(tenantId, userId);
        return count != null && count > 0;
    }

    @Override
    public boolean storeExists(long tenantId, long storeId) {
        Long count = mapper.countStore(tenantId, storeId);
        return count != null && count > 0;
    }

    @Override
    public List<UserRoleScope> userRoles(long tenantId, long userId) {
        return mapper.userRoles(tenantId, userId).stream()
                .map(row -> new UserRoleScope(
                        ((Number) row.get("role_id")).longValue(),
                        String.valueOf(row.get("role_code")),
                        row.get("role_name") == null ? null : String.valueOf(row.get("role_name")),
                        row.get("scope_store_id") == null ? 0L
                                : ((Number) row.get("scope_store_id")).longValue()))
                .toList();
    }

    @Override
    public java.util.Map<Long, String> roleCodes(long tenantId, java.util.Collection<Long> roleIds) {
        java.util.Map<Long, String> result = new java.util.LinkedHashMap<>();
        if (roleIds == null || roleIds.isEmpty()) {
            return result;
        }
        for (Long roleId : roleIds) {
            if (roleId == null) {
                continue;
            }
            Map<String, Object> row = mapper.role(tenantId, roleId);
            if (row != null) {
                result.put(roleId, String.valueOf(row.get("role_code")));
            }
        }
        return result;
    }

    @Override
    public java.util.Map<Long, RoleInfo> roleMap(long tenantId, java.util.Collection<Long> roleIds) {
        java.util.Map<Long, RoleInfo> result = new java.util.LinkedHashMap<>();
        if (roleIds == null || roleIds.isEmpty()) {
            return result;
        }
        for (Long roleId : roleIds) {
            if (roleId == null) {
                continue;
            }
            RoleInfo role = role(tenantId, roleId);
            if (role != null) {
                result.put(roleId, role);
            }
        }
        return result;
    }

    @Override
    public boolean isStoreAuthorizedForBrand(long tenantId, long storeId, long brandId) {
        Long count = storeMapper.countStoreBrandActive(tenantId, storeId, brandId);
        return count != null && count > 0;
    }

    private RoleInfo toRole(Map<String, Object> row) {
        return new RoleInfo(((Number) row.get("id")).longValue(),
                String.valueOf(row.get("role_code")),
                row.get("role_name") == null ? null : String.valueOf(row.get("role_name")));
    }
}
