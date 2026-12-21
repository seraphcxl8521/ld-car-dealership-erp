package com.ld.cardealer.infra.port;

import java.util.List;

public interface HrIamLookup {

    record StoreInfo(long id, String storeCode, String storeName, String status) {
    }

    record UserInfo(long id, long tenantId, String username, String realName,
                    Long primaryStoreId, String status, int tokenVersion) {
    }

    List<StoreInfo> stores(long tenantId);

    StoreInfo store(long tenantId, long storeId);

    List<UserInfo> users(long tenantId, Long storeId);

    UserInfo user(long tenantId, long userId);

    UserInfo createUser(long tenantId, String username, String initialPassword,
                        String realName, long primaryStoreId, String roleCode, long scopeStoreId);

    void bindUser(long tenantId, long userId, long primaryStoreId, String roleCode, long scopeStoreId);

    void revokeSessions(long tenantId, long userId);
}
