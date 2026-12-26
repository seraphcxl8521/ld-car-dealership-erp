package com.ld.cardealer.infra.port;

import java.util.List;

/**
 * Read-only store directory used by the Agent OAuth consent flow and the WebMVC
 * implementation lives in erp-iam so erp-agent never reaches into sys_store directly.
 */
public interface AgentStoreDirectory {

    record StoreOption(long id, String storeCode, String storeName) {
    }

    List<StoreOption> permittedStores(long tenantId, long userId, String dataScope);
}
