package com.ld.cardealer.infra.tenant;

import java.util.List;

public final class TenantContext {

    public record CurrentUser(
            long tenantId,
            long userId,
            String userName,
            long currentStoreId,
            List<String> roleCodes,
            String dataScope,
            String actorType,
            Long delegatedByUserId,
            List<Long> permittedStoreIds,
            boolean allStores
    ) {
        public CurrentUser(long tenantId, long userId, String userName, long currentStoreId,
                           List<String> roleCodes) {
            this(tenantId, userId, userName, currentStoreId, roleCodes, "STORE", "HUMAN", null,
                    List.of(), false);
        }

        public CurrentUser(long tenantId, long userId, String userName, long currentStoreId,
                           List<String> roleCodes, String dataScope, String actorType,
                           Long delegatedByUserId) {
            this(tenantId, userId, userName, currentStoreId, roleCodes, dataScope, actorType,
                    delegatedByUserId, List.of(), false);
        }

        public CurrentUser {
            dataScope = dataScope == null ? "STORE" : dataScope;
            actorType = actorType == null ? "HUMAN" : actorType;
            permittedStoreIds = permittedStoreIds == null ? List.of() : List.copyOf(permittedStoreIds);
        }

        public CurrentUser withActor(String actorType, Long delegatedByUserId) {
            return new CurrentUser(tenantId, userId, userName, currentStoreId, roleCodes,
                    dataScope, actorType, delegatedByUserId, permittedStoreIds, allStores);
        }

        public CurrentUser withAllStores() {
            return new CurrentUser(tenantId, userId, userName, currentStoreId, roleCodes,
                    dataScope, actorType, delegatedByUserId, permittedStoreIds, true);
        }

        public boolean hasAllTenantScope() {
            return "ALL_TENANT".equals(dataScope);
        }

        public boolean hasRegionScope() {
            return "REGION".equals(dataScope);
        }

        public boolean hasSelfScope() {
            return "SELF".equals(dataScope);
        }

        public boolean hasAllStores() {
            return allStores;
        }

        public boolean canViewVehicleCost() {
            return hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE", "REGION_MANAGER",
                    "STORE_GM", "STORE_FINANCE", "SALES_MANAGER");
        }

        public boolean canViewPartCost() {
            return hasAnyRole("GROUP_ADMIN", "GROUP_FINANCE", "REGION_MANAGER",
                    "STORE_GM", "STORE_FINANCE", "WAREHOUSE_KEEPER", "AFTERSALES_MANAGER");
        }

        public boolean hasRole(String roleCode) {
            return roleCodes != null && roleCodes.contains(roleCode);
        }

        public boolean hasAnyRole(String... roles) {
            if (roleCodes == null) {
                return false;
            }
            for (String role : roles) {
                if (roleCodes.contains(role)) {
                    return true;
                }
            }
            return false;
        }
    }

    private static final ThreadLocal<CurrentUser> CURRENT = new ThreadLocal<>();

    private TenantContext() {
    }

    public static void set(CurrentUser user) {
        CURRENT.set(user);
    }

    public static CurrentUser require() {
        CurrentUser user = CURRENT.get();
        if (user == null) {
            throw new IllegalStateException("No tenant context for current request");
        }
        return user;
    }

    public static CurrentUser peek() {
        return CURRENT.get();
    }

    public static long tenantId() {
        return require().tenantId();
    }

    public static long storeId() {
        return require().currentStoreId();
    }

    public static long userId() {
        return require().userId();
    }

    public static void clear() {
        CURRENT.remove();
    }
}
