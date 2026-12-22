package com.ld.cardealer.iam.application;

import com.ld.cardealer.common.BizException;
import com.ld.cardealer.iam.infrastructure.IamRoleMapper;
import com.ld.cardealer.iam.infrastructure.IamStoreMapper;
import com.ld.cardealer.iam.infrastructure.IamUserMapper;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.audit.AuditFieldDiff;
import com.ld.cardealer.infra.port.MasterBrandQuery;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class IamManagementService {

    private final IamUserMapper userMapper;
    private final IamStoreMapper storeMapper;
    private final IamRoleMapper roleMapper;
    private final MasterBrandQuery masterBrandQuery;
    private final AuditService auditService;
    private final AuthService authService;

    public IamManagementService(IamUserMapper userMapper, IamStoreMapper storeMapper,
                                IamRoleMapper roleMapper, MasterBrandQuery masterBrandQuery,
                                AuditService auditService,
                                AuthService authService) {
        this.userMapper = userMapper;
        this.storeMapper = storeMapper;
        this.roleMapper = roleMapper;
        this.masterBrandQuery = masterBrandQuery;
        this.auditService = auditService;
        this.authService = authService;
    }

    public List<Map<String, Object>> listUsers() {
        TenantContext.CurrentUser current = TenantContext.require();
        requireAdmin(current);
        List<Map<String, Object>> users = userMapper.listUsers(current.tenantId());
        for (Map<String, Object> user : users) {
            long userId = ((Number) user.get("id")).longValue();
            user.put("roles", roleMapper.userRoles(current.tenantId(), userId));
        }
        return users;
    }

    public List<Map<String, Object>> listRoles() {
        TenantContext.CurrentUser current = TenantContext.require();
        requireAdmin(current);
        return roleMapper.listRoles(current.tenantId());
    }

    public List<Map<String, Object>> listStores() {
        TenantContext.CurrentUser current = TenantContext.require();
        requireAdmin(current);
        return storeMapper.listStores(current.tenantId());
    }

    @Transactional
    public Map<String, Object> updateStatus(long userId, String status) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireAdmin(current);
        if (!List.of("ACTIVE", "DISABLED").contains(status)) {
            throw BizException.badRequest("status must be ACTIVE or DISABLED");
        }
        Map<String, Object> user = requireUser(current, userId);
        if ("DISABLED".equals(status) && isLastActiveGroupAdmin(current.tenantId(), userId)) {
            throw BizException.conflict("Cannot disable the last active GROUP_ADMIN");
        }
        if (userId == current.userId() && "DISABLED".equals(status)) {
            throw BizException.conflict("Cannot disable the current user");
        }
        String beforeStatus = String.valueOf(user.get("status"));
        userMapper.updateStatus(current.tenantId(), userId, status);
        if ("DISABLED".equals(status)) {
            authService.revokeUserTokens(current.tenantId(), userId);
        }
        auditService.record("WRITE", "IAM_USER_STATUS_" + status, "USER", userId,
                String.valueOf(user.get("username")), null, "User status changed to " + status,
                "SUCCESS", "HIGH",
                List.of(AuditFieldDiff.of("status", "账号状态", beforeStatus, status)));
        return requireUser(current, userId);
    }

    @Transactional
    public Map<String, Object> assignRoles(long userId, List<Long> roleIds, Long scopeStoreId) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireAdmin(current);
        Map<String, Object> beforeUser = requireUser(current, userId);
        if (roleIds == null || roleIds.isEmpty()) {
            throw BizException.badRequest("At least one role is required");
        }
        long scope = scopeStoreId == null ? 0L : scopeStoreId;
        if (scope != 0L) {
            Long storeCount = storeMapper.countStore(current.tenantId(), scope);
            if (storeCount == null || storeCount == 0) {
                throw BizException.badRequest("scopeStoreId is not in the current tenant");
            }
        }
        List<Long> otherStoreRoleIds = roleMapper.otherStoreRoleIds(
                current.tenantId(), userId, scope);
        List<Long> effectiveRoleIds = new ArrayList<>(otherStoreRoleIds);
        for (Long roleId : roleIds) {
            if (!effectiveRoleIds.contains(roleId)) {
                effectiveRoleIds.add(roleId);
            }
        }
        boolean wouldRemainGroupAdmin = isLastActiveGroupAdmin(current.tenantId(), userId)
                && !containsGroupAdmin(current.tenantId(), effectiveRoleIds);
        if (wouldRemainGroupAdmin) {
            throw BizException.conflict("Cannot remove GROUP_ADMIN from the last active GROUP_ADMIN");
        }
        for (Long roleId : roleIds) {
            if (roleMapper.roleExists(current.tenantId(), roleId) == null) {
                throw BizException.badRequest("Role not found: " + roleId);
            }
        }
        List<String> beforeRoles = roleMapper.roleCodes(current.tenantId(), userId);
        roleMapper.deleteUserRolesAtScope(current.tenantId(), userId, scope);
        for (Long roleId : roleIds) {
            roleMapper.insertUserRole(com.baomidou.mybatisplus.core.toolkit.IdWorker.getId(),
                    current.tenantId(), userId, roleId, scope);
        }
        long tokenVersion = authService.revokeUserTokens(current.tenantId(), userId);
        List<String> afterRoles = roleMapper.roleCodes(current.tenantId(), userId);
        auditService.record("WRITE", "IAM_USER_ROLES_UPDATED", "USER", userId,
                String.valueOf(beforeUser.get("username")), null,
                "User roles updated; token_version " + tokenVersion, "SUCCESS", "HIGH",
                List.of(AuditFieldDiff.of("roles", "角色集合", beforeRoles, afterRoles),
                        AuditFieldDiff.of("scopeStoreId", "角色生效门店", scope, scope)));
        return Map.of("userId", userId, "tokenVersion", tokenVersion);
    }

    @Transactional
    public Map<String, Object> kickOut(long userId) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireAdmin(current);
        Map<String, Object> beforeUser = requireUser(current, userId);
        long tokenVersion = authService.revokeUserTokens(current.tenantId(), userId);
        auditService.record("WRITE", "IAM_USER_KICKED_OUT", "USER", userId,
                String.valueOf(beforeUser.get("username")), null,
                "User sessions revoked; token_version " + tokenVersion, "SUCCESS", "HIGH", null);
        return Map.of("userId", userId, "tokenVersion", tokenVersion);
    }

    public Map<String, Object> storeBrandAuthorization(long storeId) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireAdmin(current);
        requireStore(current, storeId);
        List<Map<String, Object>> brands = masterBrandQuery.storeBrandAuthorization(
                current.tenantId(), storeId);
        return Map.of("storeId", storeId, "brands", brands);
    }

    @Transactional
    public Map<String, Object> configureStoreBrands(long storeId, List<StoreBrandGrant> grants) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireAdmin(current);
        requireStore(current, storeId);
        if (grants == null) {
            throw BizException.badRequest("grants is required");
        }
        LocalDateTime now = LocalDateTime.now();
        for (StoreBrandGrant grant : grants) {
            if (!List.of("ACTIVE", "INACTIVE").contains(grant.status())) {
                throw BizException.badRequest("Brand authorization status must be ACTIVE or INACTIVE");
            }
            if (!masterBrandQuery.brandExists(current.tenantId(), grant.brandId())) {
                throw BizException.notFound("Brand not found: " + grant.brandId());
            }
            List<Long> existing = storeMapper.findStoreBrandIds(
                    current.tenantId(), storeId, grant.brandId());
            if (existing.isEmpty()) {
                storeMapper.insertStoreBrand(com.baomidou.mybatisplus.core.toolkit.IdWorker.getId(),
                        current.tenantId(), storeId, grant.brandId(), grant.status(), now);
            } else {
                storeMapper.updateStoreBrandStatus(current.tenantId(), existing.getFirst(), grant.status());
            }
        }
        auditService.record("WRITE", "IAM_STORE_BRANDS_UPDATED", "STORE", storeId,
                null, null, "Store brand authorizations updated", "SUCCESS");
        return storeBrandAuthorization(storeId);
    }

    public boolean isLastActiveGroupAdmin(long tenantId, long userId) {
        Long isAdmin = roleMapper.countActiveGroupAdmin(tenantId, userId);
        if (isAdmin == null || isAdmin == 0) {
            return false;
        }
        Long others = roleMapper.countOtherActiveGroupAdmins(tenantId, userId);
        return others == null || others == 0;
    }

    private boolean containsGroupAdmin(long tenantId, List<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return false;
        }
        Long count = roleMapper.countGroupAdminByIds(tenantId, roleIds);
        return count != null && count > 0;
    }

    private Map<String, Object> requireUser(TenantContext.CurrentUser current, long userId) {
        Map<String, Object> user = userMapper.findUser(current.tenantId(), userId);
        if (user == null) {
            throw BizException.notFound("User not found");
        }
        return user;
    }

    private void requireStore(TenantContext.CurrentUser current, long storeId) {
        Long count = storeMapper.countStore(current.tenantId(), storeId);
        if (count == null || count == 0) {
            throw BizException.notFound("Store not found");
        }
    }

    private void requireAdmin(TenantContext.CurrentUser current) {
        if (!current.hasRole("GROUP_ADMIN")) {
            throw BizException.forbidden("Current role cannot manage IAM");
        }
    }

    public record StoreBrandGrant(long brandId, String status) {
    }
}
