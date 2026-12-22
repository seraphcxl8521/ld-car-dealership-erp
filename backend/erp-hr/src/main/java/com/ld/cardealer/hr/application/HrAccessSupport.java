package com.ld.cardealer.hr.application;

import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

@Component
public class HrAccessSupport {

    public void requireAnyRole(TenantContext.CurrentUser current, String... roles) {
        if (!current.hasAnyRole(roles)) {
            throw BizException.forbidden("Current role cannot access HR resource");
        }
    }

    public void requireHrAdmin(TenantContext.CurrentUser current) {
        if (!current.hasAnyRole("GROUP_ADMIN", "HR_ADMIN")) {
            throw BizException.forbidden("Group HR or group admin role is required");
        }
    }

    public void requireHrManager(TenantContext.CurrentUser current) {
        if (!current.hasAnyRole("GROUP_ADMIN", "HR_ADMIN", "STORE_HR")) {
            throw BizException.forbidden("HR management role is required");
        }
    }

    public void requireStoreInScope(TenantContext.CurrentUser current, long storeId) {
        if (current.hasAllTenantScope()) {
            return;
        }
        if (storeId == 0L) {
            throw BizException.forbidden("Group-level HR data is outside the current store scope");
        }
        if (current.hasRegionScope()) {
            if (!current.permittedStoreIds().contains(storeId)) {
                throw BizException.forbidden("Store is outside the current region scope");
            }
            return;
        }
        if (current.currentStoreId() != storeId) {
            throw BizException.forbidden("Store is outside the current user's data scope");
        }
    }

    public boolean isEmployeeSelf(TenantContext.CurrentUser current) {
        return current.hasSelfScope() && !current.hasAnyRole("GROUP_ADMIN", "HR_ADMIN", "STORE_HR", "STORE_GM");
    }

    public <T> T withAllTenantScope(TenantContext.CurrentUser current, Supplier<T> action) {
        TenantContext.set(new TenantContext.CurrentUser(
                current.tenantId(), current.userId(), current.userName(), current.currentStoreId(),
                current.roleCodes(), "ALL_TENANT", current.actorType(), current.delegatedByUserId(),
                current.permittedStoreIds(), current.hasAllStores()));
        try {
            return action.get();
        } finally {
            TenantContext.set(current);
        }
    }
}
