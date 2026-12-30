package com.ld.cardealer.bootstrap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
@Transactional
class PlatformIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void platformTokenAndTenantTokenAreIsolated() throws Exception {
        String platform = platformLogin("platform-admin");
        String tenant = tenantLogin(1001, "sales-a1");

        body(get("/api/platform/tenants").header("Authorization", "Bearer " + platform));
        mockMvc.perform(get("/api/vehicles").header("Authorization", "Bearer " + platform))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/platform/tenants").header("Authorization", "Bearer " + tenant))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/platform/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"platform-admin\",\"password\":\"wrong\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createTenantProvisionsStoreRolesAndAdmin() throws Exception {
        String platform = platformLogin("platform-admin");
        String code = "TENANT_CREATE_" + System.nanoTime();
        String adminUsername = "admin_" + System.nanoTime();

        JsonNode created = body(post("/api/platform/tenants")
                .header("Authorization", "Bearer " + platform)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"tenantCode":"%s","tenantName":"新开通集团","contactName":"联系人",
                         "contactMobile":"13800009999","planId":8101,"maxStores":2,"maxUsers":20,
                         "expiredAt":"2027-12-31 23:59:59",
                         "firstStoreCode":"S1","firstStoreName":"首店",
                         "adminUsername":"%s","adminPassword":"demo1234","adminRealName":"新管理员"}
                        """.formatted(code, adminUsername)));
        long tenantId = created.get("id").asLong();
        assertThat(created.get("tenantCode").asText()).isEqualTo(code);
        assertThat(created.get("storeCount").asLong()).isEqualTo(1L);
        assertThat(created.get("userCount").asLong()).isEqualTo(1L);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_role WHERE tenant_id = ?", Integer.class, tenantId)).isEqualTo(11);
        String adminToken = tenantLogin(tenantId, adminUsername);
        JsonNode me = body(get("/api/auth/me").header("Authorization", "Bearer " + adminToken));
        assertThat(me.get("tenantName").asText()).isEqualTo("新开通集团");
        assertThat(me.get("roles").toString()).contains("GROUP_ADMIN");
        assertThat(me.get("storeName").asText()).isEqualTo("首店");

        mockMvc.perform(post("/api/platform/tenants")
                        .header("Authorization", "Bearer " + platform)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tenantCode":"%s","tenantName":"重复","planId":8101,
                                 "firstStoreCode":"S2","firstStoreName":"二店",
                                 "adminUsername":"other_%s","adminPassword":"demo1234"}
                                """.formatted(code, System.nanoTime())))
                .andExpect(status().isConflict());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM plt_audit_log WHERE target_tenant_id = ? AND action = 'TENANT_CREATED'",
                Integer.class, tenantId)).isEqualTo(1);
    }

    @Test
    void suspendResumeAndQuotaGuardsTakeEffect() throws Exception {
        String platform = platformLogin("platform-admin");
        long tenantId = 1002L;

        mockMvc.perform(put("/api/platform/tenants/" + tenantId)
                        .header("Authorization", "Bearer " + platform)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"maxStores\":0}"))
                .andExpect(status().isBadRequest());

        body(post("/api/platform/tenants/" + tenantId + "/suspend")
                .header("Authorization", "Bearer " + platform));
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantId\":1002,\"username\":\"sales-b1\",\"password\":\"%s\"}"
                                .formatted(PASSWORD)))
                .andExpect(status().isForbidden());

        jdbcTemplate.update("UPDATE plt_tenant SET expired_at = ? WHERE id = 1002",
                LocalDateTime.now().minusDays(1));
        body(post("/api/platform/tenants/" + tenantId + "/resume")
                .header("Authorization", "Bearer " + platform));
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantId\":1002,\"username\":\"sales-b1\",\"password\":\"%s\"}"
                                .formatted(PASSWORD)))
                .andExpect(status().isForbidden());
        jdbcTemplate.update("UPDATE plt_tenant SET expired_at = ? WHERE id = 1002",
                LocalDateTime.of(2027, 12, 31, 23, 59, 59));
        String token = tenantLogin(tenantId, "sales-b1");
        body(get("/api/auth/me").header("Authorization", "Bearer " + token));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM plt_audit_log WHERE target_tenant_id = 1002 AND action IN ('TENANT_SUSPENDED','TENANT_RESUMED')",
                Integer.class)).isEqualTo(2);
    }

    @Test
    void supportGrantAllowsReadOnlyImpersonationAndRevocationKillsSession() throws Exception {
        String platform = platformLogin("platform-admin");
        String tenantAdmin = tenantLogin(1001, "admin-a");
        String nonAdmin = tenantLogin(1001, "sales-a1");

        mockMvc.perform(post("/api/support-grants")
                        .header("Authorization", "Bearer " + nonAdmin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"grantScope\":\"READ_ONLY\",\"reason\":\"no\",\"durationHours\":2}"))
                .andExpect(status().isForbidden());

        JsonNode grant = body(post("/api/support-grants")
                .header("Authorization", "Bearer " + tenantAdmin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"grantScope\":\"READ_ONLY\",\"reason\":\"排查工单\",\"durationHours\":2}"));
        long grantId = grant.get("id").asLong();
        assertThat(grant.get("status").asText()).isEqualTo("ACTIVE");

        JsonNode impersonation = body(post("/api/platform/support-grants/" + grantId + "/impersonate")
                .header("Authorization", "Bearer " + platform));
        String supportToken = impersonation.get("token").asText();
        assertThat(impersonation.get("tenantId").asLong()).isEqualTo(1001L);
        assertThat(impersonation.get("grantScope").asText()).isEqualTo("READ_ONLY");

        body(get("/api/vehicles").header("Authorization", "Bearer " + supportToken));
        JsonNode me = body(get("/api/auth/me").header("Authorization", "Bearer " + supportToken));
        assertThat(me.get("roles").toString()).contains("GROUP_ADMIN");
        mockMvc.perform(post("/api/vehicles/5001/pdi?status=PASSED")
                        .header("Authorization", "Bearer " + supportToken))
                .andExpect(status().isForbidden());

        Integer impersonatedAudits = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log
                WHERE tenant_id = 1001 AND actor_type = 'IMPERSONATED' AND delegated_by_user_id = 8201
                """, Integer.class);
        assertThat(impersonatedAudits).isGreaterThan(0);

        body(post("/api/support-grants/" + grantId + "/revoke")
                .header("Authorization", "Bearer " + tenantAdmin));
        mockMvc.perform(get("/api/vehicles").header("Authorization", "Bearer " + supportToken))
                .andExpect(status().isUnauthorized());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM plt_support_grant WHERE id = ?", String.class, grantId))
                .isEqualTo("REVOKED");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM plt_support_session WHERE grant_id = ?", Integer.class, grantId))
                .isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM plt_audit_log WHERE action = 'SUPPORT_IMPERSONATE' AND target_tenant_id = 1001",
                Integer.class)).isGreaterThan(0);
    }

    @Test
    void plansCanBeCreatedAndUpdatedAndTenantUsageIsComputed() throws Exception {
        String platform = platformLogin("platform-admin");
        String code = "PLAN_" + System.nanoTime();
        JsonNode plan = body(post("/api/platform/plans")
                .header("Authorization", "Bearer " + platform)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"planCode":"%s","planName":"测试套餐","defaultMaxStores":3,
                         "defaultMaxUsers":30,"status":"ACTIVE"}
                        """.formatted(code)));
        long planId = plan.get("id").asLong();
        JsonNode updated = body(put("/api/platform/plans/" + planId)
                .header("Authorization", "Bearer " + platform)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"planCode":"%s","planName":"测试套餐改","defaultMaxStores":4,
                         "defaultMaxUsers":40,"status":"ACTIVE"}
                        """.formatted(code)));
        assertThat(updated.get("default_max_stores")).satisfiesAnyOf(
                v -> assertThat(v).isEqualTo(4),
                v -> assertThat(String.valueOf(v)).isEqualTo("4"));
        assertThat(plan.has("extra_json")).isFalse();
        assertThat(updated.has("extra_json")).isFalse();
        JsonNode tenants = body(get("/api/platform/tenants")
                .header("Authorization", "Bearer " + platform));
        assertThat(tenants.size()).isGreaterThanOrEqualTo(2);
        assertThat(tenants).anyMatch(t -> t.get("id").asLong() == 1001L
                && t.get("storeCount").asLong() == 3L
                && t.get("userCount").asLong() >= 9L);
        body(get("/api/platform/tenants/1001").header("Authorization", "Bearer " + platform));
    }

    private String platformLogin(String username) throws Exception {
        JsonNode body = body(post("/api/platform/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, PASSWORD)));
        return body.get("token").asText();
    }

    private String tenantLogin(long tenantId, String username) throws Exception {
        JsonNode body = body(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"tenantId\":%d,\"username\":\"%s\",\"password\":\"%s\"}"
                        .formatted(tenantId, username, PASSWORD)));
        return body.get("token").asText();
    }

    private JsonNode body(MockHttpServletRequestBuilder builder) throws Exception {
        String json = mockMvc.perform(builder)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).get("data");
    }
}
