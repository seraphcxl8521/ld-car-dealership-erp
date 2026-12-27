package com.ld.cardealer.agent.oauth;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.agent.config.AgentProperties;
import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.common.BizException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
public class OAuthAuthorizationController {

    private final OAuthAuthorizationService authorizationService;
    private final AgentProperties properties;
    private final ObjectMapper objectMapper;

    public OAuthAuthorizationController(OAuthAuthorizationService authorizationService,
                                        AgentProperties properties,
                                        ObjectMapper objectMapper) {
        this.authorizationService = authorizationService;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/oauth/authorize")
    public ResponseEntity<Void> authorize(
            @RequestParam(required = false) String response_type,
            @RequestParam(required = false) String client_id,
            @RequestParam(required = false) String redirect_uri,
            @RequestParam(required = false) String scope,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String code_challenge,
            @RequestParam(required = false) String code_challenge_method,
            HttpServletRequest request) {
        if (!properties.isEnabled()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }
        if (response_type == null && request.getQueryString() != null) {
            Map<String, String> query = OAuthAuthorizationService.parseQueryString(request.getQueryString());
            response_type = query.get("response_type");
            client_id = query.get("client_id");
            redirect_uri = query.get("redirect_uri");
            scope = query.get("scope");
            state = query.get("state");
            code_challenge = query.get("code_challenge");
            code_challenge_method = query.get("code_challenge_method");
        }
        OAuthModels.AuthorizeRequest authorizeRequest = new OAuthModels.AuthorizeRequest(
                response_type, client_id, redirect_uri, scope, state, code_challenge, code_challenge_method);
        String location = authorizationService.authorizeRedirectUrl(authorizeRequest, request.getQueryString());
        return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(location)).build();
    }

    @GetMapping("/api/agent/oauth/consent-context")
    public ApiResponse<OAuthModels.ConsentContext> consentContext(
            @RequestParam String clientId,
            @RequestParam String redirectUri,
            @RequestParam(required = false) String scope,
            @RequestParam(required = false) String state) {
        return ApiResponse.ok(authorizationService.consentContext(clientId, redirectUri, scope, state));
    }

    @PostMapping("/oauth/authorize/decision")
    public ApiResponse<OAuthModels.AuthorizeDecisionResponse> decide(
            @RequestBody OAuthModels.AuthorizeDecisionRequest request) {
        return ApiResponse.ok(authorizationService.decide(request));
    }

    @PostMapping(value = "/oauth/token", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<Map<String, Object>> tokenForm(
            @RequestParam(required = false) String grant_type,
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String redirect_uri,
            @RequestParam(required = false) String client_id,
            @RequestParam(required = false) String code_verifier,
            @RequestParam(required = false) String refresh_token,
            @RequestParam(required = false) String scope,
            HttpServletRequest request) {
        Map<String, String> params = new LinkedHashMap<>();
        if (request.getParameterMap() != null) {
            request.getParameterMap().forEach((key, values) -> {
                if (values != null && values.length > 0) {
                    params.put(key, values[0]);
                }
            });
        }
        params.putIfAbsent("grant_type", grant_type);
        params.putIfAbsent("code", code);
        params.putIfAbsent("redirect_uri", redirect_uri);
        params.putIfAbsent("client_id", client_id);
        params.putIfAbsent("code_verifier", code_verifier);
        params.putIfAbsent("refresh_token", refresh_token);
        params.putIfAbsent("scope", scope);
        return executeToken(params);
    }

    @PostMapping(value = "/oauth/token", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> tokenJson(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, String> params = new LinkedHashMap<>();
        if (body != null) {
            body.forEach((key, value) -> {
                if (value != null) {
                    params.put(key, String.valueOf(value));
                }
            });
        }
        return executeToken(params);
    }

    @PostMapping(value = "/oauth/token")
    public ResponseEntity<Map<String, Object>> tokenRaw(HttpServletRequest request) {
        Map<String, String> params = new LinkedHashMap<>();
        String contentType = request.getContentType() == null ? "" : request.getContentType().toLowerCase();
        if (contentType.contains(MediaType.APPLICATION_JSON_VALUE)) {
            try {
                String body = new String(request.getInputStream().readAllBytes(),
                        java.nio.charset.StandardCharsets.UTF_8);
                if (!body.isBlank()) {
                    Map<String, Object> json = objectMapper.readValue(body, new TypeReference<>() { });
                    json.forEach((key, value) -> {
                        if (value != null) {
                            params.put(key, String.valueOf(value));
                        }
                    });
                }
            } catch (Exception ex) {
                return oauthError(HttpStatus.BAD_REQUEST, "invalid_request", "Malformed JSON body");
            }
        } else if (request.getParameterMap() != null) {
            request.getParameterMap().forEach((key, values) -> {
                if (values != null && values.length > 0) {
                    params.put(key, values[0]);
                }
            });
        }
        return executeToken(params);
    }

    @PostMapping(value = "/oauth/revoke")
    public ResponseEntity<Void> revoke(HttpServletRequest request) {
        String token = request.getParameter("token");
        String contentType = request.getContentType() == null ? "" : request.getContentType().toLowerCase();
        if (contentType.contains(MediaType.APPLICATION_JSON_VALUE)) {
            try {
                String body = new String(request.getInputStream().readAllBytes(),
                        java.nio.charset.StandardCharsets.UTF_8);
                if (!body.isBlank()) {
                    Map<String, Object> json = objectMapper.readValue(body, new TypeReference<>() { });
                    Object value = json.get("token");
                    if (value != null) {
                        token = String.valueOf(value);
                    }
                }
            } catch (Exception ignored) {
                // RFC 7009 requires 200 even for malformed revocation requests.
            }
        }
        authorizationService.revoke(token);
        return ResponseEntity.ok().build();
    }

    private ResponseEntity<Map<String, Object>> executeToken(Map<String, String> params) {
        if (!properties.isEnabled()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }
        try {
            OAuthAuthorizationService.TokenResponse response = authorizationService.token(params);
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("access_token", response.accessToken());
            body.put("token_type", response.tokenType());
            body.put("expires_in", (int) Math.min(Integer.MAX_VALUE, response.expiresIn()));
            body.put("refresh_token", response.refreshToken());
            body.put("scope", response.scope());
            return ResponseEntity.ok()
                    .header(HttpHeaders.CACHE_CONTROL, "no-store")
                    .header(HttpHeaders.PRAGMA, "no-cache")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body);
        } catch (OAuthAuthorizationService.OAuthException ex) {
            return oauthError(HttpStatus.BAD_REQUEST, ex.error(), ex.getMessage());
        } catch (BizException ex) {
            return oauthError(HttpStatus.BAD_REQUEST, "invalid_request", ex.getMessage());
        }
    }

    private ResponseEntity<Map<String, Object>> oauthError(HttpStatus status, String error,
                                                            String description) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", error);
        if (description != null && !description.isBlank()) {
            body.put("error_description", description);
        }
        return ResponseEntity.status(status)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body);
    }
}
