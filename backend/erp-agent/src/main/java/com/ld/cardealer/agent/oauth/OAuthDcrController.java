package com.ld.cardealer.agent.oauth;

import com.ld.cardealer.agent.config.AgentProperties;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
public class OAuthDcrController {

    private final OAuthDcrService dcrService;
    private final AgentProperties properties;

    public OAuthDcrController(OAuthDcrService dcrService, AgentProperties properties) {
        this.dcrService = dcrService;
        this.properties = properties;
    }

    @PostMapping("/oauth/register")
    public ResponseEntity<Map<String, Object>> register(@RequestBody(required = false) Map<String, Object> body) {
        if (!properties.isEnabled() || !properties.getOauth().isDcrEnabled()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "dcr_disabled",
                            "error_description", "Dynamic client registration is disabled"));
        }
        try {
            OAuthModels.DcrResponse response = dcrService.register(body == null ? Map.of() : body);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("client_id", response.clientId());
            out.put("client_name", response.clientName());
            out.put("redirect_uris", response.redirectUris());
            out.put("grant_types", response.grantTypes());
            out.put("response_types", response.responseTypes());
            out.put("token_endpoint_auth_method", response.tokenEndpointAuthMethod());
            out.put("scope", response.scope());
            return ResponseEntity.status(HttpStatus.CREATED).body(out);
        } catch (OAuthDcrService.DcrException ex) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", ex.error(), "error_description", ex.getMessage()));
        }
    }
}
