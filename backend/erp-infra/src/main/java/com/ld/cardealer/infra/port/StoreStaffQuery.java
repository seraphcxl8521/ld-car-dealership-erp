package com.ld.cardealer.infra.port;

import java.util.List;

public interface StoreStaffQuery {

    List<Long> activeUserIdsByRole(long tenantId, long storeId, String roleCode);

    boolean isActiveStaff(long tenantId, long storeId, long userId);

    java.util.List<Long> storeIds(long tenantId);
}
