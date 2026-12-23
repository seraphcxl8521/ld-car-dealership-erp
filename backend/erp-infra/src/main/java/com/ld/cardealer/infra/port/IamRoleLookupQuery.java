package com.ld.cardealer.infra.port;

import java.util.Collection;
import java.util.Map;

public interface IamRoleLookupQuery {

    Map<Long, String> roleCodes(long tenantId, Collection<Long> roleIds);

    Map<Long, IamApprovalReferenceQuery.RoleInfo> roleMap(long tenantId, Collection<Long> roleIds);

    boolean isStoreAuthorizedForBrand(long tenantId, long storeId, long brandId);
}
