package com.ld.cardealer.bootstrap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.cxl.ai.copilot.oauth.security.AgentJwtTokenCodec;
import com.ld.cardealer.bootstrap.config.SeedPasswords;
import com.ld.cardealer.iam.application.AuthService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@SpringBootTest(properties = "cxl.ai.mcp.resource-metadata-url=${cxl.ai.oauth.issuer}/.well-known/oauth-protected-resource")
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class AgentOAuthIntegrationTest {

    private static final String SCOPE = "erp:l1:read";
    private static final String ABSOLUTE_RESOURCE_METADATA_HEADER =
            "^Bearer resource_metadata=\"https?://[^\"]+/\\.well-known/oauth-protected-resource\"$";
    private static final long TENANT_ID = 1001L;
    private static final long GM_USER_ID = 3005L;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private AuthService authService;
    @Autowired
    private AgentJwtTokenCodec agentJwtTokenCodec;

    private final Set<String> createdClientIds = new LinkedHashSet<>();
    private final Set<Long> createdGrantIds = new LinkedHashSet<>();

    @AfterEach
    void cleanUpCreatedGrantsAndClients() {
        for (Long grantId : createdGrantIds) {
            jdbcTemplate.update("""
                    DELETE FROM sys_audit_log
                    WHERE tenant_id = ? AND action = 'AGENT_GRANT_REVOKED' AND target_id = ?
                    """, TENANT_ID, grantId);
            jdbcTemplate.update("DELETE FROM agt_oauth_grant WHERE id = ?", grantId);
        }
        for (String clientId : createdClientIds) {
            jdbcTemplate.update("DELETE FROM agt_oauth_grant WHERE client_id = ?", clientId);
            jdbcTemplate.update("DELETE FROM agt_oauth_client WHERE client_id = ?", clientId);
        }
        createdClientIds.clear();
        createdGrantIds.clear();
    }

    @Test
    void discoveryEndpointsAdvertiseProtectedResourceAndAuthorizationServerMetadata() throws Exception {
        mockMvc.perform(get("/.well-known/oauth-protected-resource"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resource").value(endsWith("/mcp")))
                .andExpect(jsonPath("$.authorization_servers[0]").isNotEmpty())
                .andExpect(jsonPath("$.scopes_supported", hasItem(SCOPE)))
                .andExpect(jsonPath("$.bearer_methods_supported", hasItem("header")));

        mockMvc.perform(get("/.well-known/oauth-authorization-server"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.issuer").isNotEmpty())
                .andExpect(jsonPath("$.authorization_endpoint").value(endsWith("/oauth/authorize")))
                .andExpect(jsonPath("$.token_endpoint").value(endsWith("/oauth/token")))
                .andExpect(jsonPath("$.revocation_endpoint").value(endsWith("/oauth/revoke")))
                .andExpect(jsonPath("$.registration_endpoint").value(endsWith("/oauth/register")))
                .andExpect(jsonPath("$.response_types_supported", hasItem("code")))
                .andExpect(jsonPath("$.grant_types_supported", hasItem("authorization_code")))
                .andExpect(jsonPath("$.grant_types_supported", hasItem("refresh_token")))
                .andExpect(jsonPath("$.code_challenge_methods_supported", hasItem("S256")))
                .andExpect(jsonPath("$.token_endpoint_auth_methods_supported", hasItem("none")))
                .andExpect(jsonPath("$.scopes_supported", hasItem(SCOPE)));
    }

    @Test
    void dcrRegistersLoopbackClientAndRejectsExternalRedirectUri() throws Exception {
        MvcResult registered = mockMvc.perform(post("/oauth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(dcrPayload("oauth-it-dcr-client", "http://127.0.0.1:45678/callback")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.client_id").isNotEmpty())
                .andExpect(jsonPath("$.client_name").value("oauth-it-dcr-client"))
                .andReturn();
        String clientId = objectMapper.readTree(registered.getResponse().getContentAsString())
                .path("client_id").asText();
        createdClientIds.add(clientId);
        assertThat(clientId).startsWith("dcr_");

        mockMvc.perform(post("/oauth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(dcrPayload("evil-client", "https://evil.example.com/callback")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_redirect_uri"));
    }

    @Test
    void dcrRateLimitReturns429WithRetryAfterOverHttp() throws Exception {
        String ip = "198.51.100.203";
        int rateLimitedAt = -1;
        for (int i = 0; i < 45; i++) {
            MvcResult attempt = mockMvc.perform(post("/oauth/register")
                            .with(request -> {
                                request.setRemoteAddr(ip);
                                return request;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(dcrPayload("oauth-it-dcr-rl-" + i, "http://127.0.0.1:45999/callback")))
                    .andReturn();
            int status = attempt.getResponse().getStatus();
            if (status == 429) {
                rateLimitedAt = i;
                assertThat(attempt.getResponse().getHeader("Retry-After")).isNotBlank();
                assertThat(Long.parseLong(attempt.getResponse().getHeader("Retry-After"))).isGreaterThan(0L);
                assertThat(attempt.getResponse().getContentAsString()).contains("rate_limited");
                break;
            }
            assertThat(status).isEqualTo(201);
            String clientId = objectMapper.readTree(attempt.getResponse().getContentAsString())
                    .path("client_id").asText();
            createdClientIds.add(clientId);
        }
        assertThat(rateLimitedAt).isGreaterThan(0);
    }

    @Test
    void authorizationCodeFlowRequiresS256RejectsBadVerifierAndPreventsCodeReplay() throws Exception {
        String redirectUri = "http://127.0.0.1:45678/callback";
        String clientId = registerDcrClient("oauth-it-pkce", redirectUri);
        String humanToken = login(TENANT_ID, "gm-a1");
        String verifier = "it-pkce-verifier-" + UUID.randomUUID() + "-abcdefghijklmnopqrstuvwxyz";
        String challenge = s256(verifier);

        mockMvc.perform(get("/oauth/authorize")
                        .param("response_type", "code")
                        .param("client_id", clientId)
                        .param("redirect_uri", redirectUri)
                        .param("scope", SCOPE)
                        .param("state", "it-state")
                        .param("code_challenge", challenge)
                        .param("code_challenge_method", "S256"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", allOf(
                        startsWith("/oauth/consent?"),
                        containsString("client_id=" + clientId),
                        containsString("code_challenge_method=S256"),
                        containsString("state=it-state"))));

        JsonNode consent = body(get("/api/agent/oauth/consent-context")
                .header("Authorization", "Bearer " + humanToken)
                .param("clientId", clientId)
                .param("redirectUri", redirectUri)
                .param("scope", SCOPE)
                .param("state", "it-state"));
        assertThat(consent.path("clientName").asText()).isEqualTo("oauth-it-pkce");
        assertThat(consent.path("workspaceName").asText()).isEqualTo("华东汽车集团");
        assertThat(consent.path("scopes").toString()).contains(SCOPE);
        assertThat(storeOptionIds(consent.path("resourceScopeOptions").path("store"))).contains(1101L, 1102L);

        String rejectedCode = approve(humanToken, clientId, redirectUri, "it-state", challenge,
                List.of(1101L));
        mockMvc.perform(post("/oauth/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "authorization_code")
                        .param("code", rejectedCode)
                        .param("redirect_uri", redirectUri)
                        .param("client_id", clientId)
                        .param("code_verifier", verifier + "-wrong"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_grant"));

        String code = approve(humanToken, clientId, redirectUri, "it-state", challenge, List.of(1101L));
        JsonNode tokens = tokenForm(Map.of(
                "grant_type", "authorization_code",
                "code", code,
                "redirect_uri", redirectUri,
                "client_id", clientId,
                "code_verifier", verifier));
        String accessToken = tokens.path("access_token").asText();
        String refreshToken = tokens.path("refresh_token").asText();
        assertThat(accessToken).isNotBlank();
        assertThat(refreshToken).isNotBlank();
        assertThat(tokens.path("token_type").asText()).isEqualTo("Bearer");
        assertThat(tokens.path("expires_in").asLong()).isGreaterThan(0L);
        assertThat(tokens.path("scope").asText()).isEqualTo(SCOPE);

        AgentJwtTokenCodec.AgentTokenClaims claims = agentJwtTokenCodec.parseAndVerify(accessToken);
        createdGrantIds.add(claims.grantId());
        assertThat(claims.act()).isEqualTo(AgentJwtTokenCodec.ACTOR_AGENT);
        assertThat(claims.tenantId()).isEqualTo(String.valueOf(TENANT_ID));
        assertThat(claims.userId()).isEqualTo(String.valueOf(GM_USER_ID));
        assertThat(claims.clientId()).isEqualTo(clientId);
        assertThat(claims.scopes()).containsExactly(SCOPE);
        assertThat(claims.resourceScopes().get("store")).containsExactly("1101");

        Map<String, Object> grant = jdbcTemplate.queryForMap("""
                SELECT tenant_id, user_id, client_id, status, scopes, refresh_token_hash
                FROM agt_oauth_grant WHERE id = ?
                """, claims.grantId());
        assertThat(((Number) grant.get("tenant_id")).longValue()).isEqualTo(TENANT_ID);
        assertThat(((Number) grant.get("user_id")).longValue()).isEqualTo(GM_USER_ID);
        assertThat(grant.get("client_id")).isEqualTo(clientId);
        assertThat(grant.get("status")).isEqualTo("ACTIVE");
        assertThat(String.valueOf(grant.get("scopes"))).isEqualTo(SCOPE);
        assertThat(String.valueOf(grant.get("refresh_token_hash"))).hasSize(64)
                .isNotEqualTo(refreshToken);

        mockMvc.perform(post("/oauth/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "authorization_code")
                        .param("code", code)
                        .param("redirect_uri", redirectUri)
                        .param("client_id", clientId)
                        .param("code_verifier", verifier))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_grant"));
    }

    @Test
    void refreshTokenRotatesOnceAndOldTokenReplayIsRejected() throws Exception {
        String redirectUri = "http://127.0.0.1:45679/callback";
        String clientId = registerDcrClient("oauth-it-refresh", redirectUri);
        String humanToken = login(TENANT_ID, "gm-a1");
        IssuedTokens first = issueTokens(humanToken, clientId, redirectUri, List.of(1101L, 1102L));

        JsonNode rotated = tokenForm(Map.of(
                "grant_type", "refresh_token",
                "refresh_token", first.refreshToken(),
                "client_id", clientId));
        String nextAccessToken = rotated.path("access_token").asText();
        String nextRefreshToken = rotated.path("refresh_token").asText();
        assertThat(nextAccessToken).isNotBlank().isNotEqualTo(first.accessToken());
        assertThat(nextRefreshToken).isNotBlank().isNotEqualTo(first.refreshToken());
        AgentJwtTokenCodec.AgentTokenClaims rotatedClaims = agentJwtTokenCodec.parseAndVerify(nextAccessToken);
        assertThat(rotatedClaims.grantId()).isEqualTo(first.grantId());
        assertThat(rotatedClaims.resourceScopes().get("store")).containsExactly("1101", "1102");

        String newRefreshHash = sha256Hex(nextRefreshToken);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT refresh_token_hash FROM agt_oauth_grant WHERE id = ?",
                String.class, first.grantId())).isEqualTo(newRefreshHash);

        mockMvc.perform(post("/oauth/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "refresh_token")
                        .param("refresh_token", first.refreshToken())
                        .param("client_id", clientId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_grant"));
    }

    @Test
    void singleApplicationRevokeAndTokenVersionIncrementCutOffGrantedAgentTokens() throws Exception {
        int originalTokenVersion = jdbcTemplate.queryForObject(
                "SELECT token_version FROM sys_user WHERE tenant_id = ? AND id = ?",
                Integer.class, TENANT_ID, GM_USER_ID);
        try {
            String humanToken = login(TENANT_ID, "gm-a1");
            String redirectC1 = "http://127.0.0.1:45681/callback";
            String redirectC2 = "http://127.0.0.1:45682/callback";
            String clientC1 = registerDcrClient("oauth-it-c1", redirectC1);
            String clientC2 = registerDcrClient("oauth-it-c2", redirectC2);
            IssuedTokens tokensC1 = issueTokens(humanToken, clientC1, redirectC1, List.of(1101L));
            IssuedTokens tokensC2 = issueTokens(humanToken, clientC2, redirectC2, List.of(1101L));

            JsonNode grants = body(get("/api/agent/grants")
                    .header("Authorization", "Bearer " + humanToken));
            JsonNode grantC1 = findGrant(grants, clientC1);
            JsonNode grantC2 = findGrant(grants, clientC2);
            assertThat(grantC1).isNotNull();
            assertThat(grantC2).isNotNull();
            assertThat(grantC1.path("resourceScopes").path("store").toString()).contains("1101");
            assertThat(grantC1.path("status").asText()).isEqualTo("ACTIVE");
            assertThat(grantC2.path("status").asText()).isEqualTo("ACTIVE");

            mockMvc.perform(get("/api/agent/tools").header("Authorization", "Bearer " + tokensC1.accessToken()))
                    .andExpect(status().isOk());
            mockMvc.perform(get("/api/agent/tools").header("Authorization", "Bearer " + tokensC2.accessToken()))
                    .andExpect(status().isOk());

            JsonNode revoked = body(post("/api/agent/grants/" + grantC1.path("id").asLong() + "/revoke")
                    .header("Authorization", "Bearer " + humanToken));
            assertThat(revoked.path("status").asText()).isEqualTo("REVOKED");

            mockMvc.perform(get("/api/agent/tools").header("Authorization", "Bearer " + tokensC1.accessToken()))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string("WWW-Authenticate", matchesPattern(ABSOLUTE_RESOURCE_METADATA_HEADER)))
                    .andExpect(jsonPath("$.error").value("invalid_token"));
            mockMvc.perform(get("/api/agent/tools").header("Authorization", "Bearer " + tokensC2.accessToken()))
                    .andExpect(status().isOk());
            mockMvc.perform(post("/oauth/token")
                            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                            .param("grant_type", "refresh_token")
                            .param("refresh_token", tokensC1.refreshToken())
                            .param("client_id", clientC1))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("invalid_grant"));

            long nextVersion = authService.revokeUserTokens(TENANT_ID, GM_USER_ID);
            assertThat(nextVersion).isEqualTo(originalTokenVersion + 1L);

            mockMvc.perform(get("/api/agent/tools").header("Authorization", "Bearer " + tokensC2.accessToken()))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string("WWW-Authenticate", matchesPattern(ABSOLUTE_RESOURCE_METADATA_HEADER)))
                    .andExpect(jsonPath("$.error").value("invalid_token"));
            mockMvc.perform(get("/api/agent/tools").header("Authorization", "Bearer " + tokensC1.accessToken()))
                    .andExpect(status().isUnauthorized());
        } finally {
            jdbcTemplate.update("UPDATE sys_user SET token_version = ? WHERE tenant_id = ? AND id = ?",
                    originalTokenVersion, TENANT_ID, GM_USER_ID);
        }
    }

    @Test
    void webConfigIsolatesAgentRoutesFromHumanSessionTokens() throws Exception {
        mockMvc.perform(post("/mcp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .content("""
                                {"jsonrpc":"2.0","id":1,"method":"ping"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", matchesPattern(ABSOLUTE_RESOURCE_METADATA_HEADER)));
        mockMvc.perform(get("/api/agent/tools"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", matchesPattern(ABSOLUTE_RESOURCE_METADATA_HEADER)));

        String humanToken = login(TENANT_ID, "gm-a1");
        mockMvc.perform(post("/mcp")
                        .header("Authorization", "Bearer " + humanToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .content("""
                                {"jsonrpc":"2.0","id":1,"method":"ping"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", matchesPattern(ABSOLUTE_RESOURCE_METADATA_HEADER)))
                .andExpect(jsonPath("$.error").value("invalid_token"));

        String redirectUri = "http://127.0.0.1:45683/callback";
        String clientId = registerDcrClient("oauth-it-isolation", redirectUri);
        IssuedTokens agentTokens = issueTokens(humanToken, clientId, redirectUri, List.of(1101L));
        mockMvc.perform(get("/api/agent/tools")
                        .header("Authorization", "Bearer " + agentTokens.accessToken()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/agent/grants")
                        .header("Authorization", "Bearer " + agentTokens.accessToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + agentTokens.accessToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    private String registerDcrClient(String name, String redirectUri) throws Exception {
        MvcResult result = mockMvc.perform(post("/oauth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(dcrPayload(name, redirectUri)))
                .andExpect(status().isCreated())
                .andReturn();
        String clientId = objectMapper.readTree(result.getResponse().getContentAsString())
                .path("client_id").asText();
        assertThat(clientId).startsWith("dcr_");
        createdClientIds.add(clientId);
        return clientId;
    }

    private String dcrPayload(String clientName, String redirectUri) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("client_name", clientName);
        payload.put("redirect_uris", List.of(redirectUri));
        payload.put("grant_types", List.of("authorization_code", "refresh_token"));
        payload.put("response_types", List.of("code"));
        payload.put("token_endpoint_auth_method", "none");
        payload.put("scope", SCOPE);
        return objectMapper.writeValueAsString(payload);
    }

    private String approve(String humanToken, String clientId, String redirectUri, String state,
                           String challenge, List<Long> allowedStoreIds) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("clientId", clientId);
        payload.put("redirectUri", redirectUri);
        payload.put("scope", SCOPE);
        payload.put("state", state);
        payload.put("codeChallenge", challenge);
        payload.put("codeChallengeMethod", "S256");
        payload.put("approved", true);
        payload.put("resourceScopes", Map.of("store",
                allowedStoreIds.stream().map(String::valueOf).toList()));
        JsonNode decision = body(post("/oauth/authorize/decision")
                .header("Authorization", "Bearer " + humanToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(payload)));
        assertThat(decision.path("approved").asBoolean()).isTrue();
        assertThat(decision.path("redirectUrl").asText())
                .contains("code=" + decision.path("code").asText())
                .contains("state=" + state);
        return decision.path("code").asText();
    }

    private IssuedTokens issueTokens(String humanToken, String clientId, String redirectUri,
                                     List<Long> allowedStoreIds) throws Exception {
        String verifier = "it-pkce-verifier-" + UUID.randomUUID() + "-abcdefghijklmnopqrstuvwxyz";
        String code = approve(humanToken, clientId, redirectUri, "it-state", s256(verifier), allowedStoreIds);
        JsonNode tokens = tokenForm(Map.of(
                "grant_type", "authorization_code",
                "code", code,
                "redirect_uri", redirectUri,
                "client_id", clientId,
                "code_verifier", verifier));
        String accessToken = tokens.path("access_token").asText();
        String refreshToken = tokens.path("refresh_token").asText();
        assertThat(accessToken).isNotBlank();
        assertThat(refreshToken).isNotBlank();
        AgentJwtTokenCodec.AgentTokenClaims claims = agentJwtTokenCodec.parseAndVerify(accessToken);
        createdGrantIds.add(claims.grantId());
        return new IssuedTokens(accessToken, refreshToken, claims.grantId());
    }

    private JsonNode tokenForm(Map<String, String> params) throws Exception {
        MockHttpServletRequestBuilder builder = post("/oauth/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED);
        params.forEach(builder::param);
        MvcResult result = mockMvc.perform(builder)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private JsonNode findGrant(JsonNode grants, String clientId) {
        for (JsonNode grant : grants) {
            if (clientId.equals(grant.path("clientId").asText())) {
                return grant;
            }
        }
        return null;
    }

    private List<Long> storeOptionIds(JsonNode stores) {
        List<Long> ids = new ArrayList<>();
        for (JsonNode store : stores) {
            ids.add(Long.parseLong(store.path("value").asText()));
        }
        return ids;
    }

    private String login(long tenantId, String username) throws Exception {
        JsonNode login = body(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "tenantId", String.valueOf(tenantId),
                        "username", username,
                        "password", SeedPasswords.DEMO_PASSWORD))));
        return login.path("token").asText();
    }

    private JsonNode body(MockHttpServletRequestBuilder builder) throws Exception {
        String json = mockMvc.perform(builder)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(json).get("data");
    }

    private static String s256(String value) throws Exception {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII)));
    }

    private static String sha256Hex(String value) throws Exception {
        return java.util.HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    }

    private record IssuedTokens(String accessToken, String refreshToken, long grantId) {
    }
}
