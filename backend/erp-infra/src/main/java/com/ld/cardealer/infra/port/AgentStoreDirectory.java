package com.ld.cardealer.infra.port;

import java.util.List;

/**
 * Read-only store directory used by the Agent OAuth consent flow and the WebMVC
 * implementation lives in erp-iam so erp-agent never reaches into sys_store directly.
 */
public interface AgentStoreDirectory {

    record StoreOption(long id, String storeCode, String storeName) {
    }

    record UserAccess(String dataScope, List<String> roleCodes, List<StoreOption> permittedStores) {
        public UserAccess {
            roleCodes = roleCodes == null ? List.of() : List.copyOf(roleCodes);
            permittedStores = permittedStores == null ? List.of() : List.copyOf(permittedStores);
        }
    }

    List<StoreOption> permittedStores(long tenantId, long userId, String dataScope);

    UserAccess userStoreAccess(long tenantId, long userId, long storeId);
}
