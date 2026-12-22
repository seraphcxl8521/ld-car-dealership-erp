package com.ld.cardealer.infra.port;

import java.util.Collection;
import java.util.List;

public interface IamApprovalReferenceQuery {

    record RoleInfo(long id, String roleCode, String roleName) {
    }

    record UserRoleScope(long roleId, String roleCode, String roleName, long scopeStoreId) {
    }

    RoleInfo role(long tenantId, long roleId);

    List<RoleInfo> roles(long tenantId, Collection<Long> roleIds);

    Long roleIdByCode(long tenantId, String roleCode);

    boolean roleExists(long tenantId, String roleCode);

    boolean userExists(long tenantId, long userId);

    boolean storeExists(long tenantId, long storeId);

    List<UserRoleScope> userRoles(long tenantId, long userId);
}
