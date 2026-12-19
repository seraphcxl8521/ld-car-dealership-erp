package com.ld.cardealer.infra.port;

import java.util.List;

public interface ActiveTenantQuery {

    List<Long> activeTenantIds();
}
