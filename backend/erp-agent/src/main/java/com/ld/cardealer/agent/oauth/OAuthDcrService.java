package com.ld.cardealer.agent.oauth;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.agent.config.AgentProperties;
import com.ld.cardealer.agent.domain.AgtOauthClient;
import com.ld.cardealer.agent.infrastructure.AgtOauthClientMapper;
import com.ld.cardealer.common.BizException;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class OAuthDcrService {

    public static final String ALLOWED_SCOPE = "erp:l1:read";
    private static final List<String> DEFAULT_GRANT_TYPES = List.of("authorization_code", "refresh_token");
    private static final List<String> DEFAULT_RESPONSE_TYPES = List.of("code");
    private static final String DEFAULT_AUTH_METHOD = "none";

    private final AgentProperties properties;
    private final AgtOauthClientMapper clientMapper;
    private final ObjectMapper objectMapper;

    public OAuthDcrService(AgentProperties properties, AgtOauthClientMapper clientMapper,
                           ObjectMapper objectMapper) {
        this.properties = properties;
        this.clientMapper = clientMapper;
        this.objectMapper = objectMapper;
    }

    public static class DcrException extends RuntimeException {
        private final String error;

        public DcrException(String error, String message) {
            super(message);
            this.error = error;
        }

        public String error() {
            return error;
        }
    }

    public OAuthModels.DcrResponse register(Map<String, Object> body) {
        return register(parse(body));
    }

    public OAuthModels.DcrResponse register(OAuthModels.DcrRequest request) {
        if (!properties.isEnabled() || !properties.getOauth().isDcrEnabled()) {
            throw BizException.forbidden("Dynamic client registration is disabled");
        }
        List<String> redirectUris = validateRedirectUris(request.redirectUris());
        String scope = validateScope(request.scope());
        List<String> grantTypes = validateGrantTypes(request.grantTypes());
        List<String> responseTypes = validateResponseTypes(request.responseTypes());
        String authMethod = validateAuthMethod(request.tokenEndpointAuthMethod());
        String clientName = request.clientName() == null || request.clientName().isBlank()
                ? "DCR Client" : request.clientName().trim();
        if (clientName.length() > 128) {
            clientName = clientName.substring(0, 128);
        }

        String clientId = "dcr_" + IdWorker.getId();
        AgtOauthClient client = new AgtOauthClient();
        client.setId(IdWorker.getId());
        client.setTenantId(null);
        client.setClientId(clientId);
        client.setClientName(clientName);
        client.setClientType("DCR");
        client.setRedirectUrisJson(writeJson(redirectUris));
        client.setAllowedScopes(scope);
        client.setStatus("ACTIVE");
        clientMapper.insert(client);

        return new OAuthModels.DcrResponse(clientId, clientName, redirectUris, grantTypes,
                responseTypes, authMethod, scope);
    }

    public OAuthModels.DcrRequest parse(Map<String, Object> body) {
        Map<String, Object> source = body == null ? Map.of() : body;
        return new OAuthModels.DcrRequest(
                stringValue(source, "clientName", "client_name"),
                stringList(source, "redirectUris", "redirect_uris"),
                stringList(source, "grantTypes", "grant_types"),
                stringList(source, "responseTypes", "response_types"),
                stringValue(source, "tokenEndpointAuthMethod", "token_endpoint_auth_method"),
                stringValue(source, "scope"));
    }

    private String stringValue(Map<String, Object> body, String... keys) {
        for (String key : keys) {
            Object value = body.get(key);
            if (value != null) {
                return String.valueOf(value);
            }
        }
        return null;
    }

    private List<String> stringList(Map<String, Object> body, String... keys) {
        for (String key : keys) {
            Object value = body.get(key);
            if (value == null) {
                continue;
            }
            if (!(value instanceof List<?> list)) {
                throw new DcrException("invalid_client_metadata", key + " must be an array");
            }
            List<String> result = new ArrayList<>();
            for (Object item : list) {
                result.add(item == null ? null : String.valueOf(item));
            }
            return result;
        }
        return null;
    }

    private List<String> validateRedirectUris(List<String> redirectUris) {
        if (redirectUris == null || redirectUris.isEmpty()) {
            throw invalidRedirectUri("redirect_uris must not be empty");
        }
        Set<String> allowedHosts = new LinkedHashSet<>();
        for (String host : properties.getOauth().getAllowedRedirectHosts()) {
            if (host != null && !host.isBlank()) {
                allowedHosts.add(host.trim().toLowerCase(Locale.ROOT));
            }
        }
        List<String> result = new ArrayList<>();
        for (String raw : redirectUris) {
            if (raw == null || raw.isBlank()) {
                throw invalidRedirectUri("redirect_uri must not be blank");
            }
            String value = raw.trim();
            URI uri;
            try {
                uri = new URI(value);
            } catch (Exception ex) {
                throw invalidRedirectUri("redirect_uri is not a valid URI");
            }
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            String host = uri.getHost();
            if (host == null || host.isBlank() || uri.getRawUserInfo() != null
                    || uri.getRawFragment() != null) {
                throw invalidRedirectUri("redirect_uri must be an absolute URI without userinfo or fragment");
            }
            boolean local = "http".equals(scheme)
                    && ("localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host));
            boolean whitelisted = "https".equals(scheme)
                    && allowedHosts.contains(host.toLowerCase(Locale.ROOT));
            if (!local && !whitelisted) {
                throw invalidRedirectUri("redirect_uri host is not allowed");
            }
            result.add(value);
        }
        return result;
    }

    private DcrException invalidRedirectUri(String message) {
        return new DcrException("invalid_redirect_uri", message);
    }

    private String validateScope(String scope) {
        if (scope == null || scope.isBlank()) {
            return ALLOWED_SCOPE;
        }
        for (String part : scope.trim().split("\\s+")) {
            if (!ALLOWED_SCOPE.equals(part)) {
                throw new DcrException("invalid_scope", "Only erp:l1:read scope is allowed");
            }
        }
        return ALLOWED_SCOPE;
    }

    private List<String> validateGrantTypes(List<String> grantTypes) {
        if (grantTypes == null || grantTypes.isEmpty()) {
            return DEFAULT_GRANT_TYPES;
        }
        Set<String> requested = new LinkedHashSet<>(grantTypes);
        if (!DEFAULT_GRANT_TYPES.containsAll(requested)) {
            throw new DcrException("invalid_client_metadata", "Unsupported grant_types");
        }
        return List.copyOf(requested);
    }

    private List<String> validateResponseTypes(List<String> responseTypes) {
        if (responseTypes == null || responseTypes.isEmpty()) {
            return DEFAULT_RESPONSE_TYPES;
        }
        if (responseTypes.size() != 1 || !"code".equals(responseTypes.getFirst())) {
            throw new DcrException("invalid_client_metadata", "Unsupported response_types");
        }
        return DEFAULT_RESPONSE_TYPES;
    }

    private String validateAuthMethod(String authMethod) {
        if (authMethod == null || authMethod.isBlank()) {
            return DEFAULT_AUTH_METHOD;
        }
        if (!DEFAULT_AUTH_METHOD.equals(authMethod.trim())) {
            throw new DcrException("invalid_client_metadata", "Only token_endpoint_auth_method=none is supported");
        }
        return DEFAULT_AUTH_METHOD;
    }

    private String writeJson(List<String> values) {
        try {
            return objectMapper.writeValueAsString(values);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize redirect_uris", ex);
        }
    }
}
