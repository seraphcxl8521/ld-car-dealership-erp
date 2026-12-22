package com.ld.cardealer.iam.api;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.iam.application.DefaultRoleTemplates;
import com.ld.cardealer.iam.infrastructure.IamPermissionMapper;
import com.ld.cardealer.iam.infrastructure.IamRoleMapper;
import com.ld.cardealer.iam.infrastructure.IamStoreMapper;
import com.ld.cardealer.iam.infrastructure.IamUserMapper;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Supplier;

/**
 * Tenant provisioning SPI owned by erp-iam. Other modules (erp-platform) call this
 * instead of writing sys_store / sys_role / sys_user directly.
 */
@Service
public class IamProvisioningFacade {

    public record ProvisionRequest(long tenantId, String firstStoreCode, String firstStoreName,
                                   String adminUsername, String adminPassword, String adminRealName) {
    }

    public record ProvisionResult(long storeId, long adminUserId) {
    }

    public record TenantUsage(long stores, long users) {
    }

    private final IamStoreMapper storeMapper;
    private final IamRoleMapper roleMapper;
    private final IamPermissionMapper permissionMapper;
    private final IamUserMapper userMapper;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public IamProvisioningFacade(IamStoreMapper storeMapper, IamRoleMapper roleMapper,
                                 IamPermissionMapper permissionMapper, IamUserMapper userMapper) {
        this.storeMapper = storeMapper;
        this.roleMapper = roleMapper;
        this.permissionMapper = permissionMapper;
        this.userMapper = userMapper;
    }

    @Transactional
    public ProvisionResult provision(ProvisionRequest request) {
        if (request.firstStoreCode() == null || request.firstStoreCode().isBlank()
                || request.firstStoreName() == null || request.firstStoreName().isBlank()) {
            throw BizException.badRequest("first store code and name are required");
        }
        if (request.adminUsername() == null || request.adminUsername().isBlank()
                || request.adminPassword() == null || request.adminPassword().length() < 6) {
            throw BizException.badRequest("admin username and a password of at least 6 chars are required");
        }
        return withTenantContext(request.tenantId(), () -> provisionInternal(request));
    }

    private ProvisionResult provisionInternal(ProvisionRequest request) {
        LocalDateTime now = LocalDateTime.now();
        long storeId = IdWorker.getId();
        storeMapper.insertStore(storeId, request.tenantId(), request.firstStoreCode().trim(),
                request.firstStoreName().trim(), now);

        long groupAdminRoleId = 0L;
        for (String[] template : DefaultRoleTemplates.ROLES) {
            long roleId = IdWorker.getId();
            roleMapper.insert(roleId, request.tenantId(), template[0], template[1], template[2], now);
            if ("GROUP_ADMIN".equals(template[0])) {
                groupAdminRoleId = roleId;
            }
        }
        for (String[] permission : DefaultRoleTemplates.PERMISSIONS) {
            permissionMapper.insert(IdWorker.getId(), request.tenantId(), permission[0],
                    permission[1], now);
        }

        long adminUserId = IdWorker.getId();
        String realName = request.adminRealName() == null || request.adminRealName().isBlank()
                ? request.adminUsername().trim() : request.adminRealName().trim();
        userMapper.insertProvisionedAdmin(adminUserId, request.tenantId(),
                request.adminUsername().trim(), encoder.encode(request.adminPassword()),
                realName, storeId, now);
        roleMapper.insertUserRole(IdWorker.getId(), request.tenantId(), adminUserId,
                groupAdminRoleId, 0L);
        return new ProvisionResult(storeId, adminUserId);
    }

    public TenantUsage usage(long tenantId) {
        return withTenantContext(tenantId, () -> {
            Long stores = storeMapper.countStores(tenantId);
            Long users = userMapper.countUsers(tenantId);
            return new TenantUsage(stores == null ? 0 : stores, users == null ? 0 : users);
        });
    }

    private <T> T withTenantContext(long tenantId, Supplier<T> action) {
        TenantContext.CurrentUser previous = TenantContext.peek();
        if (previous != null && previous.tenantId() == tenantId) {
            return action.get();
        }
        TenantContext.set(new TenantContext.CurrentUser(tenantId, 0L, "SYSTEM", 0L,
                List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
        try {
            return action.get();
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }
}
