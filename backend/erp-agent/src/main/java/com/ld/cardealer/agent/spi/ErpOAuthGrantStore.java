package com.ld.cardealer.agent.spi;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.cxl.ai.copilot.oauth.model.OAuthGrant;
import com.cxl.ai.copilot.oauth.store.OAuthGrantStore;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.agent.domain.AgtOauthGrant;
import com.ld.cardealer.agent.infrastructure.AgtOauthGrantMapper;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * 将 kit OAuthGrant 模型桥接到既有 agt_oauth_grant 表。
 */
@Component
public class ErpOAuthGrantStore implements OAuthGrantStore {

    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String STATUS_REVOKED = "REVOKED";
    private static final String SCOPE_STORE = "store";

    private final AgtOauthGrantMapper grantMapper;
    private final ObjectMapper objectMapper;

    public ErpOAuthGrantStore(AgtOauthGrantMapper grantMapper, ObjectMapper objectMapper) {
        this.grantMapper = grantMapper;
        this.objectMapper = objectMapper;
    }

    @Override
    public void save(OAuthGrant grant) {
        long tenantId = Long.parseLong(grant.tenantId());
        AgtOauthGrant entity = new AgtOauthGrant();
        entity.setId(grant.id());
        entity.setTenantId(tenantId);
        entity.setUserId(Long.parseLong(grant.userId()));
        entity.setClientId(grant.clientId());
        entity.setScopes(String.join(" ", grant.scopes()));
        entity.setAllowedStoreIdsJson(writeJson(toStoreIds(grant.resourceScopes())));
        entity.setRefreshTokenHash(grant.refreshTokenHash());
        entity.setStatus(grant.status());
        entity.setExpiresAt(grant.expiresAt());
        entity.setLastUsedAt(grant.lastUsedAt());
        entity.setRevokedAt(grant.revokedAt());
        entity.setCreatedAt(grant.createdAt());
        entity.setUpdatedAt(grant.updatedAt());
        withTenantContext(tenantId, () -> {
            grantMapper.insert(entity);
            return null;
        });
    }

    @Override
    public Optional<OAuthGrant> findById(String tenantId, Long id) {
        if (tenantId == null || tenantId.isBlank() || id == null) {
            return Optional.empty();
        }
        long tenant = Long.parseLong(tenantId);
        AgtOauthGrant entity = withTenantContext(tenant, () -> grantMapper.selectOne(
                new LambdaQueryWrapper<AgtOauthGrant>()
                        .eq(AgtOauthGrant::getTenantId, tenant)
                        .eq(AgtOauthGrant::getId, id)));
        return Optional.ofNullable(entity).map(this::toRecord);
    }

    @Override
    public Optional<OAuthGrant> findByRefreshTokenHash(String hash) {
        if (hash == null || hash.isBlank()) {
            return Optional.empty();
        }
        AgtOauthGrant entity = withoutTenantContext(() -> grantMapper.selectOne(
                new LambdaQueryWrapper<AgtOauthGrant>()
                        .eq(AgtOauthGrant::getRefreshTokenHash, hash)
                        .last("LIMIT 1")));
        return Optional.ofNullable(entity).map(this::toRecord);
    }

    @Override
    public boolean rotateRefreshToken(String tenantId, Long grantId, String expectedHash, String nextHash,
                                      LocalDateTime now, LocalDateTime expiresAt) {
        if (tenantId == null || tenantId.isBlank() || grantId == null) {
            return false;
        }
        long tenant = Long.parseLong(tenantId);
        int rows = withTenantContext(tenant, () -> grantMapper.update(null,
                new UpdateWrapper<AgtOauthGrant>()
                        .eq("tenant_id", tenant)
                        .eq("id", grantId)
                        .eq("refresh_token_hash", expectedHash)
                        .eq("status", STATUS_ACTIVE)
                        .set("refresh_token_hash", nextHash)
                        .set("last_used_at", now)
                        .set("expires_at", expiresAt)
                        .set("updated_at", now)));
        return rows == 1;
    }

