package com.ld.cardealer.bootstrap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.iam.application.AuthService;
import com.ld.cardealer.infra.privacy.PiiCryptoService;
import com.ld.cardealer.infra.security.DistributedLock;
import com.ld.cardealer.infra.security.JwtTokenProvider;
import com.ld.cardealer.infra.security.RateLimiter;
import com.ld.cardealer.infra.security.SecurityStateStore;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.infra.web.ApiRateLimitInterceptor;
import com.ld.cardealer.infra.port.IamRoleLookupQuery;
import com.ld.cardealer.master.api.CustomerFacade;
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

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class Phase1BSecurityInfraIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private SecurityStateStore securityStateStore;
    @Autowired
    private DistributedLock distributedLock;
    @Autowired
    private RateLimiter rateLimiter;
    @Autowired
    private ApiRateLimitInterceptor apiRateLimitInterceptor;
    @Autowired
    private AuthService authService;
    @Autowired
    private PiiCryptoService piiCryptoService;
    @Autowired
    private CustomerFacade customerFacade;
    @Autowired
    private IamRoleLookupQuery iamRoleLookupQuery;

    @Test
    void loginIssuesStandardJwtAndRefreshRotatesTokensAndLogoutBlacklistsJti() throws Exception {
        JsonNode login = body(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(loginPayload(1001, "sales-a1", PASSWORD)));
        String accessToken = login.get("token").asText();
        String refreshToken = login.get("refreshToken").asText();
        assertThat(login.get("expiresInSeconds").asLong()).isEqualTo(7200L);
        assertThat(accessToken.split("\\.")).hasSize(3);
        assertThat(refreshToken.split("\\.")).hasSize(3);

        JwtTokenProvider.Claims accessClaims = jwtTokenProvider.parseAndVerify(accessToken);
        JwtTokenProvider.Claims refreshClaims = jwtTokenProvider.parseAndVerify(refreshToken);
        assertThat(accessClaims.act()).isEqualTo("ACCESS");
        assertThat(refreshClaims.act()).isEqualTo("REFRESH");
        assertThat(accessClaims.jti()).isNotBlank();
        assertThat(accessClaims.userId()).isEqualTo(3002L);
        assertThat(accessClaims.tenantId()).isEqualTo(1001L);
        assertThat(accessClaims.sid()).isNotBlank();
        assertThat(accessClaims.tokenVersion()).isEqualTo(1L);
        assertThat(accessClaims.expiresAtEpochSeconds() - accessClaims.issuedAtEpochSeconds())
                .isEqualTo(7200L);
        assertThat(refreshClaims.expiresAtEpochSeconds() - refreshClaims.issuedAtEpochSeconds())
                .isEqualTo(604800L);

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Trace-Id", org.hamcrest.Matchers.matchesPattern("[0-9a-f]{32}")));
        assertThat(org.slf4j.MDC.get("traceId")).isNull();

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + refreshToken))
                .andExpect(status().isUnauthorized());

        JsonNode refreshed = body(post("/api/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("refreshToken", refreshToken))));
        String nextAccess = refreshed.get("token").asText();
        String nextRefresh = refreshed.get("refreshToken").asText();
        assertThat(nextAccess).isNotEqualTo(accessToken);
        assertThat(nextRefresh).isNotEqualTo(refreshToken);
        assertThat(securityStateStore.isTokenBlacklisted(refreshClaims.jti())).isTrue();

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + nextAccess))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", refreshToken))))
                .andExpect(status().isUnauthorized());

        JwtTokenProvider.Claims nextAccessClaims = jwtTokenProvider.parseAndVerify(nextAccess);
        mockMvc.perform(post("/api/auth/logout")
                        .header("Authorization", "Bearer " + nextAccess))
                .andExpect(status().isOk());
        assertThat(securityStateStore.isTokenBlacklisted(nextAccessClaims.jti())).isTrue();
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + nextAccess))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", nextRefresh))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void increasingTokenVersionRevokesAllExistingTokensImmediately() throws Exception {
        long tenantId = 1001L;
        long userId = 3002L;
        int originalVersion = jdbcTemplate.queryForObject(
                "SELECT token_version FROM sys_user WHERE tenant_id = ? AND id = ?",
                Integer.class, tenantId, userId);
        try {
            JsonNode login = body(post("/api/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(loginPayload(tenantId, "sales-a1", PASSWORD)));
            String accessToken = login.get("token").asText();
            String refreshToken = login.get("refreshToken").asText();
            mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + accessToken))
                    .andExpect(status().isOk());

            long nextVersion = authService.revokeUserTokens(tenantId, userId);
            assertThat(nextVersion).isEqualTo(originalVersion + 1L);
            mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + accessToken))
                    .andExpect(status().isUnauthorized());
            mockMvc.perform(post("/api/auth/refresh")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("refreshToken", refreshToken))))
                    .andExpect(status().isUnauthorized());
        } finally {
            jdbcTemplate.update("UPDATE sys_user SET token_version = ? WHERE tenant_id = ? AND id = ?",
                    originalVersion, tenantId, userId);
        }
    }

    @Test
    void fiveConsecutiveFailedLoginsLockAccountForFifteenMinutesAndSuccessClearsCounter() throws Exception {
        long tenantId = 1001L;
        String username = "cashier-a1";
        try {
            securityStateStore.clearLoginFailure(String.valueOf(tenantId), username);
            for (int attempt = 1; attempt <= 4; attempt++) {
                mockMvc.perform(post("/api/auth/login")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(loginPayload(tenantId, username, "wrong-password-" + attempt)))
                        .andExpect(status().isBadRequest());
            }
            assertThat(securityStateStore.loginFailureCount(String.valueOf(tenantId), username))
                    .isEqualTo(4L);
            mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginPayload(tenantId, username, "wrong-password-5")))
                    .andExpect(status().isBadRequest());
            assertThat(securityStateStore.isLoginLocked(String.valueOf(tenantId), username)).isTrue();
            Duration remaining = securityStateStore.loginLockRemaining(String.valueOf(tenantId), username);
            assertThat(remaining.toSeconds()).isBetween(890L, 900L);
            mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginPayload(tenantId, username, PASSWORD)))
                    .andExpect(status().isForbidden());

            securityStateStore.clearLoginFailure(String.valueOf(tenantId), username);
            mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginPayload(tenantId, username, "wrong-once")))
                    .andExpect(status().isBadRequest());
            assertThat(securityStateStore.loginFailureCount(String.valueOf(tenantId), username))
                    .isEqualTo(1L);
            mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginPayload(tenantId, username, PASSWORD)))
                    .andExpect(status().isOk());
            assertThat(securityStateStore.loginFailureCount(String.valueOf(tenantId), username))
                    .isZero();
        } finally {
            securityStateStore.clearLoginFailure(String.valueOf(tenantId), username);
        }
    }

    @Test
    void slidingWindowRateLimitReturns429WithRetryAfter() throws Exception {
        RateLimiter.Decision decision = rateLimiter.tryAcquire("rate-test:" + UUID.randomUUID(),
                2, 5);
        assertThat(decision.allowed()).isTrue();
        assertThat(rateLimiter.tryAcquire("rate-test:fixed", 2, 5).allowed()).isTrue();
        assertThat(rateLimiter.tryAcquire("rate-test:fixed", 2, 5).allowed()).isTrue();
        RateLimiter.Decision limited = rateLimiter.tryAcquire("rate-test:fixed", 2, 5);
        assertThat(limited.allowed()).isFalse();
        assertThat(limited.retryAfterSeconds()).isBetween(1L, 5L);

        int originalLimit = 2;
        try {
            setRateLimitField("loginLimit", originalLimit);
            String ip = "198.18." + (Math.abs(UUID.randomUUID().hashCode()) % 250 + 1) + "."
                    + (Math.abs(UUID.randomUUID().hashCode()) % 250 + 1);
            mockMvc.perform(post("/api/auth/login")
                            .header("X-Forwarded-For", ip)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginPayload(1001, "sales-a1", PASSWORD)))
                    .andExpect(status().isOk());
            mockMvc.perform(post("/api/auth/login")
                            .header("X-Forwarded-For", ip)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginPayload(1001, "sales-a1", PASSWORD)))
                    .andExpect(status().isOk());
            mockMvc.perform(post("/api/auth/login")
                            .header("X-Forwarded-For", ip)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginPayload(1001, "sales-a1", PASSWORD)))
                    .andExpect(status().isTooManyRequests())
                    .andExpect(header().exists("Retry-After"));
        } finally {
            setRateLimitField("loginLimit", 100000);
        }
    }

    @Test
    void distributedLockIsMutuallyExclusiveAcrossConcurrentWorkers() throws Exception {
        String key = "lock-test:" + UUID.randomUUID();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch firstAcquired = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        try {
            Future<Boolean> holder = executor.submit(() -> {
                try (DistributedLock.LockHandle handle = distributedLock.tryAcquire(key, Duration.ofSeconds(10))) {
                    if (handle == null) {
                        return false;
                    }
                    firstAcquired.countDown();
                    releaseFirst.await(5, TimeUnit.SECONDS);
                    return true;
                }
            });
            assertThat(firstAcquired.await(5, TimeUnit.SECONDS)).isTrue();
            DistributedLock.LockHandle second = distributedLock.tryAcquire(key, Duration.ofSeconds(10));
            assertThat(second).isNull();
            releaseFirst.countDown();
            assertThat(holder.get(5, TimeUnit.SECONDS)).isTrue();
            DistributedLock.LockHandle afterRelease = distributedLock.tryAcquire(key, Duration.ofSeconds(10));
            assertThat(afterRelease).isNotNull();
            afterRelease.close();
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void customerPiiIsEncryptedAtRestMaskedInListsAndRevealedWithAudit() throws Exception {
        String sales = login(1001, "sales-a1");
        String cashier = login(1001, "cashier-a1");
        String mobile = "1397777" + String.format("%04d", System.nanoTime() % 10000);
        String idCard = "33010219950505" + String.format("%04d", System.nanoTime() % 10000);
        String legacyMobile = "13800001003";
        JsonNode created = body(post("/api/master/customers")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerName":"加密测试客户","mobile":"%s","idCardNo":"%s"}
                        """.formatted(mobile, idCard)));
        long customerId = created.get("id").asLong();
        try {
            Map<String, Object> stored = jdbcTemplate.queryForMap("""
                    SELECT mobile, id_card_no, mobile_hash, id_card_hash
                    FROM mst_customer WHERE id = ?
                    """, customerId);
            assertThat(String.valueOf(stored.get("mobile"))).startsWith("enc:v1:").doesNotContain(mobile);
            assertThat(String.valueOf(stored.get("id_card_no"))).startsWith("enc:v1:").doesNotContain(idCard);
            assertThat(String.valueOf(stored.get("mobile_hash"))).isNotBlank().doesNotContain(mobile);
            assertThat(String.valueOf(stored.get("id_card_hash"))).isNotBlank().doesNotContain(idCard);
            assertThat(jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM mst_customer
                    WHERE id <> ? AND (mobile = ? OR id_card_no = ?)
                    """, Integer.class, customerId, mobile, idCard)).isZero();

            JsonNode list = body(get("/api/master/customers").header("Authorization", "Bearer " + sales));
            JsonNode listed = findById(list, customerId);
            assertThat(listed.get("mobile").asText()).startsWith("139****");
            assertThat(listed.get("idCardNo").asText()).contains("**********");
            JsonNode legacyListed = findById(list, 6003L);
            assertThat(legacyListed.get("mobile").asText()).isEqualTo("138****1003");

            JsonNode legacyRevealed = body(get("/api/master/customers/6003/pii")
                    .header("Authorization", "Bearer " + cashier));
            assertThat(legacyRevealed.get("mobile").asText()).isEqualTo(legacyMobile);

            JsonNode revealed = body(get("/api/master/customers/" + customerId + "/pii")
                    .header("Authorization", "Bearer " + cashier));
            assertThat(revealed.get("mobile").asText()).isEqualTo(mobile);
            assertThat(revealed.get("idCardNo").asText()).isEqualTo(idCard);
            assertThat(jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM sys_audit_log
                    WHERE tenant_id = 1001 AND category = 'SENSITIVE_READ'
                      AND action = 'CUSTOMER_PII_REVEALED' AND target_id = ?
                    """, Integer.class, customerId)).isEqualTo(1);

            JsonNode updated = body(put("/api/master/customers/" + customerId)
                    .header("Authorization", "Bearer " + sales)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"customerName":"加密测试客户改","mobile":"%s","idCardNo":"%s"}
                            """.formatted(mobile, idCard)));
            assertThat(updated.get("customerName").asText()).isEqualTo("加密测试客户改");
            assertThat(updated.get("mobile").asText()).startsWith("139****");
            assertThat(updated.get("idCardNo").asText()).contains("**********");

            JsonNode duplicates = body(get("/api/crm/leads/duplicate-candidates?mobile=" + mobile)
                    .header("Authorization", "Bearer " + sales));
            assertThat(duplicates.isArray()).isTrue();
            TenantContext.set(new TenantContext.CurrentUser(1001L, 3002L, "sales-a1", 1101L,
                    List.of("SALES_CONSULTANT"), "SELF", "HUMAN", null, List.of(1101L), false));
            try {
                assertThat(customerFacade.findByMobile(1001L, mobile)).hasSize(1);
                assertThat(customerFacade.findByMobile(1001L, legacyMobile)).hasSize(1);
            } finally {
                TenantContext.clear();
            }
            assertThat(jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM mst_customer
                    WHERE tenant_id = 1001 AND (mobile LIKE 'enc:v1:%' OR id_card_no LIKE 'enc:v1:%')
                      AND (mobile_hash IS NOT NULL AND mobile_hash <> '')
                      AND (id_card_hash IS NOT NULL AND id_card_hash <> '')
                    """, Integer.class)).isGreaterThan(0);
        } finally {
            jdbcTemplate.update("DELETE FROM sys_audit_log WHERE tenant_id = 1001 AND target_type = 'CUSTOMER' AND target_id = ?",
                    customerId);
            jdbcTemplate.update("DELETE FROM mst_customer WHERE id = ?", customerId);
        }
    }

    @Test
    void traceIdHeaderIsPropagatedOrGeneratedAndMdcIsClearedAfterRequest() throws Exception {
        String traceId = "trace-phase1b-0001";
        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + login(1001, "sales-a1"))
                        .header("X-Trace-Id", traceId))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Trace-Id", traceId));
        assertThat(org.slf4j.MDC.get("traceId")).isNull();
        assertThat(org.slf4j.MDC.get("tenantId")).isNull();

        MvcResult generated = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginPayload(1001, "sales-a1", PASSWORD)))
                .andExpect(status().isOk())
                .andReturn();
        String generatedTrace = generated.getResponse().getHeader("X-Trace-Id");
        assertThat(generatedTrace).isNotBlank();
        assertThat(org.slf4j.MDC.get("traceId")).isNull();

        String wrongSignature = login(1001, "sales-a1") + "tampered";
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + wrongSignature))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void raceConditionOnDuplicateLeadCustomerUsesDistributedLock() throws Exception {
        String gmStore2 = login(1001, "gm-a1");
        String sales = login(1001, "sales-a1");
        String mobile = "1391111" + String.format("%04d", System.nanoTime() % 10000);
        String lockKey = "lock:pii:mobile:1001:" + piiCryptoService.hmacHash(mobile);
        DistributedLock.LockHandle held = distributedLock.tryAcquire(lockKey, Duration.ofSeconds(10));
        assertThat(held).isNotNull();
        try {
            mockMvc.perform(post("/api/crm/leads")
                            .header("Authorization", "Bearer " + gmStore2)
                            .header("X-Store-Id", "1102")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"customerName":"并发客户","mobile":"%s","channelId":8103}
                                    """.formatted(mobile)))
                    .andExpect(status().isConflict());
        } finally {
            held.close();
        }
        JsonNode created = body(post("/api/crm/leads")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerName":"并发客户","mobile":"%s","channelId":8103}
                        """.formatted(mobile)));
        long customerId = created.get("lead").get("customerId").asLong();
        long leadId = created.get("lead").get("id").asLong();
        try {
            assertThat(customerId).isPositive();
        } finally {
            jdbcTemplate.update("DELETE FROM crm_lead_follow_up WHERE lead_id = ?", leadId);
            jdbcTemplate.update("DELETE FROM sys_audit_log WHERE tenant_id = 1001 AND target_id IN (?, ?)",
                    leadId, customerId);
            jdbcTemplate.update("DELETE FROM crm_lead WHERE id = ?", leadId);
            jdbcTemplate.update("DELETE FROM mst_customer WHERE id = ?", customerId);
        }
    }

    @Test
    void iamRoleLookupResolvesRoleCodesWithinCallerTenant() {
        TenantContext.set(new TenantContext.CurrentUser(
                1001L, 3001L, "王集团", 1101L, List.of("GROUP_ADMIN"),
                "ALL_TENANT", "HUMAN", null));
        try {
            assertThat(iamRoleLookupQuery.roleCodes(1001L, List.of(2001L, 2002L)))
                    .containsEntry(2001L, "GROUP_ADMIN")
                    .containsEntry(2002L, "SALES_CONSULTANT");
            TenantContext.set(new TenantContext.CurrentUser(
                    1002L, 3004L, "赵销售", 1201L, List.of("SALES_CONSULTANT"),
                    "SELF", "HUMAN", null));
            assertThat(iamRoleLookupQuery.roleCodes(1002L, List.of(2001L))).isEmpty();
        } finally {
            TenantContext.clear();
        }
    }

    private void setRateLimitField(String field, int value) throws Exception {
        var target = ApiRateLimitInterceptor.class.getDeclaredField(field);
        target.setAccessible(true);
        target.setInt(apiRateLimitInterceptor, value);
    }

    private JsonNode findById(JsonNode array, long id) {
        for (JsonNode node : array) {
            if (node.path("id").asLong() == id) {
                return node;
            }
        }
        throw new AssertionError("Missing item id " + id);
    }

    private String login(long tenantId, String username) throws Exception {
        JsonNode body = body(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(loginPayload(tenantId, username, PASSWORD)));
        return body.get("token").asText();
    }

    private String loginPayload(long tenantId, String username, String password) throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "tenantId", String.valueOf(tenantId), "username", username, "password", password));
    }

    private JsonNode body(MockHttpServletRequestBuilder builder) throws Exception {
        String json = mockMvc.perform(builder)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).get("data");
    }
}
