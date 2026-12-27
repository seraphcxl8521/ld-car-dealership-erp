package com.ld.cardealer.agent.oauth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.agent.config.AgentProperties;
import com.ld.cardealer.agent.domain.AgtOauthGrant;
import com.ld.cardealer.agent.infrastructure.AgtOauthGrantMapper;
import com.ld.cardealer.infra.platform.TenantStatusPolicy;
import com.ld.cardealer.infra.port.AgentStoreDirectory;
import com.ld.cardealer.infra.port.HrIamLookup;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AgentTokenAuthInterceptorTest {

    private static final String SECRET = "test-agent-interceptor-secret-at-least-32-bytes";
    private static final long TENANT_ID = 1001L;
    private static final long USER_ID = 3005L;
    private static final String CLIENT_ID = "demo-mcp-client";
    private static final long GRANT_ID = 9001L;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Map<Long, AgtOauthGrant> grants = new ConcurrentHashMap<>();
    private final Map<Long, HrIamLookup.UserInfo> users = new ConcurrentHashMap<>();
    private final Map<Long, AgentStoreDirectory.UserAccess> accessByUser = new ConcurrentHashMap<>();

    private AgentProperties properties;
    private AgentJwtTokenCodec codec;
    private AgentTokenAuthInterceptor interceptor;
    private TenantStatusPolicy tenantStatusPolicy;

    @BeforeEach
    void setUp() {
        properties = new AgentProperties();
        properties.getOauth().setIssuer("https://erp.example.com");
        codec = new AgentJwtTokenCodec(SECRET);
        tenantStatusPolicy = mock(TenantStatusPolicy.class);
        when(tenantStatusPolicy.isUsable(anyLong())).thenReturn(true);
        grants.clear();
        users.clear();
        accessByUser.clear();

        AgtOauthGrant grant = new AgtOauthGrant();
        grant.setId(GRANT_ID);
        grant.setTenantId(TENANT_ID);
        grant.setUserId(USER_ID);
        grant.setClientId(CLIENT_ID);
        grant.setScopes("erp:l1:read");
        grant.setAllowedStoreIdsJson("[1101,1102]");
        grant.setStatus("ACTIVE");
        grant.setExpiresAt(LocalDateTime.now().plusDays(1));
        grants.put(GRANT_ID, grant);

        users.put(USER_ID, new HrIamLookup.UserInfo(USER_ID, TENANT_ID, "gm-a1", "张店总",
                1101L, "ACTIVE", 1));
        accessByUser.put(USER_ID, new AgentStoreDirectory.UserAccess("STORE",
                List.of("STORE_GM"), List.of(
                new AgentStoreDirectory.StoreOption(1101L, "A1", "A1 旗舰店"),
                new AgentStoreDirectory.StoreOption(1102L, "A2", "A2 城东店"))));

        AgtOauthGrantMapper grantMapper = mock(AgtOauthGrantMapper.class);
        when(grantMapper.selectById(any())).thenAnswer(invocation -> {
            Object id = invocation.getArgument(0);
            return grants.get(((Number) id).longValue());
        });
        HrIamLookup hrIamLookup = new FakeHrIamLookup();
        AgentStoreDirectory directory = new AgentStoreDirectory() {
            @Override
            public List<StoreOption> permittedStores(long tenantId, long userId, String dataScope) {
                UserAccess access = accessByUser.get(userId);
                return access == null ? List.of() : access.permittedStores();
            }

            @Override
            public UserAccess userStoreAccess(long tenantId, long userId, long storeId) {
                UserAccess access = accessByUser.get(userId);
                return access == null ? new UserAccess("SELF", List.of(), List.of()) : access;
            }
        };
        interceptor = new AgentTokenAuthInterceptor(properties, codec, grantMapper, hrIamLookup,
                directory, tenantStatusPolicy, objectMapper);
    }

    @AfterEach
    void tearDown() {
        AgentAuthContext.clear();
        TenantContext.clear();
    }

    @Test
    void missingBearerTokenReturns401WithResourceMetadataHeader() throws Exception {
        MockHttpServletRequest request = request(null);
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean passed = interceptor.preHandle(request, response, new Object());

        assertThat(passed).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader("WWW-Authenticate")).isEqualTo(
                "Bearer resource_metadata=\"https://erp.example.com/.well-known/oauth-protected-resource\"");
        JsonNode body = objectMapper.readTree(response.getContentAsString());
        assertThat(body.path("error").asText()).isEqualTo("invalid_token");
    }

    @Test
    void nonBearerHeaderAndInvalidSignatureReturn401() throws Exception {
        MockHttpServletRequest basic = request("Basic abc");
        MockHttpServletResponse basicResponse = new MockHttpServletResponse();
        assertThat(interceptor.preHandle(basic, basicResponse, new Object())).isFalse();
        assertThat(basicResponse.getStatus()).isEqualTo(401);
        assertThat(basicResponse.getHeader("WWW-Authenticate")).contains("resource_metadata=");

        MockHttpServletRequest tampered = request("Bearer not-a-jwt");
        MockHttpServletResponse tamperedResponse = new MockHttpServletResponse();
        assertThat(interceptor.preHandle(tampered, tamperedResponse, new Object())).isFalse();
        assertThat(tamperedResponse.getStatus()).isEqualTo(401);
        assertThat(tamperedResponse.getHeader("WWW-Authenticate")).contains("resource_metadata=");
    }

    @Test
    void disabledGatewayReturns503() throws Exception {
        properties.setEnabled(false);
        MockHttpServletRequest request = request("Bearer " + validToken(List.of("erp:l1:read"), List.of(1101L)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(interceptor.preHandle(request, response, new Object())).isFalse();
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(TenantContext.peek()).isNull();
        assertThat(AgentAuthContext.peek()).isNull();
    }

    @Test
    void missingRequiredScopeReturns403() throws Exception {
        MockHttpServletRequest request = request("Bearer " + validToken(List.of("other:scope"), List.of(1101L)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(interceptor.preHandle(request, response, new Object())).isFalse();
        assertThat(response.getStatus()).isEqualTo(403);
    }

    @Test
    void revokedGrantReturns401() throws Exception {
        AgtOauthGrant grant = grants.get(GRANT_ID);
        grant.setStatus("REVOKED");
        grant.setRevokedAt(LocalDateTime.now());
        MockHttpServletRequest request = request("Bearer " + validToken(List.of("erp:l1:read"), List.of(1101L)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(interceptor.preHandle(request, response, new Object())).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader("WWW-Authenticate")).contains("resource_metadata=");
        assertThat(TenantContext.peek()).isNull();
    }

    @Test
    void expiredGrantAndMismatchedOwnerReturn401() throws Exception {
        AgtOauthGrant grant = grants.get(GRANT_ID);
        grant.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        MockHttpServletResponse expiredResponse = new MockHttpServletResponse();
        assertThat(interceptor.preHandle(
                request("Bearer " + validToken(List.of("erp:l1:read"), List.of(1101L))),
                expiredResponse, new Object())).isFalse();
        assertThat(expiredResponse.getStatus()).isEqualTo(401);

        grant.setExpiresAt(LocalDateTime.now().plusDays(1));
        grant.setUserId(9999L);
        MockHttpServletResponse mismatchResponse = new MockHttpServletResponse();
        assertThat(interceptor.preHandle(
                request("Bearer " + validToken(List.of("erp:l1:read"), List.of(1101L))),
                mismatchResponse, new Object())).isFalse();
        assertThat(mismatchResponse.getStatus()).isEqualTo(401);
    }

    @Test
    void tokenVersionIncrementCutsOffImmediately() throws Exception {
        users.put(USER_ID, new HrIamLookup.UserInfo(USER_ID, TENANT_ID, "gm-a1", "张店总",
                1101L, "ACTIVE", 2));
        MockHttpServletRequest request = request("Bearer " + validToken(List.of("erp:l1:read"), List.of(1101L)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(interceptor.preHandle(request, response, new Object())).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader("WWW-Authenticate")).contains("resource_metadata=");
        assertThat(TenantContext.peek()).isNull();
    }

    @Test
    void inactiveUserReturns401() throws Exception {
        users.put(USER_ID, new HrIamLookup.UserInfo(USER_ID, TENANT_ID, "gm-a1", "张店总",
                1101L, "RESIGNED", 1));
        MockHttpServletRequest request = request("Bearer " + validToken(List.of("erp:l1:read"), List.of(1101L)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(interceptor.preHandle(request, response, new Object())).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void suspendedTenantReturns403() throws Exception {
        when(tenantStatusPolicy.isUsable(TENANT_ID)).thenReturn(false);
        MockHttpServletRequest request = request("Bearer " + validToken(List.of("erp:l1:read"), List.of(1101L)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(interceptor.preHandle(request, response, new Object())).isFalse();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("Tenant is suspended or expired");
        assertThat(TenantContext.peek()).isNull();
        assertThat(AgentAuthContext.peek()).isNull();
    }

    @Test
    void effectiveStoresAreIntersectionOfCurrentPermittedAndGrantedStores() throws Exception {
        // Employee's current permission narrowed to store 1102 only; grant allows [1101, 1102].
        accessByUser.put(USER_ID, new AgentStoreDirectory.UserAccess("STORE",
                List.of("STORE_GM"), List.of(
                new AgentStoreDirectory.StoreOption(1102L, "A2", "A2 城东店"))));
        MockHttpServletRequest request = request("Bearer " + validToken(List.of("erp:l1:read"), List.of(1101L, 1102L)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(interceptor.preHandle(request, response, new Object())).isTrue();
        TenantContext.CurrentUser current = TenantContext.require();
        assertThat(current.permittedStoreIds()).containsExactly(1102L);
        assertThat(current.currentStoreId()).isEqualTo(1102L);
        assertThat(AgentAuthContext.require().allowedStoreIds()).containsExactly(1102L);
        assertThat(AgentAuthContext.require().clientId()).isEqualTo(CLIENT_ID);
        assertThat(AgentAuthContext.require().grantId()).isEqualTo(GRANT_ID);

        interceptor.afterCompletion(request, response, new Object(), null);
        assertThat(TenantContext.peek()).isNull();
        assertThat(AgentAuthContext.peek()).isNull();
    }

    @Test
    void emptyStoreIntersectionReturns403() throws Exception {
        accessByUser.put(USER_ID, new AgentStoreDirectory.UserAccess("STORE",
                List.of("STORE_GM"), List.of(
                new AgentStoreDirectory.StoreOption(1103L, "A3", "A3 城西店"))));
        MockHttpServletRequest request = request("Bearer " + validToken(List.of("erp:l1:read"), List.of(1101L, 1102L)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(interceptor.preHandle(request, response, new Object())).isFalse();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("Agent grant has no authorized stores");
        assertThat(TenantContext.peek()).isNull();
        assertThat(AgentAuthContext.peek()).isNull();
    }

    @Test
    void validTokenInjectsAgentActorAndCleansThreadLocals() throws Exception {
        MockHttpServletRequest request = request("Bearer " + validToken(List.of("erp:l1:read"), List.of(1101L)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(interceptor.preHandle(request, response, new Object())).isTrue();
        TenantContext.CurrentUser current = TenantContext.require();
        assertThat(current.tenantId()).isEqualTo(TENANT_ID);
        assertThat(current.userId()).isEqualTo(USER_ID);
        assertThat(current.actorType()).isEqualTo("AGENT");
        assertThat(current.delegatedByUserId()).isEqualTo(USER_ID);
        assertThat(current.permittedStoreIds()).containsExactly(1101L, 1102L);
        assertThat(current.currentStoreId()).isEqualTo(1101L);
        assertThat(current.roleCodes()).containsExactly("STORE_GM");
        assertThat(AgentAuthContext.require().scopes()).containsExactly("erp:l1:read");

        interceptor.afterCompletion(request, response, new Object(), null);
        assertThat(TenantContext.peek()).isNull();
        assertThat(AgentAuthContext.peek()).isNull();
    }

    @Test
    void resourceMetadataHeaderFallsBackToRequestIssuerWhenUnconfigured() throws Exception {
        properties.getOauth().setIssuer(" ");
        MockHttpServletRequest request = request(null);
        request.setScheme("https");
        request.setServerName("mcp.local");
        request.setServerPort(8443);
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(interceptor.preHandle(request, response, new Object())).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader("WWW-Authenticate")).isEqualTo(
                "Bearer resource_metadata=\"https://mcp.local:8443/.well-known/oauth-protected-resource\"");
    }

    private MockHttpServletRequest request(String authorization) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/mcp");
        if (authorization != null) {
            request.addHeader("Authorization", authorization);
        }
        return request;
    }

    private String validToken(List<String> scopes, List<Long> allowedStoreIds) {
        return codec.issueAccessToken(TENANT_ID, USER_ID, CLIENT_ID, GRANT_ID, 1L,
                scopes, allowedStoreIds, 3600);
    }

    private class FakeHrIamLookup implements HrIamLookup {
        @Override
        public List<StoreInfo> stores(long tenantId) {
            return List.of();
        }

        @Override
        public StoreInfo store(long tenantId, long storeId) {
            return null;
        }

        @Override
        public List<UserInfo> users(long tenantId, Long storeId) {
            return new ArrayList<>(users.values());
        }

        @Override
        public UserInfo user(long tenantId, long userId) {
            return users.get(userId);
        }

        @Override
        public UserInfo createUser(long tenantId, String username, String initialPassword,
                                   String realName, long primaryStoreId, String roleCode,
                                   long scopeStoreId) {
            return null;
        }

        @Override
        public void bindUser(long tenantId, long userId, long primaryStoreId,
                             String roleCode, long scopeStoreId) {
        }

        @Override
        public void revokeSessions(long tenantId, long userId) {
        }
    }
}
