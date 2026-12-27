package com.ld.cardealer.agent.oauth;

import com.ld.cardealer.agent.config.AgentProperties;
import com.ld.cardealer.infra.security.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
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
    private final RateLimiter rateLimiter;

    public OAuthDcrController(OAuthDcrService dcrService, AgentProperties properties,
                              RateLimiter rateLimiter) {
        this.dcrService = dcrService;
        this.properties = properties;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping("/oauth/register")
    public ResponseEntity<Map<String, Object>> register(@RequestBody(required = false) Map<String, Object> body,
                                                        HttpServletRequest request) {
        if (!properties.isEnabled() || !properties.getOauth().isDcrEnabled()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "dcr_disabled",
                            "error_description", "Dynamic client registration is disabled"));
        }
        RateLimiter.Decision decision = rateLimiter.tryAcquire(
                "agent:dcr:ip:" + clientIp(request),
                properties.getOauth().getDcrRateLimitPerMinute(),
                properties.getOauth().getDcrRateLimitWindowSeconds());
        if (!decision.allowed()) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header(HttpHeaders.RETRY_AFTER, String.valueOf(decision.retryAfterSeconds()))
                    .body(Map.of("error", "rate_limited",
                            "error_description", "Too many client registration requests; retry after "
                                    + decision.retryAfterSeconds() + " seconds"));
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

    private String clientIp(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            String[] hops = forwarded.split(",");
            for (int i = hops.length - 1; i >= 0; i--) {
                String hop = hops[i].trim();
                if (!hop.isEmpty()) {
                    return hop;
                }
            }
        }
        String remoteAddr = request.getRemoteAddr();
        return remoteAddr == null || remoteAddr.isBlank() ? "unknown" : remoteAddr;
    }
}
