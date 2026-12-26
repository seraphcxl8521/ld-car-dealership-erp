package com.ld.cardealer.agent.oauth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.agent.config.AgentProperties;
import com.ld.cardealer.agent.domain.AgtOauthClient;
import com.ld.cardealer.agent.domain.AgtOauthGrant;
import com.ld.cardealer.agent.infrastructure.AgtOauthClientMapper;
import com.ld.cardealer.agent.infrastructure.AgtOauthGrantMapper;
import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.security.InMemoryRateLimiter;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.http.HttpHeaders;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OAuthDiscoveryAndDcrTest {

    @AfterEach
    void clearTenantContext() {
        TenantContext.clear();
    }

    private AgentProperties props() {
        AgentProperties properties = new AgentProperties();
        properties.getOauth().setIssuer("https://erp.example.com");
        properties.getOauth().setDcrEnabled(true);
        properties.getOauth().setAllowedRedirectHosts(List.of("agent.example.com"));
        return properties;
    }

    @Test
    void discoveryEndpointsExposeConfiguredIssuerAndRfcFields() {
        AgentProperties properties = props();
        OAuthDiscoveryController controller = new OAuthDiscoveryController(properties);
        MockHttpServletRequest request = new MockHttpServletRequest();

        ResponseEntity<Map<String, Object>> resource = controller.protectedResource(request);
        assertThat(resource.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resource.getBody())
                .containsEntry("resource", "https://erp.example.com/mcp")
                .containsEntry("authorization_servers", List.of("https://erp.example.com"))
                .containsEntry("scopes_supported", List.of("erp:l1:read"))
                .containsEntry("bearer_methods_supported", List.of("header"));

        ResponseEntity<Map<String, Object>> server = controller.authorizationServer(request);
        assertThat(server.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(server.getBody())
                .containsEntry("issuer", "https://erp.example.com")
                .containsEntry("authorization_endpoint", "https://erp.example.com/oauth/authorize")
                .containsEntry("token_endpoint", "https://erp.example.com/oauth/token")
                .containsEntry("revocation_endpoint", "https://erp.example.com/oauth/revoke")
                .containsEntry("registration_endpoint", "https://erp.example.com/oauth/register")
                .containsEntry("response_types_supported", List.of("code"))
                .containsEntry("grant_types_supported", List.of("authorization_code", "refresh_token"))
                .containsEntry("code_challenge_methods_supported", List.of("S256"))
                .containsEntry("scopes_supported", List.of("erp:l1:read"))
                .containsEntry("token_endpoint_auth_methods_supported", List.of("none"));
    }

    @Test
    void discoveryDerivesIssuerFromRequestWhenUnconfiguredAndOmitsRegistrationWhenDcrDisabled() {
        AgentProperties properties = props();
        properties.getOauth().setIssuer(" ");
        properties.getOauth().setDcrEnabled(false);
        OAuthDiscoveryController controller = new OAuthDiscoveryController(properties);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setScheme("https");
        request.setServerName("mcp.local");
        request.setServerPort(8443);

        Map<String, Object> resource = controller.protectedResource(request).getBody();
        assertThat(resource)
                .containsEntry("resource", "https://mcp.local:8443/mcp")
                .containsEntry("authorization_servers", List.of("https://mcp.local:8443"));

        Map<String, Object> server = controller.authorizationServer(request).getBody();
        assertThat(server)
                .containsEntry("issuer", "https://mcp.local:8443")
                .containsEntry("token_endpoint", "https://mcp.local:8443/oauth/token")
                .doesNotContainKey("registration_endpoint");
    }

    @Test
    void discoveryReturnsNotFoundWhenAgentDisabled() {
        AgentProperties properties = props();
        properties.setEnabled(false);
        OAuthDiscoveryController controller = new OAuthDiscoveryController(properties);
        MockHttpServletRequest request = new MockHttpServletRequest();

        assertThat(controller.protectedResource(request).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(controller.authorizationServer(request).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void dcrAcceptsLocalhostAndLoopbackRedirectUrisWithSnakeCaseBody() {
        AgentProperties properties = props();
        AgtOauthClientMapper clientMapper = mock(AgtOauthClientMapper.class);
        when(clientMapper.insert(any(AgtOauthClient.class))).thenReturn(1);
        OAuthDcrService service = new OAuthDcrService(properties, clientMapper, new ObjectMapper());
        OAuthDcrController controller = new OAuthDcrController(service, properties, new InMemoryRateLimiter());

        Map<String, Object> body = Map.of(
                "client_name", "Cursor",
                "redirect_uris", List.of("http://localhost:3000/callback", "http://127.0.0.1:8081/callback",
                        "https://agent.example.com/oauth/cb"),
                "scope", "erp:l1:read");
        ResponseEntity<Map<String, Object>> response = controller.register(body, new MockHttpServletRequest());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody())
                .containsEntry("client_name", "Cursor")
                .containsEntry("redirect_uris", List.of("http://localhost:3000/callback",
                        "http://127.0.0.1:8081/callback", "https://agent.example.com/oauth/cb"))
                .containsEntry("grant_types", List.of("authorization_code", "refresh_token"))
                .containsEntry("response_types", List.of("code"))
                .containsEntry("token_endpoint_auth_method", "none")
                .containsEntry("scope", "erp:l1:read");
        assertThat(String.valueOf(response.getBody().get("client_id"))).startsWith("dcr_");

        ArgumentCaptor<AgtOauthClient> captor = ArgumentCaptor.forClass(AgtOauthClient.class);
        verify(clientMapper).insert(captor.capture());
        AgtOauthClient saved = captor.getValue();
        assertThat(saved.getClientType()).isEqualTo("DCR");
        assertThat(saved.getStatus()).isEqualTo("ACTIVE");
        assertThat(saved.getTenantId()).isNull();
        assertThat(saved.getAllowedScopes()).isEqualTo("erp:l1:read");
        assertThat(saved.getRedirectUrisJson()).contains("http://localhost:3000/callback");
    }

    @Test
    void dcrAcceptsCamelCaseBody() {
        AgentProperties properties = props();
        AgtOauthClientMapper clientMapper = mock(AgtOauthClientMapper.class);
        OAuthDcrService service = new OAuthDcrService(properties, clientMapper, new ObjectMapper());
        OAuthDcrController controller = new OAuthDcrController(service, properties, new InMemoryRateLimiter());

        ResponseEntity<Map<String, Object>> response = controller.register(Map.of(
                "clientName", "Claude Desktop",
                "redirectUris", List.of("http://localhost:6274/oauth/callback"),
                "scope", "erp:l1:read"), new MockHttpServletRequest());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).containsEntry("client_name", "Claude Desktop");
    }

    @Test
    void dcrRejectsExternalRedirectUriWithInvalidRedirectUriError() {
        AgentProperties properties = props();
        AgtOauthClientMapper clientMapper = mock(AgtOauthClientMapper.class);
        OAuthDcrService service = new OAuthDcrService(properties, clientMapper, new ObjectMapper());
        OAuthDcrController controller = new OAuthDcrController(service, properties, new InMemoryRateLimiter());

        for (String redirectUri : List.of("http://evil.example.com/callback",
                "https://evil.example.com/callback", "https://agent.example.com.evil.com/cb",
                "javascript:alert(1)", "not-a-uri")) {
            ResponseEntity<Map<String, Object>> response = controller.register(Map.of(
                    "client_name", "Bad Client",
                    "redirect_uris", List.of(redirectUri)), new MockHttpServletRequest());
            assertThat(response.getStatusCode()).as(redirectUri).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(response.getBody()).as(redirectUri).containsEntry("error", "invalid_redirect_uri");
        }
        verify(clientMapper, never()).insert(any(AgtOauthClient.class));
    }

    @Test
    void dcrRejectsEmptyRedirectUrisAndUnsupportedScope() {
        AgentProperties properties = props();
        AgtOauthClientMapper clientMapper = mock(AgtOauthClientMapper.class);
        OAuthDcrService service = new OAuthDcrService(properties, clientMapper, new ObjectMapper());

        assertThatThrownBy(() -> service.register(new OAuthModels.DcrRequest(
                "No Redirect", List.of(), null, null, null, null)))
                .isInstanceOf(OAuthDcrService.DcrException.class)
                .extracting(ex -> ((OAuthDcrService.DcrException) ex).error())
                .isEqualTo("invalid_redirect_uri");
        assertThatThrownBy(() -> service.register(new OAuthModels.DcrRequest(
                "Bad Scope", List.of("http://localhost:3000/cb"), null, null, null, "erp:l1:read erp:write")))
                .isInstanceOf(OAuthDcrService.DcrException.class)
                .extracting(ex -> ((OAuthDcrService.DcrException) ex).error())
                .isEqualTo("invalid_scope");
    }

    @Test
    void dcrReturnsForbiddenWhenDisabled() {
        AgentProperties properties = props();
        properties.getOauth().setDcrEnabled(false);
        AgtOauthClientMapper clientMapper = mock(AgtOauthClientMapper.class);
        OAuthDcrService service = new OAuthDcrService(properties, clientMapper, new ObjectMapper());
        OAuthDcrController controller = new OAuthDcrController(service, properties, new InMemoryRateLimiter());

        ResponseEntity<Map<String, Object>> response = controller.register(Map.of(
                "redirect_uris", List.of("http://localhost:3000/cb")), new MockHttpServletRequest());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThatThrownBy(() -> service.register(new OAuthModels.DcrRequest(
                "Disabled", List.of("http://localhost:3000/cb"), null, null, null, null)))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getCode())
                .isEqualTo(403);

        properties.setEnabled(false);
        properties.getOauth().setDcrEnabled(true);
        assertThat(controller.register(Map.of(), new MockHttpServletRequest()).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void dcrRateLimitsByClientIpAndReturns429WithRetryAfter() {
        AgentProperties properties = props();
        properties.getOauth().setDcrRateLimitPerMinute(2);
        properties.getOauth().setDcrRateLimitWindowSeconds(60);
        AgtOauthClientMapper clientMapper = mock(AgtOauthClientMapper.class);
        when(clientMapper.insert(any(AgtOauthClient.class))).thenReturn(1);
        OAuthDcrService service = new OAuthDcrService(properties, clientMapper, new ObjectMapper());
        OAuthDcrController controller = new OAuthDcrController(service, properties, new InMemoryRateLimiter());
        Map<String, Object> body = Map.of(
                "client_name", "Rate Limited Client",
                "redirect_uris", List.of("http://127.0.0.1:43210/callback"));

        assertThat(controller.register(body, requestFrom("203.0.113.10")).getStatusCode())
                .isEqualTo(HttpStatus.CREATED);
        assertThat(controller.register(body, requestFrom("203.0.113.10")).getStatusCode())
                .isEqualTo(HttpStatus.CREATED);
        ResponseEntity<Map<String, Object>> limited = controller.register(body, requestFrom("203.0.113.10"));
        assertThat(limited.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(limited.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isNotBlank();
        assertThat(Long.parseLong(limited.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)))
                .isGreaterThan(0L);
        assertThat(limited.getBody()).containsEntry("error", "rate_limited");
        verify(clientMapper, org.mockito.Mockito.times(2)).insert(any(AgtOauthClient.class));

        ResponseEntity<Map<String, Object>> otherIp = controller.register(body, requestFrom("203.0.113.11"));
        assertThat(otherIp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    private MockHttpServletRequest requestFrom(String ip) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(ip);
        return request;
    }

    @Test
    void grantListReturnsCurrentUsersGrantsWithClientNameAndParsedFields() {
        AgtOauthGrantMapper grantMapper = mock(AgtOauthGrantMapper.class);
        AgtOauthClientMapper clientMapper = mock(AgtOauthClientMapper.class);
        AuditService auditService = mock(AuditService.class);
        AgentGrantController controller = new AgentGrantController(
                grantMapper, clientMapper, auditService, new ObjectMapper());
        TenantContext.set(new TenantContext.CurrentUser(
                1001L, 3002L, "sales-a1", 1101L, List.of("SALES_CONSULTANT")));

        AgtOauthGrant grant = new AgtOauthGrant();
        grant.setId(9001L);
        grant.setTenantId(1001L);
        grant.setUserId(3002L);
        grant.setClientId("demo-mcp-client");
        grant.setScopes("erp:l1:read");
        grant.setAllowedStoreIdsJson("[1101,1102]");
        grant.setStatus("ACTIVE");
        grant.setCreatedAt(LocalDateTime.of(2026, 12, 26, 10, 30, 0));
        AgtOauthClient client = new AgtOauthClient();
        client.setClientId("demo-mcp-client");
        client.setClientName("Demo MCP Client");
        when(grantMapper.selectList(any())).thenReturn(List.of(grant));
        when(clientMapper.selectList(any())).thenReturn(List.of(client));

        ApiResponse<List<OAuthModels.GrantView>> response = controller.list();

        assertThat(response.code()).isZero();
        assertThat(response.data()).hasSize(1);
        OAuthModels.GrantView view = response.data().getFirst();
        assertThat(view.id()).isEqualTo(9001L);
        assertThat(view.clientId()).isEqualTo("demo-mcp-client");
        assertThat(view.clientName()).isEqualTo("Demo MCP Client");
        assertThat(view.scopes()).containsExactly("erp:l1:read");
        assertThat(view.allowedStoreIds()).containsExactly(1101L, 1102L);
        assertThat(view.status()).isEqualTo("ACTIVE");
        assertThat(view.createdAt()).isEqualTo("2026-12-26 10:30:00");
        assertThat(view.revokedAt()).isNull();
    }

    @Test
    void ownerCanRevokeOwnGrantAndAuditIsRecorded() {
        AgtOauthGrantMapper grantMapper = mock(AgtOauthGrantMapper.class);
        AgtOauthClientMapper clientMapper = mock(AgtOauthClientMapper.class);
        AuditService auditService = mock(AuditService.class);
        AgentGrantController controller = new AgentGrantController(
                grantMapper, clientMapper, auditService, new ObjectMapper());
        TenantContext.set(new TenantContext.CurrentUser(
                1001L, 3002L, "sales-a1", 1101L, List.of("SALES_CONSULTANT")));

        AgtOauthGrant grant = grant(9001L, 1001L, 3002L, "demo-mcp-client", "ACTIVE");
        AgtOauthClient client = new AgtOauthClient();
        client.setClientId("demo-mcp-client");
        client.setClientName("Demo MCP Client");
        when(grantMapper.selectById(9001L)).thenReturn(grant);
        when(clientMapper.selectOne(any())).thenReturn(client);

        ApiResponse<OAuthModels.GrantView> response = controller.revoke(9001L);

        assertThat(response.code()).isZero();
        assertThat(response.data().status()).isEqualTo("REVOKED");
        assertThat(response.data().revokedAt()).isNotNull();
        assertThat(response.data().clientName()).isEqualTo("Demo MCP Client");
        assertThat(grant.getStatus()).isEqualTo("REVOKED");
        assertThat(grant.getRevokedAt()).isNotNull();
        verify(grantMapper).updateById(grant);
        verify(auditService).record(eq("WRITE"), eq("AGENT_GRANT_REVOKED"), eq("AGT_OAUTH_GRANT"),
                eq(9001L), eq("demo-mcp-client"), isNull(), anyString(), eq("SUCCESS"));
    }

    @Test
    void nonOwnerCannotRevokeUnlessGroupAdmin() {
        AgtOauthGrantMapper grantMapper = mock(AgtOauthGrantMapper.class);
        AgtOauthClientMapper clientMapper = mock(AgtOauthClientMapper.class);
        AuditService auditService = mock(AuditService.class);
        AgentGrantController controller = new AgentGrantController(
                grantMapper, clientMapper, auditService, new ObjectMapper());

        AgtOauthGrant grant = grant(9001L, 1001L, 3002L, "demo-mcp-client", "ACTIVE");
        when(grantMapper.selectById(9001L)).thenReturn(grant);
        when(clientMapper.selectOne(any())).thenReturn(null);

        TenantContext.set(new TenantContext.CurrentUser(
                1001L, 3003L, "sales-b1", 1101L, List.of("SALES_CONSULTANT")));
        assertThatThrownBy(() -> controller.revoke(9001L))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getCode())
                .isEqualTo(403);
        verify(grantMapper, never()).updateById(any(AgtOauthGrant.class));

        TenantContext.set(new TenantContext.CurrentUser(
                1001L, 3005L, "gm-a1", 1101L, List.of("GROUP_ADMIN")));
        ApiResponse<OAuthModels.GrantView> response = controller.revoke(9001L);
        assertThat(response.data().status()).isEqualTo("REVOKED");
        verify(grantMapper).updateById(grant);
    }

    @Test
    void revokeRejectsGrantFromAnotherTenant() {
        AgtOauthGrantMapper grantMapper = mock(AgtOauthGrantMapper.class);
        AgtOauthClientMapper clientMapper = mock(AgtOauthClientMapper.class);
        AuditService auditService = mock(AuditService.class);
        AgentGrantController controller = new AgentGrantController(
                grantMapper, clientMapper, auditService, new ObjectMapper());
        TenantContext.set(new TenantContext.CurrentUser(
                1001L, 3002L, "sales-a1", 1101L, List.of("SALES_CONSULTANT")));

        when(grantMapper.selectById(9001L)).thenReturn(grant(9001L, 2002L, 3002L, "demo-mcp-client", "ACTIVE"));
        assertThatThrownBy(() -> controller.revoke(9001L))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getCode())
                .isEqualTo(404);
        verify(grantMapper, never()).updateById(any(AgtOauthGrant.class));
        verify(auditService, never()).record(anyString(), anyString(), anyString(), any(),
                any(), any(), anyString(), anyString());
    }

    private AgtOauthGrant grant(long id, long tenantId, long userId, String clientId, String status) {
        AgtOauthGrant grant = new AgtOauthGrant();
        grant.setId(id);
        grant.setTenantId(tenantId);
        grant.setUserId(userId);
        grant.setClientId(clientId);
        grant.setScopes("erp:l1:read");
        grant.setAllowedStoreIdsJson("[1101]");
        grant.setStatus(status);
        grant.setCreatedAt(LocalDateTime.of(2026, 12, 26, 10, 0, 0));
        return grant;
    }
}
