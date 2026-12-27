package com.ld.cardealer.agent.oauth;

import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.mcp.security.AgentTokenAuthenticator;
import com.cxl.ai.copilot.oauth.autoconfigure.AgentOAuthProperties;
import com.cxl.ai.copilot.oauth.model.OAuthGrant;
import com.cxl.ai.copilot.oauth.security.AgentJwtTokenCodec;
import com.cxl.ai.copilot.oauth.store.OAuthGrantStore;
import com.ld.cardealer.assistant.spi.ErpPrincipalResolver;
import com.ld.cardealer.infra.platform.TenantStatusPolicy;
import com.ld.cardealer.infra.port.AgentStoreDirectory;
import com.ld.cardealer.infra.port.HrIamLookup;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * ERP 外部 Agent Token 鉴权器：
 * 1) 验签与过期校验；2) grant 未撤销/未过期；3) sys_user 状态与 token_version 秒级熔断；
 * 4) 租户可用性校验；5) 计算 员工当前授权门店 ∩ grant.resourceScopes.store 有效交集并收窄 superScope。
 */
@Component
public class ErpAgentTokenAuthenticator implements AgentTokenAuthenticator {

    private final AgentOAuthProperties properties;
    private final AgentJwtTokenCodec tokenCodec;
    private final OAuthGrantStore grantStore;
    private final HrIamLookup hrIamLookup;
    private final AgentStoreDirectory storeDirectory;
    private final TenantStatusPolicy tenantStatusPolicy;

    public ErpAgentTokenAuthenticator(AgentOAuthProperties properties,
                                      AgentJwtTokenCodec tokenCodec,
                                      OAuthGrantStore grantStore,
                                      HrIamLookup hrIamLookup,
                                      AgentStoreDirectory storeDirectory,
                                      TenantStatusPolicy tenantStatusPolicy) {
        this.properties = properties;
        this.tokenCodec = tokenCodec;
        this.grantStore = grantStore;
        this.hrIamLookup = hrIamLookup;
        this.storeDirectory = storeDirectory;
        this.tenantStatusPolicy = tenantStatusPolicy;
    }

    @Override
    public Optional<AuthenticatedAgent> authenticate(String bearerToken) {
        if (bearerToken == null || bearerToken.isBlank()) {
            return Optional.empty();
        }
        String trimmed = bearerToken.trim();
        try {
            AgentJwtTokenCodec.AgentTokenClaims claims = tokenCodec.parseAndVerify(trimmed);
            if (!AgentJwtTokenCodec.ACTOR_AGENT.equals(claims.act())) {
                return Optional.empty();
            }
            String requiredScope = properties.effectiveRequiredScope();
            if (!claims.scopes().contains(requiredScope)) {
                return Optional.empty();
            }
            long tenantId = Long.parseLong(claims.tenantId());
            long userId = Long.parseLong(claims.userId());

            OAuthGrant grant = grantStore.findById(claims.tenantId(), claims.grantId()).orElse(null);
            if (grant == null
                    || !claims.userId().equals(grant.userId())
                    || !claims.clientId().equals(grant.clientId())
                    || !"ACTIVE".equals(grant.status())
                    || grant.revokedAt() != null
                    || (grant.expiresAt() != null && !grant.expiresAt().isAfter(LocalDateTime.now()))) {
                return Optional.empty();
            }

            HrIamLookup.UserInfo user = withTenantContext(tenantId, () -> hrIamLookup.user(tenantId, userId));
            if (user == null || !"ACTIVE".equals(user.status())) {
                return Optional.empty();
            }
            if (tokenCodec instanceof ErpAgentJwtTokenCodec erpCodec) {
                Long tokenVersion = erpCodec.extractTokenVersion(trimmed);
                if (tokenVersion != null && user.tokenVersion() != tokenVersion) {
                    return Optional.empty();
                }
            }
            if (!tenantStatusPolicy.isUsable(tenantId)) {
                return Optional.empty();
            }

            long baseStoreId = user.primaryStoreId() == null ? 0L : user.primaryStoreId();
            AgentStoreDirectory.UserAccess access = withTenantContext(tenantId,
                    () -> storeDirectory.userStoreAccess(tenantId, userId, baseStoreId));
            Set<String> grantedStores = new LinkedHashSet<>(
                    grant.resourceScopes().getOrDefault(ErpPrincipalResolver.SCOPE_STORE, List.of()));
            List<Long> permittedStoreIds = access.permittedStores().stream()
                    .map(AgentStoreDirectory.StoreOption::id)
                    .toList();
            List<Long> effectiveStoreIds = permittedStoreIds.stream()
                    .filter(id -> grantedStores.contains(String.valueOf(id)))
                    .distinct()
                    .toList();
            if (effectiveStoreIds.isEmpty()) {
                return Optional.empty();
            }

            Set<String> authorities = new LinkedHashSet<>();
            if (access.roleCodes() != null) {
                authorities.addAll(access.roleCodes());
            }
            authorities.addAll(claims.scopes());

            Set<String> effectiveStoreStrings = new LinkedHashSet<>();
            effectiveStoreIds.forEach(id -> effectiveStoreStrings.add(String.valueOf(id)));

            boolean superScope = "ALL_TENANT".equals(access.dataScope())
                    && new HashSet<>(permittedStoreIds).equals(new HashSet<>(effectiveStoreIds));

            PrincipalContext principal = new PrincipalContext(
                    claims.tenantId(),
                    claims.userId(),
                    claims.audience(),
                    authorities,
                    Map.of(ErpPrincipalResolver.SCOPE_STORE, effectiveStoreStrings),
                    superScope,
                    PrincipalContext.ActorType.AGENT
            );
            return Optional.of(new AuthenticatedAgent(principal, claims.clientId(),
                    String.valueOf(claims.grantId())));
        } catch (RuntimeException ex) {
            return Optional.empty();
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
}
