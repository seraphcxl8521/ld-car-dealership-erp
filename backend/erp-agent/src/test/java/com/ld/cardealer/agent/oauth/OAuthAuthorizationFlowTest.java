package com.ld.cardealer.agent.oauth;

import com.ld.cardealer.agent.config.AgentProperties;
import com.ld.cardealer.agent.domain.AgtOauthClient;
import com.ld.cardealer.agent.domain.AgtOauthGrant;
import com.ld.cardealer.agent.infrastructure.AgtOauthClientMapper;
import com.ld.cardealer.agent.infrastructure.AgtOauthGrantMapper;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.port.AgentStoreDirectory;
import com.ld.cardealer.infra.port.HrIamLookup;
import com.ld.cardealer.infra.security.InMemorySecurityStateStore;
import com.ld.cardealer.infra.security.SecurityStateStore;
import com.ld.cardealer.infra.tenant.TenantBrandingQuery;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OAuthAuthorizationFlowTest {

    private static final String SECRET = "test-agent-jwt-secret-at-least-32-bytes-long";
    private static final String CLIENT_ID = "demo-mcp-client";
    private static final String REDIRECT_URI = "http://127.0.0.1:9000/callback";
    private static final String VERIFIER = "test-code-verifier-0123456789-abcdefghijklmnopqrstuvwxyz";
    private static final String CHALLENGE = s256(VERIFIER);

    private final Map<String, AgtOauthClient> clients = new ConcurrentHashMap<>();
    private final Map<Long, AgtOauthGrant> grants = new ConcurrentHashMap<>();
    private final Map<Long, HrIamLookup.UserInfo> users = new ConcurrentHashMap<>();
    private SecurityStateStore stateStore;
    private AgentJwtTokenCodec codec;
    private OAuthAuthorizationService service;

    @BeforeEach
    void setUp() {
        clients.clear();
        grants.clear();
        users.clear();
        AgtOauthClient client = new AgtOauthClient();
        client.setId(40101L);
        client.setClientId(CLIENT_ID);
        client.setClientName("Demo MCP Client");
        client.setRedirectUrisJson("[\"http://127.0.0.1:*/callback\",\"http://localhost:*/callback\"]");
        client.setAllowedScopes("erp:l1:read");
        client.setStatus("ACTIVE");
        clients.put(CLIENT_ID, client);
        users.put(3002L, new HrIamLookup.UserInfo(3002L, 1001L, "sales-a1", "sales-a1",
                1101L, "ACTIVE", 1));

        stateStore = new InMemorySecurityStateStore();
        codec = new AgentJwtTokenCodec(SECRET);
        AgentProperties properties = new AgentProperties();
        properties.getOauth().setAccessTokenTtlSeconds(3600);
        properties.getOauth().setRefreshTokenTtlSeconds(2592000);

        AgtOauthClientMapper clientMapper = new FakeClientMapper();
        AgtOauthGrantMapper grantMapper = new FakeGrantMapper();
        AgentStoreDirectory directory = new AgentStoreDirectory() {
            @Override
            public List<StoreOption> permittedStores(long tenantId, long userId, String dataScope) {
                return List.of(new StoreOption(1101L, "S01", "门店A"),
                        new StoreOption(1102L, "S02", "门店B"));
            }

            @Override
            public UserAccess userStoreAccess(long tenantId, long userId, long storeId) {
                return new UserAccess("STORE", List.of("SALES_CONSULTANT"),
                        permittedStores(tenantId, userId, "STORE"));
            }
        };
        HrIamLookup hrIamLookup = new FakeHrIamLookup();
        TenantBrandingQuery branding = new TenantBrandingQuery(null) {
            @Override
            public TenantBranding branding(long tenantId) {
                return new TenantBranding("华东汽车集团", null, null);
            }
        };
        service = new OAuthAuthorizationService(properties, clientMapper, grantMapper,
                stateStore, directory, hrIamLookup, branding, codec);
        TenantContext.set(new TenantContext.CurrentUser(1001L, 3002L, "sales-a1", 1101L,
                List.of("SALES_CONSULTANT"), "ALL_TENANT", "HUMAN", null, List.of(1101L, 1102L), false));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void authorizeRedirectsToConsentWithOriginalQuery() {
        String location = service.authorizeRedirectUrl(new OAuthModels.AuthorizeRequest(
                "code", CLIENT_ID, REDIRECT_URI, "erp:l1:read", "state-1", CHALLENGE, "S256"));
        assertThat(location).startsWith("/oauth/consent?");
        Map<String, String> query = OAuthAuthorizationService.parseQueryString(location.substring(location.indexOf('?') + 1));
        assertThat(query)
                .containsEntry("response_type", "code")
                .containsEntry("client_id", CLIENT_ID)
                .containsEntry("redirect_uri", REDIRECT_URI)
                .containsEntry("scope", "erp:l1:read")
                .containsEntry("state", "state-1")
                .containsEntry("code_challenge", CHALLENGE)
                .containsEntry("code_challenge_method", "S256");
    }

    @Test
    void consentContextReturnsPermittedStoresAndTenantName() {
        OAuthModels.ConsentContext context = service.consentContext(CLIENT_ID, REDIRECT_URI,
                "erp:l1:read", "state-1");
        assertThat(context.clientName()).isEqualTo("Demo MCP Client");
        assertThat(context.tenantName()).isEqualTo("华东汽车集团");
        assertThat(context.scopes()).containsExactly("erp:l1:read");
        assertThat(context.availableStores()).extracting(OAuthModels.StoreOption::id)
                .containsExactly(1101L, 1102L);
        assertThat(context.defaultStoreIds()).containsExactly(1101L, 1102L);
        assertThat(context.state()).isEqualTo("state-1");
    }

    @Test
    void authorizationCodeExchangeSucceedsWithValidPkceAndRejectsReplay() {
        OAuthModels.AuthorizeDecisionResponse decision = approve(List.of(1101L));
        assertThat(decision.approved()).isTrue();
        assertThat(decision.code()).isNotBlank();
        assertThat(decision.redirectUrl()).contains("code=" + decision.code()).contains("state=state-1");

        OAuthAuthorizationService.TokenResponse tokens = service.token(codeParams(decision.code(), VERIFIER));
        assertThat(tokens.tokenType()).isEqualTo("Bearer");
        assertThat(tokens.expiresIn()).isEqualTo(3600L);
        assertThat(tokens.scope()).isEqualTo("erp:l1:read");
        assertThat(tokens.refreshToken()).isNotBlank();

        AgentJwtTokenCodec.AgentTokenClaims claims = codec.parseAndVerify(tokens.accessToken());
        assertThat(claims.act()).isEqualTo("AGENT");
        assertThat(claims.tenantId()).isEqualTo(1001L);
        assertThat(claims.userId()).isEqualTo(3002L);
        assertThat(claims.clientId()).isEqualTo(CLIENT_ID);
        assertThat(claims.grantId()).isPositive();
        assertThat(claims.tokenVersion()).isEqualTo(1L);
        assertThat(claims.scopes()).containsExactly("erp:l1:read");
        assertThat(claims.allowedStoreIds()).containsExactly(1101L);
        assertThat(claims.expiresAtEpochSeconds() - claims.issuedAtEpochSeconds()).isEqualTo(3600L);
        assertThat(grants).hasSize(1);
        AgtOauthGrant saved = grants.values().iterator().next();
        assertThat(saved.getRefreshTokenHash()).isNotEqualTo(tokens.refreshToken());
        assertThat(saved.getRefreshTokenHash()).hasSize(64);

        assertThatThrownBy(() -> service.token(codeParams(decision.code(), VERIFIER)))
                .isInstanceOf(OAuthAuthorizationService.OAuthException.class)
                .extracting(ex -> ((OAuthAuthorizationService.OAuthException) ex).error())
                .isEqualTo("invalid_grant");
    }

    @Test
    void pkceMismatchIsRejectedAndConsumesAuthorizationCode() {
        OAuthModels.AuthorizeDecisionResponse decision = approve(List.of(1101L));
        assertThatThrownBy(() -> service.token(codeParams(decision.code(), "wrong-verifier")))
                .isInstanceOf(OAuthAuthorizationService.OAuthException.class)
                .hasMessageContaining("PKCE");
        assertThat(grants).isEmpty();
        assertThatThrownBy(() -> service.token(codeParams(decision.code(), VERIFIER)))
                .isInstanceOf(OAuthAuthorizationService.OAuthException.class)
                .hasMessageContaining("invalid or expired");
    }

    @Test
    void redirectUriMismatchIsRejected() {
        OAuthModels.AuthorizeDecisionResponse decision = approve(List.of(1101L));
        Map<String, String> params = codeParams(decision.code(), VERIFIER);
        params.put("redirect_uri", "http://127.0.0.1:9000/other");
        assertThatThrownBy(() -> service.token(params))
                .isInstanceOf(OAuthAuthorizationService.OAuthException.class)
                .hasMessageContaining("mismatch");
    }

    @Test
    void refreshTokenRotatesOnceAndOldTokenReplayIsRejected() {
        OAuthModels.AuthorizeDecisionResponse decision = approve(List.of(1101L, 1102L));
        OAuthAuthorizationService.TokenResponse first = service.token(codeParams(decision.code(), VERIFIER));
        String oldRefresh = first.refreshToken();

        OAuthAuthorizationService.TokenResponse rotated = service.token(Map.of(
                "grant_type", "refresh_token",
                "refresh_token", oldRefresh,
                "client_id", CLIENT_ID));
        assertThat(rotated.refreshToken()).isNotEqualTo(oldRefresh);
        assertThat(rotated.accessToken()).isNotEqualTo(first.accessToken());
        AgentJwtTokenCodec.AgentTokenClaims rotatedClaims = codec.parseAndVerify(rotated.accessToken());
        assertThat(rotatedClaims.allowedStoreIds()).containsExactly(1101L, 1102L);

        assertThatThrownBy(() -> service.token(Map.of(
                "grant_type", "refresh_token",
                "refresh_token", oldRefresh)))
                .isInstanceOf(OAuthAuthorizationService.OAuthException.class)
                .extracting(ex -> ((OAuthAuthorizationService.OAuthException) ex).error())
                .isEqualTo("invalid_grant");

        OAuthAuthorizationService.TokenResponse next = service.token(Map.of(
                "grant_type", "refresh_token",
                "refresh_token", rotated.refreshToken()));
        assertThat(next.refreshToken()).isNotEqualTo(rotated.refreshToken());
    }

    @Test
    void refreshTokenIsRejectedWhenUserTokenVersionChanges() {
        OAuthModels.AuthorizeDecisionResponse decision = approve(List.of(1101L));
        OAuthAuthorizationService.TokenResponse tokens = service.token(codeParams(decision.code(), VERIFIER));
        users.put(3002L, new HrIamLookup.UserInfo(3002L, 1001L, "sales-a1", "sales-a1",
                1101L, "ACTIVE", 2));
        assertThatThrownBy(() -> service.token(Map.of(
                "grant_type", "refresh_token",
                "refresh_token", tokens.refreshToken())))
                .isInstanceOf(OAuthAuthorizationService.OAuthException.class)
                .extracting(ex -> ((OAuthAuthorizationService.OAuthException) ex).error())
                .isEqualTo("invalid_grant");
    }

    @Test
    void revokeByRefreshTokenMarksGrantRevokedAndBlocksRefresh() {
        OAuthModels.AuthorizeDecisionResponse decision = approve(List.of(1101L));
        OAuthAuthorizationService.TokenResponse tokens = service.token(codeParams(decision.code(), VERIFIER));
        service.revoke(tokens.refreshToken());

        AgtOauthGrant grant = grants.values().iterator().next();
        assertThat(grant.getStatus()).isEqualTo("REVOKED");
        assertThat(grant.getRevokedAt()).isNotNull();
        assertThatThrownBy(() -> service.token(Map.of(
                "grant_type", "refresh_token",
                "refresh_token", tokens.refreshToken())))
                .isInstanceOf(OAuthAuthorizationService.OAuthException.class)
                .extracting(ex -> ((OAuthAuthorizationService.OAuthException) ex).error())
                .isEqualTo("invalid_grant");
    }

    @Test
    void revokeByAccessTokenMarksGrantRevokedAndUnknownTokenIsNoOp() {
        OAuthModels.AuthorizeDecisionResponse decision = approve(List.of(1101L));
        OAuthAuthorizationService.TokenResponse tokens = service.token(codeParams(decision.code(), VERIFIER));
        service.revoke(tokens.accessToken());

        AgtOauthGrant grant = grants.values().iterator().next();
        assertThat(grant.getStatus()).isEqualTo("REVOKED");
        assertThat(grant.getRevokedAt()).isNotNull();

        service.revoke("not-a-real-token");
        service.revoke("");
        service.revoke(null);
        assertThat(grant.getStatus()).isEqualTo("REVOKED");
    }

    @Test
    void deniedDecisionReturnsAccessDeniedRedirectWithoutCreatingCode() {
        OAuthModels.AuthorizeDecisionResponse response = service.decide(new OAuthModels.AuthorizeDecisionRequest(
                CLIENT_ID, REDIRECT_URI, "erp:l1:read", "state-9", CHALLENGE, "S256",
                false, List.of()));
        assertThat(response.approved()).isFalse();
        assertThat(response.code()).isNull();
        assertThat(response.error()).isEqualTo("access_denied");
        assertThat(response.redirectUrl()).contains("error=access_denied").contains("state=state-9");
    }

    @Test
    void approvalRejectsEmptyOrUnauthorizedStoresAndInvalidPkceChallenge() {
        assertThatThrownBy(() -> service.decide(new OAuthModels.AuthorizeDecisionRequest(
                CLIENT_ID, REDIRECT_URI, "erp:l1:read", "state-1", CHALLENGE, "S256",
                true, List.of())))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getCode())
                .isEqualTo(400);
        assertThatThrownBy(() -> approve(List.of(9999L)))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getCode())
                .isEqualTo(403);
        assertThatThrownBy(() -> service.decide(new OAuthModels.AuthorizeDecisionRequest(
                CLIENT_ID, REDIRECT_URI, "erp:l1:read", "state-1", CHALLENGE, "plain",
                true, List.of(1101L))))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("S256");
    }

    @Test
    void authorizeRejectsUnknownClientBadRedirectAndUnsupportedScope() {
        assertThatThrownBy(() -> service.authorizeRedirectUrl(new OAuthModels.AuthorizeRequest(
                "code", "missing-client", REDIRECT_URI, "erp:l1:read", "s", CHALLENGE, "S256")))
                .isInstanceOf(BizException.class);
        assertThatThrownBy(() -> service.authorizeRedirectUrl(new OAuthModels.AuthorizeRequest(
                "code", CLIENT_ID, "https://evil.example.com/callback", "erp:l1:read", "s", CHALLENGE, "S256")))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("redirect_uri");
        assertThatThrownBy(() -> service.authorizeRedirectUrl(new OAuthModels.AuthorizeRequest(
                "code", CLIENT_ID, REDIRECT_URI, "erp:l1:read erp:write", "s", CHALLENGE, "S256")))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("scope");
        assertThatThrownBy(() -> service.authorizeRedirectUrl(new OAuthModels.AuthorizeRequest(
                "token", CLIENT_ID, REDIRECT_URI, "erp:l1:read", "s", CHALLENGE, "S256")))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("response_type");
    }

    @Test
    void tokenCodecRejectsTamperedAndWrongSecretTokens() {
        String token = codec.issueAccessToken(1001L, 3002L, CLIENT_ID, 9001L, 1L,
                List.of("erp:l1:read"), List.of(1101L), 3600);
        String tampered = token.substring(0, token.length() - 2) + "AA";
        assertThatThrownBy(() -> codec.parseAndVerify(tampered))
                .isInstanceOf(BizException.class);
        AgentJwtTokenCodec other = new AgentJwtTokenCodec("another-test-secret-at-least-32-bytes-long");
        assertThatThrownBy(() -> other.parseAndVerify(token))
                .isInstanceOf(BizException.class);
    }

    private OAuthModels.AuthorizeDecisionResponse approve(List<Long> storeIds) {
        return service.decide(new OAuthModels.AuthorizeDecisionRequest(
                CLIENT_ID, REDIRECT_URI, "erp:l1:read", "state-1", CHALLENGE, "S256", true, storeIds));
    }

    private Map<String, String> codeParams(String code, String verifier) {
        Map<String, String> params = new HashMap<>();
        params.put("grant_type", "authorization_code");
        params.put("code", code);
        params.put("redirect_uri", REDIRECT_URI);
        params.put("client_id", CLIENT_ID);
        params.put("code_verifier", verifier);
        return params;
    }

    private static String s256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(digest.digest(value.getBytes(StandardCharsets.US_ASCII)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private class FakeClientMapper implements AgtOauthClientMapper {
        @Override
        public int insert(AgtOauthClient entity) {
            clients.put(entity.getClientId(), entity);
            return 1;
        }

        @Override
        public int deleteById(AgtOauthClient entity) {
            return 0;
        }

        @Override
        public int delete(com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthClient> queryWrapper) {
            return 0;
        }

        @Override
        public int updateById(AgtOauthClient entity) {
            return 0;
        }

        @Override
        public int update(AgtOauthClient entity,
                          com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthClient> updateWrapper) {
            return 0;
        }

        @Override
        public AgtOauthClient selectById(java.io.Serializable id) {
            return null;
        }

        @Override
        public List<AgtOauthClient> selectByIds(java.util.Collection<? extends java.io.Serializable> ids) {
            return List.of();
        }

        @Override
        public void selectByIds(java.util.Collection<? extends java.io.Serializable> ids,
                                org.apache.ibatis.session.ResultHandler<AgtOauthClient> resultHandler) {
        }

        @Override
        public org.apache.ibatis.cursor.Cursor<AgtOauthClient> selectWithCursor(
                com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthClient> queryWrapper) {
            return null;
        }

        @Override
        public Long selectCount(com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthClient> queryWrapper) {
            return 0L;
        }

        @Override
        public List<AgtOauthClient> selectList(com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthClient> queryWrapper) {
            return List.copyOf(clients.values());
        }

        @Override
        public List<AgtOauthClient> selectList(com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthClient> queryWrapper,
                                               org.apache.ibatis.session.RowBounds rowBounds) {
            return List.copyOf(clients.values());
        }

        @Override
        public void selectList(com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthClient> queryWrapper,
                               org.apache.ibatis.session.ResultHandler<AgtOauthClient> resultHandler) {
        }

        @Override
        public List<AgtOauthClient> selectList(com.baomidou.mybatisplus.core.metadata.IPage<AgtOauthClient> page,
                                               com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthClient> queryWrapper) {
            return List.copyOf(clients.values());
        }

        @Override
        public void selectList(com.baomidou.mybatisplus.core.metadata.IPage<AgtOauthClient> page,
                               com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthClient> queryWrapper,
                               org.apache.ibatis.session.ResultHandler<AgtOauthClient> resultHandler) {
        }

        @Override
        public List<Map<String, Object>> selectMaps(
                com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthClient> queryWrapper) {
            return List.of();
        }

        @Override
        public void selectMaps(com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthClient> queryWrapper,
                               org.apache.ibatis.session.ResultHandler<Map<String, Object>> resultHandler) {
        }

        @Override
        public List<Map<String, Object>> selectMaps(
                com.baomidou.mybatisplus.core.metadata.IPage<? extends Map<String, Object>> page,
                com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthClient> queryWrapper) {
            return List.of();
        }

        @Override
        public void selectMaps(com.baomidou.mybatisplus.core.metadata.IPage<? extends Map<String, Object>> page,
                               com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthClient> queryWrapper,
                               org.apache.ibatis.session.ResultHandler<Map<String, Object>> resultHandler) {
        }

        @Override
        public <E> List<E> selectObjs(com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthClient> queryWrapper) {
            return List.of();
        }

        @Override
        public <E> void selectObjs(com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthClient> queryWrapper,
                                   org.apache.ibatis.session.ResultHandler<E> resultHandler) {
        }

        @Override
        public AgtOauthClient selectOne(com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthClient> queryWrapper) {
            Object clientId = params(queryWrapper).stream().findFirst().orElse(null);
            return clientId == null ? null : clients.get(String.valueOf(clientId));
        }

        private List<Object> params(com.baomidou.mybatisplus.core.conditions.Wrapper<?> wrapper) {
            if (wrapper instanceof com.baomidou.mybatisplus.core.conditions.AbstractWrapper<?, ?, ?> abstractWrapper) {
                abstractWrapper.getSqlSegment();
                return List.copyOf(abstractWrapper.getParamNameValuePairs().values());
            }
            return List.of();
        }
    }

    private class FakeGrantMapper implements AgtOauthGrantMapper {
        @Override
        public int deleteById(AgtOauthGrant entity) {
            return 0;
        }

        @Override
        public int delete(com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthGrant> queryWrapper) {
            return 0;
        }

        @Override
        public List<AgtOauthGrant> selectByIds(java.util.Collection<? extends java.io.Serializable> ids) {
            return List.of();
        }

        @Override
        public void selectByIds(java.util.Collection<? extends java.io.Serializable> ids,
                                org.apache.ibatis.session.ResultHandler<AgtOauthGrant> resultHandler) {
        }

        @Override
        public org.apache.ibatis.cursor.Cursor<AgtOauthGrant> selectWithCursor(
                com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthGrant> queryWrapper) {
            return null;
        }

        @Override
        public Long selectCount(com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthGrant> queryWrapper) {
            return 0L;
        }

        @Override
        public List<AgtOauthGrant> selectList(com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthGrant> queryWrapper,
                                              org.apache.ibatis.session.RowBounds rowBounds) {
            return grants.values().stream().map(this::copy).toList();
        }

        @Override
        public void selectList(com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthGrant> queryWrapper,
                               org.apache.ibatis.session.ResultHandler<AgtOauthGrant> resultHandler) {
        }

        @Override
        public List<AgtOauthGrant> selectList(com.baomidou.mybatisplus.core.metadata.IPage<AgtOauthGrant> page,
                                              com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthGrant> queryWrapper) {
            return grants.values().stream().map(this::copy).toList();
        }

        @Override
        public void selectList(com.baomidou.mybatisplus.core.metadata.IPage<AgtOauthGrant> page,
                               com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthGrant> queryWrapper,
                               org.apache.ibatis.session.ResultHandler<AgtOauthGrant> resultHandler) {
        }

        @Override
        public List<Map<String, Object>> selectMaps(
                com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthGrant> queryWrapper) {
            return List.of();
        }

        @Override
        public void selectMaps(com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthGrant> queryWrapper,
                               org.apache.ibatis.session.ResultHandler<Map<String, Object>> resultHandler) {
        }

        @Override
        public List<Map<String, Object>> selectMaps(
                com.baomidou.mybatisplus.core.metadata.IPage<? extends Map<String, Object>> page,
                com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthGrant> queryWrapper) {
            return List.of();
        }

        @Override
        public void selectMaps(com.baomidou.mybatisplus.core.metadata.IPage<? extends Map<String, Object>> page,
                               com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthGrant> queryWrapper,
                               org.apache.ibatis.session.ResultHandler<Map<String, Object>> resultHandler) {
        }

        @Override
        public <E> List<E> selectObjs(com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthGrant> queryWrapper) {
            return List.of();
        }

        @Override
        public <E> void selectObjs(com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthGrant> queryWrapper,
                                   org.apache.ibatis.session.ResultHandler<E> resultHandler) {
        }

        @Override
        public int insert(AgtOauthGrant entity) {
            grants.put(entity.getId(), copy(entity));
            return 1;
        }

        @Override
        public AgtOauthGrant selectById(java.io.Serializable id) {
            AgtOauthGrant grant = grants.get(((Number) id).longValue());
            return grant == null ? null : copy(grant);
        }

        @Override
        public List<AgtOauthGrant> selectList(com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthGrant> queryWrapper) {
            List<Object> params = params(queryWrapper);
            String hash = params.stream().filter(String.class::isInstance).map(String.class::cast)
                    .findFirst().orElse(null);
            return grants.values().stream()
                    .filter(grant -> hash == null || hash.equals(grant.getRefreshTokenHash()))
                    .map(this::copy)
                    .toList();
        }

        @Override
        public AgtOauthGrant selectOne(com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthGrant> queryWrapper) {
            List<Object> params = params(queryWrapper);
            Long tenantId = params.stream().filter(Number.class::isInstance)
                    .map(value -> ((Number) value).longValue()).findFirst().orElse(null);
            String hash = params.stream().filter(String.class::isInstance).map(String.class::cast)
                    .findFirst().orElse(null);
            return grants.values().stream()
                    .filter(grant -> tenantId == null || tenantId.equals(grant.getTenantId()))
                    .filter(grant -> hash == null || hash.equals(grant.getRefreshTokenHash()))
                    .findFirst()
                    .map(this::copy)
                    .orElse(null);
        }

        @Override
        public int update(AgtOauthGrant entity,
                          com.baomidou.mybatisplus.core.conditions.Wrapper<AgtOauthGrant> updateWrapper) {
            AgtOauthGrant existing = grants.get(entity.getId());
            if (existing == null || !"ACTIVE".equals(existing.getStatus())) {
                return 0;
            }
            String expectedHash = params(updateWrapper).stream().filter(String.class::isInstance)
                    .map(String.class::cast).findFirst().orElse(null);
            if (expectedHash != null && !expectedHash.equals(existing.getRefreshTokenHash())) {
                return 0;
            }
            if (entity.getRefreshTokenHash() != null) {
                existing.setRefreshTokenHash(entity.getRefreshTokenHash());
            }
            if (entity.getLastUsedAt() != null) {
                existing.setLastUsedAt(entity.getLastUsedAt());
            }
            return 1;
        }

        private List<Object> params(com.baomidou.mybatisplus.core.conditions.Wrapper<?> wrapper) {
            if (wrapper instanceof com.baomidou.mybatisplus.core.conditions.AbstractWrapper<?, ?, ?> abstractWrapper) {
                abstractWrapper.getSqlSegment();
                return abstractWrapper.getParamNameValuePairs().values().stream()
                        .filter(value -> value != null)
                        .toList();
            }
            return List.of();
        }

        @Override
        public int updateById(AgtOauthGrant entity) {
            AgtOauthGrant existing = grants.get(entity.getId());
            if (existing == null) {
                return 0;
            }
            if (entity.getStatus() != null) {
                existing.setStatus(entity.getStatus());
            }
            if (entity.getRevokedAt() != null) {
                existing.setRevokedAt(entity.getRevokedAt());
            }
            return 1;
        }

        private AgtOauthGrant copy(AgtOauthGrant source) {
            AgtOauthGrant target = new AgtOauthGrant();
            target.setId(source.getId());
            target.setTenantId(source.getTenantId());
            target.setUserId(source.getUserId());
            target.setClientId(source.getClientId());
            target.setScopes(source.getScopes());
            target.setAllowedStoreIdsJson(source.getAllowedStoreIdsJson());
            target.setRefreshTokenHash(source.getRefreshTokenHash());
            target.setStatus(source.getStatus());
            target.setLastUsedAt(source.getLastUsedAt());
            target.setRevokedAt(source.getRevokedAt());
            target.setExpiresAt(source.getExpiresAt());
            target.setCreatedAt(source.getCreatedAt());
            target.setUpdatedAt(source.getUpdatedAt());
            return target;
        }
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
            return List.of();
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
