package com.ld.cardealer.agent.oauth;

import com.ld.cardealer.agent.config.AgentProperties;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
public class OAuthDiscoveryController {

    private static final String SCOPE = "erp:l1:read";

    private final AgentProperties properties;

    public OAuthDiscoveryController(AgentProperties properties) {
        this.properties = properties;
    }

    @GetMapping("/.well-known/oauth-protected-resource")
    public ResponseEntity<Map<String, Object>> protectedResource(HttpServletRequest request) {
        if (!properties.isEnabled()) {
            return ResponseEntity.status(404).build();
        }
        String issuer = resolveIssuer(properties, request);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("resource", issuer + "/mcp");
        body.put("authorization_servers", List.of(issuer));
        body.put("scopes_supported", List.of(SCOPE));
        body.put("bearer_methods_supported", List.of("header"));
        return ResponseEntity.ok(body);
    }

    @GetMapping("/.well-known/oauth-authorization-server")
    public ResponseEntity<Map<String, Object>> authorizationServer(HttpServletRequest request) {
        if (!properties.isEnabled()) {
            return ResponseEntity.status(404).build();
        }
        String issuer = resolveIssuer(properties, request);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("issuer", issuer);
        body.put("authorization_endpoint", issuer + "/oauth/authorize");
        body.put("token_endpoint", issuer + "/oauth/token");
        body.put("revocation_endpoint", issuer + "/oauth/revoke");
        if (properties.getOauth().isDcrEnabled()) {
            body.put("registration_endpoint", issuer + "/oauth/register");
        }
        body.put("response_types_supported", List.of("code"));
        body.put("grant_types_supported", List.of("authorization_code", "refresh_token"));
        body.put("code_challenge_methods_supported", List.of("S256"));
        body.put("scopes_supported", List.of(SCOPE));
        body.put("token_endpoint_auth_methods_supported", List.of("none"));
        return ResponseEntity.ok(body);
    }

    static String resolveIssuer(AgentProperties properties, HttpServletRequest request) {
        String configured = properties.getOauth().getIssuer();
        if (configured != null && !configured.isBlank()) {
            String trimmed = configured.trim();
            while (trimmed.endsWith("/")) {
                trimmed = trimmed.substring(0, trimmed.length() - 1);
            }
            if (!trimmed.isBlank()) {
                return trimmed;
            }
        }
        String scheme = request.getScheme();
        String host = request.getServerName();
        int port = request.getServerPort();
        boolean defaultPort = ("http".equalsIgnoreCase(scheme) && port == 80)
                || ("https".equalsIgnoreCase(scheme) && port == 443);
        return defaultPort ? scheme + "://" + host : scheme + "://" + host + ":" + port;
    }
}
