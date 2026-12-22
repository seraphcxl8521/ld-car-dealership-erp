package com.ld.cardealer.iam.application;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.iam.infrastructure.IamRoleMapper;
import com.ld.cardealer.iam.infrastructure.IamStoreMapper;
import com.ld.cardealer.iam.infrastructure.IamUserMapper;
import com.ld.cardealer.infra.port.HrIamLookup;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Service
public class HrIamLookupAdapter implements HrIamLookup {

    private final IamStoreMapper storeMapper;
    private final IamUserMapper userMapper;
    private final IamRoleMapper roleMapper;
    private final AuthService authService;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public HrIamLookupAdapter(IamStoreMapper storeMapper, IamUserMapper userMapper,
                              IamRoleMapper roleMapper, AuthService authService) {
        this.storeMapper = storeMapper;
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.authService = authService;
    }

    @Override
    public List<StoreInfo> stores(long tenantId) {
        return storeMapper.listStores(tenantId).stream().map(this::mapStore).toList();
    }

    @Override
    public StoreInfo store(long tenantId, long storeId) {
        Map<String, Object> row = storeMapper.findStore(tenantId, storeId);
        if (row == null) {
            throw BizException.notFound("Store not found");
        }
        return mapStore(row);
    }

    @Override
    public List<UserInfo> users(long tenantId, Long storeId) {
        return userMapper.listUsersByStore(tenantId, storeId).stream().map(this::mapUser).toList();
    }

    @Override
    public UserInfo user(long tenantId, long userId) {
        Map<String, Object> row = userMapper.findUser(tenantId, userId);
        if (row == null) {
            throw BizException.notFound("User not found");
        }
        return mapUser(row);
    }

    @Override
    @Transactional
    public UserInfo createUser(long tenantId, String username, String initialPassword,
                               String realName, long primaryStoreId, String roleCode,
                               long scopeStoreId) {
        Long exists = userMapper.countByUsername(tenantId, username);
        if (exists != null && exists > 0) {
            throw BizException.conflict("Username already exists: " + username);
        }
        long userId = IdWorker.getId();
        LocalDateTime now = LocalDateTime.now();
        userMapper.insert(userId, tenantId, username, encoder.encode(initialPassword), realName,
                primaryStoreId, now);
        assignRole(tenantId, userId, roleCode == null || roleCode.isBlank() ? "SALES_CONSULTANT" : roleCode,
                scopeStoreId > 0 ? scopeStoreId : primaryStoreId);
        return user(tenantId, userId);
    }

    @Override
    @Transactional
    public void bindUser(long tenantId, long userId, long primaryStoreId, String roleCode,
                         long scopeStoreId) {
        UserInfo existing = user(tenantId, userId);
        userMapper.updatePrimaryStore(tenantId, userId, primaryStoreId, LocalDateTime.now());
        if (roleCode != null && !roleCode.isBlank()) {
            assignRole(tenantId, existing.id(), roleCode, scopeStoreId > 0 ? scopeStoreId : primaryStoreId);
        }
    }

    @Override
    public void revokeSessions(long tenantId, long userId) {
        authService.revokeUserTokens(tenantId, userId);
    }

    private void assignRole(long tenantId, long userId, String roleCode, long scopeStoreId) {
        List<Long> roles = roleMapper.roleIdsByCode(tenantId, roleCode);
        if (roles.isEmpty()) {
            throw BizException.conflict("Role not found: " + roleCode);
        }
        Long existing = roleMapper.countUserRole(tenantId, userId, roles.getFirst(), scopeStoreId);
        if (existing != null && existing > 0) {
            return;
        }
        roleMapper.insertUserRoleWithTimestamps(IdWorker.getId(), tenantId, userId,
                roles.getFirst(), scopeStoreId, LocalDateTime.now());
    }

    private StoreInfo mapStore(Map<String, Object> row) {
        return new StoreInfo(((Number) row.get("id")).longValue(),
                String.valueOf(row.get("store_code")),
                String.valueOf(row.get("store_name")),
                String.valueOf(row.get("status")));
    }

    private UserInfo mapUser(Map<String, Object> row) {
        return new UserInfo(((Number) row.get("id")).longValue(),
                ((Number) row.get("tenant_id")).longValue(),
                String.valueOf(row.get("username")),
                row.get("real_name") == null ? null : String.valueOf(row.get("real_name")),
                row.get("primary_store_id") == null ? null
                        : ((Number) row.get("primary_store_id")).longValue(),
                String.valueOf(row.get("status")),
                row.get("token_version") == null ? 0
                        : ((Number) row.get("token_version")).intValue());
    }
}
