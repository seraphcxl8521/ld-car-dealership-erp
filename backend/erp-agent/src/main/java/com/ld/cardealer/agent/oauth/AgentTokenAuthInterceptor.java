package com.ld.cardealer.agent.oauth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.agent.config.AgentProperties;
import com.ld.cardealer.agent.domain.AgtOauthGrant;
import com.ld.cardealer.agent.infrastructure.AgtOauthGrantMapper;
import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.platform.TenantStatusPolicy;
import com.ld.cardealer.infra.port.AgentStoreDirectory;
import com.ld.cardealer.infra.port.HrIamLookup;
import com.ld.cardealer.infra.tenant.TenantContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Component
public class AgentTokenAuthInterceptor implements HandlerInterceptor {

    private static final String REQUIRED_SCOPE = OAuthAuthorizationService.ALLOWED_SCOPE;

    private final AgentProperties properties;
    private final AgentJwtTokenCodec tokenCodec;
    private final AgtOauthGrantMapper grantMapper;
    private final HrIamLookup hrIamLookup;
    private final AgentStoreDirectory storeDirectory;
    private final TenantStatusPolicy tenantStatusPolicy;
    private final ObjectMapper objectMapper;

    public AgentTokenAuthInterceptor(AgentProperties properties,
                                     AgentJwtTokenCodec tokenCodec,
                                     AgtOauthGrantMapper grantMapper,
                                     HrIamLookup hrIamLookup,
                                     AgentStoreDirectory storeDirectory,
                                     TenantStatusPolicy tenantStatusPolicy,
                                     ObjectMapper objectMapper) {
        this.properties = properties;
        this.tokenCodec = tokenCodec;
        this.grantMapper = grantMapper;
        this.hrIamLookup = hrIamLookup;
        this.storeDirectory = storeDirectory;
        this.tenantStatusPolicy = tenantStatusPolicy;
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        if (!properties.isEnabled()) {
            writeError(response, 503, null, "Agent gateway is disabled");
            return false;
        }
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.regionMatches(true, 0, "Bearer ", 0, 7)
                || header.substring(7).isBlank()) {
            writeUnauthorized(request, response, "Missing bearer token");
            return false;
        }
        AgentJwtTokenCodec.AgentTokenClaims claims;
        try {
            claims = tokenCodec.parseAndVerify(header.substring(7).trim());
        } catch (BizException ex) {
            writeUnauthorized(request, response, ex.getMessage());
            return false;
        }
        if (!AgentJwtTokenCodec.ACTOR_AGENT.equals(claims.act())) {
            writeUnauthorized(request, response, "Token is not an Agent token");
            return false;
        }
        if (!claims.scopes().contains(REQUIRED_SCOPE)) {
            writeError(response, 403, null, "Token is missing required scope " + REQUIRED_SCOPE);
            return false;
        }
        AgtOauthGrant grant = withTenantContext(claims.tenantId(), () -> grantMapper.selectById(claims.grantId()));
        if (grant == null
                || grant.getTenantId() == null || grant.getTenantId() != claims.tenantId()
                || grant.getUserId() == null || grant.getUserId() != claims.userId()
                || !OAuthAuthorizationService.STATUS_ACTIVE.equals(grant.getStatus())
                || grant.getRevokedAt() != null
                || (grant.getExpiresAt() != null && !grant.getExpiresAt().isAfter(LocalDateTime.now()))) {
            writeUnauthorized(request, response, "Agent grant is revoked or expired");
            return false;
        }
        HrIamLookup.UserInfo user;
        try {
            user = withTenantContext(claims.tenantId(), () -> hrIamLookup.user(claims.tenantId(), claims.userId()));
        } catch (BizException ex) {
            writeUnauthorized(request, response, "User is not active or missing");
            return false;
        }
        if (user == null || !"ACTIVE".equals(user.status()) || user.tokenVersion() != claims.tokenVersion()) {
            writeUnauthorized(request, response, "User session has been revoked");
            return false;
        }
        if (!tenantStatusPolicy.isUsable(claims.tenantId())) {
            writeError(response, 403, null, "Tenant is suspended or expired");
            return false;
        }
        long baseStoreId = user.primaryStoreId() == null ? 0L : user.primaryStoreId();
        AgentStoreDirectory.UserAccess access = withTenantContext(claims.tenantId(),
                () -> storeDirectory.userStoreAccess(claims.tenantId(), claims.userId(), baseStoreId));
        Set<Long> grantedStores = readGrantedStoreIds(grant);
        List<Long> effectiveStoreIds = access.permittedStores().stream()
                .map(AgentStoreDirectory.StoreOption::id)
                .filter(grantedStores::contains)
                .distinct()
                .toList();
        if (effectiveStoreIds.isEmpty()) {
            writeError(response, 403, null, "Agent grant has no authorized stores");
            return false;
        }
        List<Long> permittedStoreIds = access.permittedStores().stream()
                .map(AgentStoreDirectory.StoreOption::id).toList();
        String dataScope = access.dataScope();
        // Narrow ALL_TENANT/REGION to the effective subset so data permission filters use the grant intersection.
        if (("ALL_TENANT".equals(dataScope) || "REGION".equals(dataScope))
                && !new java.util.HashSet<>(permittedStoreIds).equals(new java.util.HashSet<>(effectiveStoreIds))) {
            dataScope = "REGION";
        }
        TenantContext.CurrentUser baseUser = new TenantContext.CurrentUser(
                claims.tenantId(), user.id(), user.realName(), baseStoreId,
                access.roleCodes(), dataScope, "HUMAN", null, permittedStoreIds, false);
        AgentAuthContext authContext = new AgentAuthContext(
                claims.clientId(), claims.grantId(), effectiveStoreIds, claims.scopes());
        AgentAuthContext.set(authContext);
        TenantContext.set(authContext.applyTo(baseUser));
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        AgentAuthContext.clear();
        TenantContext.clear();
    }

    private Set<Long> readGrantedStoreIds(AgtOauthGrant grant) {
        Set<Long> storeIds = new LinkedHashSet<>();
        String json = OAuthAuthorizationService.normalizeJsonText(grant.getAllowedStoreIdsJson());
        if (json == null || json.isBlank()) {
            return storeIds;
        }
        try {
            List<Long> parsed = objectMapper.readValue(json,
                    objectMapper.getTypeFactory().constructCollectionType(List.class, Long.class));
            if (parsed != null) {
                parsed.stream().filter(id -> id != null && id > 0).forEach(storeIds::add);
            }
        } catch (Exception ex) {
            return Set.of();
        }
        return storeIds;
    }

    private <T> T withTenantContext(long tenantId, java.util.function.Supplier<T> action) {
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

    private void writeUnauthorized(HttpServletRequest request, HttpServletResponse response, String message)
            throws IOException {
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE,
                "Bearer resource_metadata=\"" + resolveIssuer(request)
                        + "/.well-known/oauth-protected-resource\"");
        writeError(response, 401, "invalid_token", message);
    }

    private void writeError(HttpServletResponse response, int status, String error, String message)
            throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        if (error != null) {
            objectMapper.writeValue(response.getWriter(), java.util.Map.of(
                    "error", error, "error_description", message));
        } else {
            objectMapper.writeValue(response.getWriter(), ApiResponse.error(status, message));
        }
    }

    private String resolveIssuer(HttpServletRequest request) {
        return OAuthDiscoveryController.resolveIssuer(properties, request);
    }
}
