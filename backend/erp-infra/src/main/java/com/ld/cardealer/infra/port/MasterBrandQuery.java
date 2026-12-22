package com.ld.cardealer.infra.port;

import java.util.List;
import java.util.Map;

public interface MasterBrandQuery {

    boolean brandExists(long tenantId, long brandId);

    List<Map<String, Object>> storeBrandAuthorization(long tenantId, long storeId);
}