    @Override
    public void markRevoked(String tenantId, Long grantId, LocalDateTime revokedAt) {
        if (tenantId == null || tenantId.isBlank() || grantId == null) {
            return;
        }
        long tenant = Long.parseLong(tenantId);
        LocalDateTime effectiveRevokedAt = revokedAt == null ? LocalDateTime.now() : revokedAt;
        withTenantContext(tenant, () -> grantMapper.update(null,
                new UpdateWrapper<AgtOauthGrant>()
                        .eq("tenant_id", tenant)
                        .eq("id", grantId)
                        .set("status", STATUS_REVOKED)
                        .set("revoked_at", effectiveRevokedAt)
                        .set("updated_at", effectiveRevokedAt)));
    }

    @Override
    public void touchLastUsed(String tenantId, Long grantId, LocalDateTime usedAt) {
        if (tenantId == null || tenantId.isBlank() || grantId == null) {
            return;
        }
        long tenant = Long.parseLong(tenantId);
        LocalDateTime effectiveUsedAt = usedAt == null ? LocalDateTime.now() : usedAt;
        withTenantContext(tenant, () -> grantMapper.update(null,
                new UpdateWrapper<AgtOauthGrant>()
                        .eq("tenant_id", tenant)
                        .eq("id", grantId)
                        .set("last_used_at", effectiveUsedAt)
                        .set("updated_at", effectiveUsedAt)));
    }

    @Override
    public List<OAuthGrant> listByOwner(String tenantId, String userId) {
        if (tenantId == null || tenantId.isBlank() || userId == null || userId.isBlank()) {
            return List.of();
        }
        long tenant = Long.parseLong(tenantId);
        long owner = Long.parseLong(userId);
        List<AgtOauthGrant> rows = withTenantContext(tenant, () -> grantMapper.selectList(
                new LambdaQueryWrapper<AgtOauthGrant>()
                        .eq(AgtOauthGrant::getTenantId, tenant)
                        .eq(AgtOauthGrant::getUserId, owner)
                        .orderByDesc(AgtOauthGrant::getCreatedAt)
                        .orderByDesc(AgtOauthGrant::getId)));
        if (rows == null) {
            return List.of();
        }
        return rows.stream().map(this::toRecord).toList();
    }

    private OAuthGrant toRecord(AgtOauthGrant entity) {
        return new OAuthGrant(
                entity.getId(),
                String.valueOf(entity.getTenantId()),
                String.valueOf(entity.getUserId()),
                entity.getClientId(),
                splitScopes(entity.getScopes()),
                readResourceScopes(entity.getAllowedStoreIdsJson()),
                entity.getRefreshTokenHash(),
                entity.getStatus(),
                entity.getExpiresAt(),
                entity.getLastUsedAt(),
                entity.getRevokedAt(),
                null,
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }

    private List<String> splitScopes(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        return List.of(raw.trim().split("\\s+"));
    }

    private Map<String, List<String>> readResourceScopes(String allowedStoreIdsJson) {
        List<String> storeIds = readStringList(allowedStoreIdsJson);
        if (storeIds.isEmpty()) {
            return Map.of();
        }
        return Map.of(SCOPE_STORE, storeIds);
    }

    private List<String> readStringList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        String normalized = ErpOAuthClientStore.normalizeJsonText(json);
        if (normalized == null || normalized.isBlank()) {
            return List.of();
        }
        try {
            List<Object> parsed = objectMapper.readValue(normalized, new TypeReference<List<Object>>() { });
            if (parsed == null) {
                return List.of();
            }
            List<String> result = new ArrayList<>();
            for (Object item : parsed) {
                if (item != null) {
                    result.add(String.valueOf(item));
                }
            }
            return List.copyOf(result);
        } catch (Exception ex) {
            return List.of();
        }
    }

    private List<Long> toStoreIds(Map<String, List<String>> resourceScopes) {
        List<String> values = resourceScopes == null ? null : resourceScopes.get(SCOPE_STORE);
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        List<Long> ids = new ArrayList<>();
        for (String value : values) {
            if (value == null || value.isBlank()) {
                continue;
            }
            ids.add(Long.valueOf(value.trim()));
        }
        return ids;
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize OAuth grant metadata", ex);
        }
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

    private <T> T withoutTenantContext(Supplier<T> action) {
        TenantContext.CurrentUser previous = TenantContext.peek();
        if (previous == null) {
            return action.get();
        }
        TenantContext.clear();
        try {
            return action.get();
        } finally {
            TenantContext.set(previous);
        }
    }
}
