package com.ld.cardealer.agent.oauth;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.agent.config.AgentProperties;
import com.ld.cardealer.agent.domain.AgtOauthClient;
import com.ld.cardealer.agent.domain.AgtOauthGrant;
import com.ld.cardealer.agent.infrastructure.AgtOauthClientMapper;
import com.ld.cardealer.agent.infrastructure.AgtOauthGrantMapper;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.port.AgentStoreDirectory;
import com.ld.cardealer.infra.port.HrIamLookup;
import com.ld.cardealer.infra.security.SecurityStateStore;
import com.ld.cardealer.infra.tenant.TenantBrandingQuery;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class OAuthAuthorizationService {

    public static final String ALLOWED_SCOPE = "erp:l1:read";
    public static final String AUTHORIZATION_CODE_GRANT = "authorization_code";
    public static final String REFRESH_TOKEN_GRANT = "refresh_token";
    public static final String STATUS_ACTIVE = "ACTIVE";
    public static final String STATUS_REVOKED = "REVOKED";
    public static final Duration AUTH_CODE_TTL = Duration.ofSeconds(60);
    private static final String AUTH_CODE_PREFIX = "oauth:code:";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern LOOPBACK_PORT_WILDCARD = Pattern.compile(
            "^http://(localhost|127\\.0\\.0\\.1):\\*(/[^?#]*)?$", Pattern.CASE_INSENSITIVE);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public static class OAuthException extends RuntimeException {
        private final String error;

        public OAuthException(String error, String message) {
            super(message);
            this.error = error;
        }

        public String error() {
            return error;
        }
    }

    public record TokenResponse(
            String accessToken,
            String tokenType,
            long expiresIn,
            String refreshToken,
            String scope
    ) {
    }

    private record AuthCodePayload(
            long tenantId,
            long userId,
            String clientId,
            String redirectUri,
            String codeChallenge,
            List<String> scopes,
            List<Long> allowedStoreIds
    ) {
    }

    private final AgentProperties properties;
    private final AgtOauthClientMapper clientMapper;
    private final AgtOauthGrantMapper grantMapper;
    private final SecurityStateStore securityStateStore;
    private final AgentStoreDirectory agentStoreDirectory;
    private final HrIamLookup hrIamLookup;
    private final TenantBrandingQuery tenantBrandingQuery;
    private final AgentJwtTokenCodec tokenCodec;

    public OAuthAuthorizationService(AgentProperties properties,
                                     AgtOauthClientMapper clientMapper,
                                     AgtOauthGrantMapper grantMapper,
                                     SecurityStateStore securityStateStore,
                                     AgentStoreDirectory agentStoreDirectory,
                                     HrIamLookup hrIamLookup,
                                     TenantBrandingQuery tenantBrandingQuery,
                                     AgentJwtTokenCodec tokenCodec) {
        this.properties = properties;
        this.clientMapper = clientMapper;
        this.grantMapper = grantMapper;
        this.securityStateStore = securityStateStore;
        this.agentStoreDirectory = agentStoreDirectory;
        this.hrIamLookup = hrIamLookup;
        this.tenantBrandingQuery = tenantBrandingQuery;
        this.tokenCodec = tokenCodec;
    }

    public String authorizeRedirectUrl(OAuthModels.AuthorizeRequest request) {
        validateAuthorizeRequest(request);
        return authorizeRedirectUrl(request, null);
    }

    public String authorizeRedirectUrl(OAuthModels.AuthorizeRequest request, String rawQuery) {
        validateAuthorizeRequest(request);
        if (rawQuery != null && !rawQuery.isBlank()) {
            return "/oauth/consent?" + rawQuery;
        }
        Map<String, String> params = new LinkedHashMap<>();
        params.put("response_type", request.responseType().trim());
        params.put("client_id", request.clientId().trim());
        params.put("redirect_uri", request.redirectUri().trim());
        if (request.scope() != null && !request.scope().isBlank()) {
            params.put("scope", request.scope().trim());
        }
        if (request.state() != null) {
            params.put("state", request.state());
        }
        params.put("code_challenge", request.codeChallenge().trim());
        params.put("code_challenge_method", request.codeChallengeMethod().trim());
        return "/oauth/consent?" + encodeParams(params);
    }

    public OAuthModels.ConsentContext consentContext(String clientId, String redirectUri,
                                                      String scope, String state) {
        TenantContext.CurrentUser current = TenantContext.require();
        AgtOauthClient client = requireActiveClient(clientId);
        requireClientBelongsToTenant(client, current.tenantId());
        validateRedirectUri(client, redirectUri);
        List<String> scopes = validateRequestedScope(scope);
        validateClientAllowsScopes(client, scopes);
        List<OAuthModels.StoreOption> stores = permittedStoreOptions(current);
        List<Long> defaultStoreIds = stores.stream().map(OAuthModels.StoreOption::id).toList();
        String tenantName = tenantBrandingQuery.branding(current.tenantId()).tenantName();
        return new OAuthModels.ConsentContext(client.getClientId(), client.getClientName(),
                tenantName, scopes, stores, defaultStoreIds, state, redirectUri);
    }

    public OAuthModels.AuthorizeDecisionResponse decide(OAuthModels.AuthorizeDecisionRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (request == null) {
            throw BizException.badRequest("Authorize decision request is required");
        }
        AgtOauthClient client = requireActiveClient(request.clientId());
        requireClientBelongsToTenant(client, current.tenantId());
        validateRedirectUri(client, request.redirectUri());
        if (!request.approved()) {
            String redirectUrl = appendQuery(request.redirectUri(), Map.of(
                    "error", "access_denied",
                    "error_description", "User denied the authorization request",
                    "state", request.state() == null ? "" : request.state()));
            return new OAuthModels.AuthorizeDecisionResponse(false, redirectUrl, null,
                    request.state(), "access_denied", "User denied the authorization request");
        }
        validateCodeChallenge(request.codeChallenge(), request.codeChallengeMethod());
        List<String> scopes = validateRequestedScope(request.scope());
        validateClientAllowsScopes(client, scopes);
        List<Long> allowedStoreIds = validateAllowedStoreIds(current, request.allowedStoreIds());
        String code = randomToken(32);
        AuthCodePayload payload = new AuthCodePayload(current.tenantId(), current.userId(),
                client.getClientId(), request.redirectUri().trim(), request.codeChallenge().trim(),
                scopes, allowedStoreIds);
        securityStateStore.putState(AUTH_CODE_PREFIX + code, writeJson(payload), AUTH_CODE_TTL);
        String redirectUrl = appendQuery(request.redirectUri(), Map.of(
                "code", code,
                "state", request.state() == null ? "" : request.state()));
        return new OAuthModels.AuthorizeDecisionResponse(true, redirectUrl, code,
                request.state(), null, null);
    }

    public TokenResponse token(Map<String, String> params) {
        String grantType = value(params, "grant_type");
        if (AUTHORIZATION_CODE_GRANT.equals(grantType)) {
            return exchangeAuthorizationCode(params);
        }
        if (REFRESH_TOKEN_GRANT.equals(grantType)) {
            return rotateRefreshToken(params);
        }
        throw new OAuthException("unsupported_grant_type", "Unsupported grant_type");
    }

    public void revoke(String token) {
        if (token == null || token.isBlank()) {
            return;
        }
        String trimmed = token.trim();
        if (isJwt(trimmed)) {
            try {
                AgentJwtTokenCodec.AgentTokenClaims claims = tokenCodec.parseAndVerify(trimmed);
                withTenantContext(claims.tenantId(), () -> {
                    AgtOauthGrant grant = grantMapper.selectById(claims.grantId());
                    if (grant != null && grant.getTenantId() != null
                            && grant.getTenantId() == claims.tenantId()
                            && !STATUS_REVOKED.equals(grant.getStatus())) {
                        markRevoked(grant);
                    }
                    return null;
                });
            } catch (RuntimeException ignored) {
                // RFC 7009: invalid or already expired tokens still return 200.
            }
            return;
        }
        String hash = sha256Hex(trimmed);
        AgtOauthGrant grant = findGrantByRefreshHashAnyTenant(hash);
        if (grant != null && !STATUS_REVOKED.equals(grant.getStatus())) {
            withTenantContext(grant.getTenantId(), () -> {
                markRevoked(grant);
                return null;
            });
        }
    }

    private TokenResponse exchangeAuthorizationCode(Map<String, String> params) {
        String code = value(params, "code");
        String clientId = value(params, "client_id");
        String redirectUri = value(params, "redirect_uri");
        String codeVerifier = value(params, "code_verifier");
        if (code == null || code.isBlank()) {
            throw new OAuthException("invalid_grant", "code is required");
        }
        if (codeVerifier == null || codeVerifier.isBlank()) {
            throw new OAuthException("invalid_grant", "code_verifier is required");
        }
        String raw = securityStateStore.consumeState(AUTH_CODE_PREFIX + code);
        if (raw == null) {
            throw new OAuthException("invalid_grant", "Authorization code is invalid or expired");
        }
        AuthCodePayload payload = readAuthCode(raw);
        if (!Objects.equals(payload.clientId(), clientId)
                || !Objects.equals(payload.redirectUri(), redirectUri)) {
            throw new OAuthException("invalid_grant", "client_id or redirect_uri mismatch");
        }
        if (!MessageDigest.isEqual(
                s256(codeVerifier).getBytes(StandardCharsets.UTF_8),
                payload.codeChallenge().getBytes(StandardCharsets.UTF_8))) {
            throw new OAuthException("invalid_grant", "PKCE code_verifier does not match code_challenge");
        }
        try {
            AgtOauthClient client = requireActiveClient(payload.clientId());
            requireClientBelongsToTenant(client, payload.tenantId());
            validateRedirectUri(client, payload.redirectUri());
        } catch (BizException ex) {
            throw new OAuthException("invalid_grant", ex.getMessage());
        }
        HrIamLookup.UserInfo user = requireActiveUser(payload.tenantId(), payload.userId());
        LocalDateTime now = LocalDateTime.now();
        AgtOauthGrant grant = new AgtOauthGrant();
        grant.setId(IdWorker.getId());
        grant.setTenantId(payload.tenantId());
        grant.setUserId(payload.userId());
        grant.setClientId(payload.clientId());
        grant.setScopes(String.join(" ", payload.scopes()));
        grant.setAllowedStoreIdsJson(writeJson(payload.allowedStoreIds()));
        grant.setStatus(STATUS_ACTIVE);
        grant.setLastUsedAt(now);
        grant.setExpiresAt(now.plusSeconds(properties.getOauth().getRefreshTokenTtlSeconds()));
        String refreshToken = refreshToken(grant.getId(), user.tokenVersion());
        grant.setRefreshTokenHash(sha256Hex(refreshToken));
        withTenantContext(payload.tenantId(), () -> {
            grantMapper.insert(grant);
            return null;
        });
        return issueTokens(grant, user.tokenVersion(), payload.scopes(), payload.allowedStoreIds(),
                refreshToken);
    }

    private TokenResponse rotateRefreshToken(Map<String, String> params) {
        String refreshToken = value(params, "refresh_token");
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new OAuthException("invalid_grant", "refresh_token is required");
        }
        String hash = sha256Hex(refreshToken);
        AgtOauthGrant grant = findGrantByRefreshHashAnyTenant(hash);
        if (grant == null) {
            throw new OAuthException("invalid_grant", "Refresh token is invalid or already rotated");
        }
        LocalDateTime now = LocalDateTime.now();
        if (!STATUS_ACTIVE.equals(grant.getStatus()) || grant.getRevokedAt() != null
                || (grant.getExpiresAt() != null && !grant.getExpiresAt().isAfter(now))) {
            throw new OAuthException("invalid_grant", "Refresh token is revoked or expired");
        }
        String clientId = value(params, "client_id");
        if (clientId != null && !clientId.isBlank() && !clientId.equals(grant.getClientId())) {
            throw new OAuthException("invalid_grant", "client_id mismatch");
        }
        HrIamLookup.UserInfo user = requireActiveUser(grant.getTenantId(), grant.getUserId());
        Long authorizedTokenVersion = refreshTokenVersion(refreshToken);
        if (authorizedTokenVersion != null && authorizedTokenVersion != user.tokenVersion()) {
            throw new OAuthException("invalid_grant", "User token version has changed; re-authorization required");
        }
        String nextRefreshToken = refreshToken(grant.getId(), user.tokenVersion());
        String nextHash = sha256Hex(nextRefreshToken);
        List<String> scopes = splitScopes(grant.getScopes());
        List<Long> allowedStoreIds = readLongList(grant.getAllowedStoreIdsJson());
        Boolean rotated = withTenantContext(grant.getTenantId(), () -> {
            AgtOauthGrant update = new AgtOauthGrant();
            update.setId(grant.getId());
            update.setRefreshTokenHash(nextHash);
            update.setLastUsedAt(now);
            update.setExpiresAt(now.plusSeconds(properties.getOauth().getRefreshTokenTtlSeconds()));
            int rows = grantMapper.update(update, new QueryWrapper<AgtOauthGrant>()
                    .eq("id", grant.getId())
                    .eq("tenant_id", grant.getTenantId())
                    .eq("refresh_token_hash", hash)
                    .eq("status", STATUS_ACTIVE));
            return rows == 1;
        });
        if (!Boolean.TRUE.equals(rotated)) {
            throw new OAuthException("invalid_grant", "Refresh token has already been used");
        }
        grant.setRefreshTokenHash(nextHash);
        return issueTokens(grant, user.tokenVersion(), scopes, allowedStoreIds, nextRefreshToken);
    }

    private TokenResponse issueTokens(AgtOauthGrant grant, long tokenVersion,
                                      List<String> scopes, List<Long> allowedStoreIds,
                                      String refreshToken) {
        long ttlSeconds = Math.max(1, properties.getOauth().getAccessTokenTtlSeconds());
        String accessToken = tokenCodec.issueAccessToken(grant.getTenantId(), grant.getUserId(),
                grant.getClientId(), grant.getId(), tokenVersion, scopes, allowedStoreIds, ttlSeconds);
        return new TokenResponse(accessToken, "Bearer", ttlSeconds, refreshToken,
                String.join(" ", scopes));
    }

    private void markRevoked(AgtOauthGrant grant) {
        AgtOauthGrant update = new AgtOauthGrant();
        update.setId(grant.getId());
        update.setStatus(STATUS_REVOKED);
        update.setRevokedAt(LocalDateTime.now());
        grantMapper.updateById(update);
    }

    private AgtOauthGrant findGrantByRefreshHashAnyTenant(String hash) {
        if (hash == null || hash.isBlank()) {
            return null;
        }
        Long tenantId = grantTenantByRefreshHash(hash);
        if (tenantId == null) {
            return null;
        }
        return withTenantContext(tenantId, () -> grantMapper.selectOne(
                new QueryWrapper<AgtOauthGrant>()
                        .eq("tenant_id", tenantId)
                        .eq("refresh_token_hash", hash)
                        .last("LIMIT 1")));
    }

    private Long grantTenantByRefreshHash(String hash) {
        List<AgtOauthGrant> grants = grantMapper.selectList(new QueryWrapper<AgtOauthGrant>()
                .select("tenant_id")
                .eq("refresh_token_hash", hash)
                .last("LIMIT 1"));
        if (grants == null || grants.isEmpty()) {
            return null;
        }
        return grants.getFirst().getTenantId();
    }

    private void validateAuthorizeRequest(OAuthModels.AuthorizeRequest request) {
        if (request == null) {
            throw BizException.badRequest("Authorize request is required");
        }
        if (!"code".equals(trim(request.responseType()))) {
            throw BizException.badRequest("response_type must be code");
        }
        AgtOauthClient client = requireActiveClient(request.clientId());
        validateRedirectUri(client, request.redirectUri());
        validateCodeChallenge(request.codeChallenge(), request.codeChallengeMethod());
        List<String> scopes = validateRequestedScope(request.scope());
        validateClientAllowsScopes(client, scopes);
    }

    private AgtOauthClient requireActiveClient(String clientId) {
        if (clientId == null || clientId.isBlank()) {
            throw BizException.badRequest("client_id is required");
        }
        AgtOauthClient client = clientMapper.selectOne(new QueryWrapper<AgtOauthClient>()
                .eq("client_id", clientId.trim())
                .last("LIMIT 1"));
        if (client == null || !STATUS_ACTIVE.equals(client.getStatus())) {
            throw BizException.badRequest("Unknown or inactive client_id");
        }
        return client;
    }

    private void validateRedirectUri(AgtOauthClient client, String redirectUri) {
        if (redirectUri == null || redirectUri.isBlank()) {
            throw BizException.badRequest("redirect_uri is required");
        }
        String candidate = redirectUri.trim();
        URI uri;
        try {
            uri = new URI(candidate);
        } catch (Exception ex) {
            throw BizException.badRequest("redirect_uri is not a valid URI");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        String host = uri.getHost();
        if (host == null || host.isBlank() || uri.getRawUserInfo() != null
                || uri.getRawFragment() != null || !List.of("http", "https").contains(scheme)) {
            throw BizException.badRequest("redirect_uri is not allowed");
        }
        List<String> allowed = readStringList(client.getRedirectUrisJson());
        for (String pattern : allowed) {
            if (redirectMatches(pattern, candidate, uri)) {
                return;
            }
        }
        throw BizException.badRequest("redirect_uri is not allowed for this client");
    }

    private boolean redirectMatches(String pattern, String candidate, URI candidateUri) {
        if (pattern == null || pattern.isBlank()) {
            return false;
        }
        String allowed = pattern.trim();
        if (allowed.equals(candidate)) {
            return true;
        }
        if ("*".equals(allowed)) {
            return true;
        }
        Matcher wildcard = LOOPBACK_PORT_WILDCARD.matcher(allowed);
        if (wildcard.matches()) {
            String expectedHost = wildcard.group(1).toLowerCase();
            String expectedPath = wildcard.group(2) == null ? "" : wildcard.group(2);
            String candidateHost = candidateUri.getScheme() + "://" + candidateUri.getHost();
            String candidatePath = candidateUri.getRawPath() == null ? "" : candidateUri.getRawPath();
            return ("http://" + expectedHost).equalsIgnoreCase(candidateHost)
                    && candidateUri.getPort() >= 0
                    && (expectedPath.isEmpty() || expectedPath.equals(candidatePath));
        }
        if (allowed.contains("*")) {
            String regex = Pattern.quote(allowed).replace("\\*", "\\E.*\\Q");
            return Pattern.compile("^" + regex + "$").matcher(candidate).matches();
        }
        return false;
    }

    private void validateCodeChallenge(String codeChallenge, String codeChallengeMethod) {
        if (codeChallenge == null || codeChallenge.isBlank()) {
            throw BizException.badRequest("code_challenge is required");
        }
        if (!"S256".equals(trim(codeChallengeMethod))) {
            throw BizException.badRequest("code_challenge_method must be S256");
        }
    }

    private List<String> validateRequestedScope(String scope) {
        if (scope == null || scope.isBlank()) {
            return List.of(ALLOWED_SCOPE);
        }
        List<String> parts = splitScopes(scope);
        if (parts.isEmpty() || parts.stream().anyMatch(part -> !ALLOWED_SCOPE.equals(part))) {
            throw BizException.badRequest("Only erp:l1:read scope is allowed");
        }
        return List.copyOf(new LinkedHashSet<>(parts));
    }

    private void validateClientAllowsScopes(AgtOauthClient client, List<String> scopes) {
        Set<String> allowed = new LinkedHashSet<>(splitScopes(client.getAllowedScopes()));
        if (!allowed.containsAll(scopes)) {
            throw BizException.badRequest("Requested scope is not allowed for this client");
        }
    }

    private List<Long> validateAllowedStoreIds(TenantContext.CurrentUser current, List<Long> requested) {
        if (requested == null || requested.isEmpty()) {
            throw BizException.badRequest("At least one allowedStoreId is required");
        }
        Set<Long> permitted = permittedStoreOptions(current).stream()
                .map(OAuthModels.StoreOption::id)
                .collect(Collectors.toSet());
        List<Long> normalized = new ArrayList<>(new LinkedHashSet<>(requested));
        for (Long storeId : normalized) {
            if (storeId == null || !permitted.contains(storeId)) {
                throw BizException.forbidden("Requested store is outside the current user's permitted stores");
            }
        }
        return List.copyOf(normalized);
    }

    private List<OAuthModels.StoreOption> permittedStoreOptions(TenantContext.CurrentUser current) {
        return agentStoreDirectory.permittedStores(current.tenantId(), current.userId(),
                        current.dataScope()).stream()
                .map(store -> new OAuthModels.StoreOption(store.id(), store.storeCode(), store.storeName()))
                .toList();
    }

    private HrIamLookup.UserInfo requireActiveUser(long tenantId, long userId) {
        HrIamLookup.UserInfo user;
        try {
            user = withTenantContext(tenantId, () -> hrIamLookup.user(tenantId, userId));
        } catch (BizException ex) {
            throw new OAuthException("invalid_grant", "User is not active or missing");
        }
        if (user == null || !"ACTIVE".equals(user.status())) {
            throw new OAuthException("invalid_grant", "User is not active");
        }
        return user;
    }

    private void requireClientBelongsToTenant(AgtOauthClient client, long tenantId) {
        if (client.getTenantId() != null && client.getTenantId() != tenantId) {
            throw BizException.badRequest("client_id is not registered for this tenant");
        }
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

    private AuthCodePayload readAuthCode(String raw) {
        try {
            return JSON.readValue(raw, AuthCodePayload.class);
        } catch (Exception ex) {
            throw new OAuthException("invalid_grant", "Authorization code payload is invalid");
        }
    }

    private List<String> readStringList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        String normalized = normalizeJsonText(json);
        if (normalized == null || normalized.isBlank()) {
            return List.of();
        }
        try {
            return JSON.readValue(normalized, new TypeReference<List<String>>() { });
        } catch (Exception ex) {
            return List.of();
        }
    }

    private List<Long> readLongList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        String normalized = normalizeJsonText(json);
        if (normalized == null || normalized.isBlank()) {
            return List.of();
        }
        try {
            return JSON.readValue(normalized, new TypeReference<List<Long>>() { });
        } catch (Exception ex) {
            return List.of();
        }
    }

    private String normalizeJsonText(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            return trimmed;
        }
        if (trimmed.startsWith("\"")) {
            try {
                String unquoted = JSON.readValue(trimmed, String.class);
                if (unquoted != null) {
                    return unquoted.trim();
                }
            } catch (Exception ignored) {
                // Fall through to raw text.
            }
        }
        byte[] bytes = trimmed.getBytes(StandardCharsets.ISO_8859_1);
        if (bytes.length > 0 && (bytes[0] == '[' || bytes[0] == '{')) {
            return new String(bytes, StandardCharsets.UTF_8);
        }
        return trimmed;
    }

    private String writeJson(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize OAuth payload", ex);
        }
    }

    private String appendQuery(String baseUrl, Map<String, String> params) {
        StringBuilder out = new StringBuilder(baseUrl);
        char separator = baseUrl.contains("?") ? '&' : '?';
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (entry.getValue() == null || entry.getValue().isEmpty()) {
                continue;
            }
            out.append(separator)
                    .append(encode(entry.getKey()))
                    .append('=')
                    .append(encode(entry.getValue()));
            separator = '&';
        }
        return out.toString();
    }

    private String encodeParams(Map<String, String> params) {
        return params.entrySet().stream()
                .filter(entry -> entry.getValue() != null && !entry.getValue().isEmpty())
                .map(entry -> encode(entry.getKey()) + "=" + encode(entry.getValue()))
                .collect(Collectors.joining("&"));
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    public static Map<String, String> parseQueryString(String rawQuery) {
        Map<String, String> params = new LinkedHashMap<>();
        if (rawQuery == null || rawQuery.isBlank()) {
            return params;
        }
        for (String pair : rawQuery.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            int idx = pair.indexOf('=');
            String key = idx < 0 ? pair : pair.substring(0, idx);
            String value = idx < 0 ? "" : pair.substring(idx + 1);
            params.putIfAbsent(URLDecoder.decode(key, StandardCharsets.UTF_8),
                    URLDecoder.decode(value, StandardCharsets.UTF_8));
        }
        return params;
    }

    private String value(Map<String, String> params, String key) {
        if (params == null) {
            return null;
        }
        String value = params.get(key);
        return value == null ? null : value.trim();
    }

    private String trim(String value) {
        return value == null ? null : value.trim();
    }

    private boolean isJwt(String token) {
        return token.split("\\.").length == 3;
    }

    private List<String> splitScopes(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        return List.of(raw.trim().split("\\s+"));
    }

    private String randomToken(int bytes) {
        byte[] buffer = new byte[bytes];
        SECURE_RANDOM.nextBytes(buffer);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buffer);
    }

    private String refreshToken(long grantId, long tokenVersion) {
        return grantId + "_" + tokenVersion + "_" + randomToken(48);
    }

    private Long refreshTokenVersion(String refreshToken) {
        if (refreshToken == null) {
            return null;
        }
        String[] parts = refreshToken.split("_", 3);
        if (parts.length < 3) {
            return null;
        }
        try {
            return Long.parseLong(parts[1]);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String s256(String codeVerifier) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(digest.digest(codeVerifier.getBytes(StandardCharsets.US_ASCII)));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to compute PKCE challenge", ex);
        }
    }

    private String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to hash token", ex);
        }
    }

}
