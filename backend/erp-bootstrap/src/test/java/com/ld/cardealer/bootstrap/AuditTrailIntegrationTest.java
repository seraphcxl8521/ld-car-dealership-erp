package com.ld.cardealer.bootstrap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.infra.tenant.TenantContext;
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

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
@Transactional
class AuditTrailIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void ac1MissingWriteEndpointsAndAuthFlowsAllLeaveAuditTrail() throws Exception {
        JsonNode login = rawBody(post("/api/auth/login")
                .header("X-Forwarded-For", "203.0.113.9")
                .header("X-Trace-Id", "trace-ac1-12345678")
                .contentType(MediaType.APPLICATION_JSON)
                .content(loginPayload(1001, "admin-a", PASSWORD)));
        String token = login.get("token").asText();
        String refreshToken = login.get("refreshToken").asText();

        Map<String, Object> loginAudit = jdbcTemplate.queryForMap("""
                SELECT client_ip, trace_id, category, result FROM sys_audit_log
                WHERE tenant_id = 1001 AND action = 'AUTH_LOGIN_SUCCESS'
                ORDER BY created_at DESC LIMIT 1
                """);
        assertThat(loginAudit.get("client_ip")).isEqualTo("203.0.113.9");
        assertThat(loginAudit.get("trace_id")).isEqualTo("trace-ac1-12345678");
        assertThat(loginAudit.get("category")).isEqualTo("AUTH");
        assertThat(loginAudit.get("result")).isEqualTo("SUCCESS");

        JsonNode loginAgain = rawBody(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(loginPayload(1001, "admin-a", PASSWORD)));
        String generatedTrace = jdbcTemplate.queryForObject("""
                SELECT trace_id FROM sys_audit_log
                WHERE tenant_id = 1001 AND action = 'AUTH_LOGIN_SUCCESS'
                ORDER BY created_at DESC, id DESC LIMIT 1
                """, String.class);
        assertThat(generatedTrace).matches("[0-9a-f]{32}");
        assertThat(loginAgain.get("token").asText()).isNotBlank();

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginPayload(1001, "admin-a", "wrong-password")))
                .andExpect(status().isBadRequest());
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log
                WHERE tenant_id = 1001 AND action = 'AUTH_LOGIN_FAILED' AND result = 'FAIL'
                """, Integer.class)).isGreaterThanOrEqualTo(1);

        rawBody(post("/api/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("refreshToken", refreshToken))));
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log
                WHERE tenant_id = 1001 AND action = 'AUTH_REFRESH' AND result = 'SUCCESS'
                """, Integer.class)).isGreaterThanOrEqualTo(1);

        rawBody(put("/api/auth/store")
                .header("Authorization", "Bearer " + token)
                .param("storeId", "1102"));
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log
                WHERE tenant_id = 1001 AND action = 'AUTH_SWITCH_STORE'
                """, Integer.class)).isGreaterThanOrEqualTo(1);

        String sales = login(1001, "sales-a1");
        rawBody(put("/api/crm/leads/8301")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"intentionLevel\":\"B\"}"));
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log
                WHERE tenant_id = 1001 AND action = 'CRM_LEAD_UPDATED'
                """, Integer.class)).isGreaterThanOrEqualTo(1);

        String admin = login(1001, "admin-a");
        rawBody(put("/api/crm/care-rules/8501")
                .header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"advanceDays\":20}"));
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log
                WHERE tenant_id = 1001 AND action = 'CRM_CARE_RULE_UPDATED'
                """, Integer.class)).isGreaterThanOrEqualTo(1);

        String sa = login(1001, "sa-a1");
        JsonNode appointment = rawBody(post("/api/crm/appointments")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"careTaskId":8601,"appointedAt":"2027-01-15 10:00:00",
                         "serviceType":"MAINTENANCE","remark":"AC1"}
                        """));
        long apptId = appointment.get("id").asLong();
        rawBody(put("/api/crm/appointments/" + apptId + "/reschedule")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"appointedAt\":\"2027-01-16 10:00:00\"}"));
        rawBody(post("/api/crm/appointments/" + apptId + "/cancel")
                .header("Authorization", "Bearer " + sa));
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log
                WHERE tenant_id = 1001 AND action IN
                ('CRM_APPOINTMENT_CREATED','CRM_APPOINTMENT_RESCHEDULED','CRM_APPOINTMENT_CANCELLED')
                """, Integer.class)).isGreaterThanOrEqualTo(3);

        String advisor = login(1001, "sa-a1");
        long woId = 7001L;
        String originalStatus = jdbcTemplate.queryForObject(
                "SELECT status FROM aft_work_order WHERE id = ?", String.class, woId);
        jdbcTemplate.update("UPDATE aft_work_order SET status = 'ESTIMATED' WHERE id = ?", woId);
        rawBody(post("/api/aftersales/work-orders/" + woId + "/contracts")
                .header("Authorization", "Bearer " + advisor));
        jdbcTemplate.update("UPDATE aft_work_order SET status = ? WHERE id = ?", originalStatus, woId);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log
                WHERE tenant_id = 1001 AND action = 'AFT_CONTRACT_CREATED'
                """, Integer.class)).isGreaterThanOrEqualTo(1);

        JsonNode stocktake = rawBody(post("/api/aftersales/stocktakes")
                .header("Authorization", "Bearer " + login(1001, "parts-a1"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"warehouseId\":5501,\"scopeType\":\"FULL\",\"blind\":true}"));
        long stocktakeId = stocktake.get("order").get("id").asLong();
        long itemId = stocktake.get("items").get(0).get("id").asLong();
        rawBody(post("/api/aftersales/stocktakes/" + stocktakeId + "/count")
                .header("Authorization", "Bearer " + login(1001, "parts-a1"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"items\":[{\"itemId\":%d,\"countedQty\":5,\"remark\":\"AC1\"}]}"
                        .formatted(itemId)));
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log
                WHERE tenant_id = 1001 AND action = 'AFT_STOCKTAKE_COUNTED'
                """, Integer.class)).isGreaterThanOrEqualTo(1);

        String hradmin = login(1001, "hradmin-a");
        rawBody(post("/api/hr/sync/organization")
                .header("Authorization", "Bearer " + hradmin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"storeId\":1101}"));
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log
                WHERE tenant_id = 1001 AND action = 'HR_ORG_SYNC_TRIGGERED'
                """, Integer.class)).isGreaterThanOrEqualTo(1);

        rawBody(post("/api/analytics/recalc")
                .header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"storeId\":1101,\"statDate\":\"2026-12-21\",\"accountingPeriod\":\"2026-12\"}"));
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log
                WHERE tenant_id = 1001 AND action = 'ANALYTICS_MANUAL_RECALC'
                """, Integer.class)).isGreaterThanOrEqualTo(1);

        rawBody(post("/api/auth/logout").header("Authorization", "Bearer " + sales));
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log
                WHERE tenant_id = 1001 AND action = 'AUTH_LOGOUT'
                """, Integer.class)).isGreaterThanOrEqualTo(1);

        rawBody(post("/api/platform/auth/login")
                .header("X-Trace-Id", "trace-plt-12345678")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"platform-admin\",\"password\":\"%s\"}".formatted(PASSWORD)));
        mockMvc.perform(post("/api/platform/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"platform-admin\",\"password\":\"wrong\"}"))
                .andExpect(status().isBadRequest());
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM plt_audit_log
                WHERE action = 'PLATFORM_LOGIN_SUCCESS'
                """, Integer.class)).isGreaterThanOrEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM plt_audit_log
                WHERE action = 'PLATFORM_LOGIN_FAILED' AND result = 'FAIL'
                """, Integer.class)).isGreaterThanOrEqualTo(1);

        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT client_ip, trace_id FROM sys_audit_log
                WHERE tenant_id = 1001 AND action IN
                ('AUTH_LOGIN_SUCCESS','CRM_LEAD_UPDATED','CRM_CARE_RULE_UPDATED',
                 'CRM_APPOINTMENT_CREATED','AFT_CONTRACT_CREATED','AFT_STOCKTAKE_COUNTED',
                 'HR_ORG_SYNC_TRIGGERED','ANALYTICS_MANUAL_RECALC','AUTH_LOGOUT')
                """);
        assertThat(rows).isNotEmpty().allSatisfy(row -> {
            assertThat(row.get("client_ip")).isNotNull();
            assertThat(String.valueOf(row.get("client_ip"))).isNotBlank();
            assertThat(row.get("trace_id")).isNotNull();
            assertThat(String.valueOf(row.get("trace_id"))).isNotBlank();
        });
    }

    @Test
    void ac2ForbiddenRequestsWriteIndependentFailureAuditAndRiskLevelsAreCorrect() throws Exception {
        String sales = login(1001, "sales-a1");
        mockMvc.perform(post("/api/iam/users/3002/status")
                        .header("Authorization", "Bearer " + sales)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isForbidden());

        Map<String, Object> fail = jdbcTemplate.queryForMap("""
                SELECT result, risk_level, category, client_ip, trace_id
                FROM sys_audit_log
                WHERE tenant_id = 1001 AND result = 'FAIL' AND risk_level = 'HIGH'
                ORDER BY created_at DESC, id DESC LIMIT 1
                """);
        assertThat(fail.get("result")).isEqualTo("FAIL");
        assertThat(fail.get("risk_level")).isEqualTo("HIGH");
        assertThat(fail.get("client_ip")).isNotNull();
        assertThat(fail.get("trace_id")).isNotNull();

        String gfinance = login(1001, "gfinance-a");
        mockMvc.perform(get("/api/analytics/export")
                        .header("Authorization", "Bearer " + gfinance)
                        .param("report", "operating"))
                .andExpect(status().isOk());
        Map<String, Object> sensitive = jdbcTemplate.queryForMap("""
                SELECT risk_level, category FROM sys_audit_log
                WHERE tenant_id = 1001 AND action = 'ANALYTICS_EXPORTED'
                ORDER BY created_at DESC, id DESC LIMIT 1
                """);
        assertThat(sensitive.get("category")).isEqualTo("SENSITIVE_READ");
        assertThat(sensitive.get("risk_level")).isEqualTo("SENSITIVE_READ");
    }

    @Test
    void ac3HighRiskChangesHaveSanitizedStructuredDiffsAndQueryReturnsThem() throws Exception {
        String admin = login(1001, "admin-a");
        rawBody(post("/api/iam/users/3002/status")
                .header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"DISABLED\"}"));
        rawBody(post("/api/iam/users/3002/status")
                .header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"ACTIVE\"}"));
        JsonNode price = rawBody(put("/api/sales-orders/7101/price")
                .header("Authorization", "Bearer " + admin)
                .header("X-Trace-Id", "trace-ac3-diff-12345678")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"newSalePriceCents\":15800000,\"reason\":\"AC3 price test 13800001234 idNo=330102199001011234\"}"));
        assertThat(price.get("vehicleSalePriceCents").asLong()).isEqualTo(15800000L);

        String traceId = "trace-ac3-diff-12345678";
        JsonNode page = rawBody(get("/api/audit-logs")
                .header("Authorization", "Bearer " + admin)
                .param("action", "SALES_ORDER_UPDATE_PRICE")
                .param("size", "10"));
        JsonNode row = page.get("items").get(0);
        assertThat(row.get("riskLevel").asText()).isEqualTo("HIGH");
        assertThat(row.get("changedFields").isArray()).isTrue();
        JsonNode fields = row.get("changedFields");
        assertThat(fields.toString()).contains("vehicleSalePriceCents");
        assertThat(fields.toString()).contains("15800000");
        assertThat(fields.toString()).doesNotContain("13800001234");
        assertThat(fields.toString()).doesNotContain("330102199001011234");
        assertThat(row.get("traceId").asText()).isEqualTo(traceId);
    }

    @Test
    void ac4AuditQueriesRespectRoleScopeAndSupportVinLifecycle() throws Exception {
        String admin = login(1001, "admin-a");
        String gm = login(1001, "gm-a1");
        String sales = login(1001, "sales-a1");

        rawBody(put("/api/sales-orders/7101/price")
                .header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"newSalePriceCents\":15700000,\"reason\":\"AC4 VIN lifecycle\"}"));

        String gm2Token = login(1001, "gm-a1", 1102L);
        mockMvc.perform(get("/api/audit-logs")
                        .header("Authorization", "Bearer " + gm2Token)
                        .header("X-Store-Id", "1102"))
                .andExpect(status().isOk());
        jdbcTemplate.update("""
                INSERT INTO sys_audit_log
                (id, tenant_id, store_id, category, risk_level, operator_id, operator_name,
                 action, target_type, target_id, biz_no, summary, result, actor_type,
                 client_ip, trace_id, created_at, updated_at)
                VALUES (?, 1001, 1102, 'WRITE', 'NORMAL', 3005, '张店总', 'STORE2_TEST',
                        'STORE', 1102, 'STORE2-TEST', 'Store 2 log', 'SUCCESS', 'HUMAN',
                        '127.0.0.1', 'trace-store2-test-1234', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, System.nanoTime());

        JsonNode adminPage = rawBody(get("/api/audit-logs")
                .header("Authorization", "Bearer " + admin)
                .param("size", "100"));
        assertThat(adminPage.get("items").size()).isGreaterThan(0);
        assertThat(adminPage.get("items").toString()).contains("\"storeId\":\"1101\"");
        assertThat(adminPage.get("items").toString()).contains("\"storeId\":\"1102\"");

        JsonNode gmPage = rawBody(get("/api/audit-logs")
                .header("Authorization", "Bearer " + gm)
                .param("size", "100"));
        assertThat(gmPage.get("items").toString()).doesNotContain("\"storeId\":\"1102\"");
        mockMvc.perform(get("/api/audit-logs").header("Authorization", "Bearer " + sales))
                .andExpect(status().isForbidden());

        JsonNode vinTimeline = rawBody(get("/api/audit-logs/vin/VIN-GEELY-XY-001")
                .header("Authorization", "Bearer " + admin));
        assertThat(vinTimeline.isArray()).isTrue();
        assertThat(vinTimeline.size()).isGreaterThan(0);
        assertThat(vinTimeline.toString()).contains("VIN-GEELY-XY-001");
    }

    @Test
    void ac5TargetTimelineHidesCostSensitiveEntriesWithoutCostPermission() throws Exception {
        String gm = login(1001, "gm-a1");
        String sales = login(1001, "sales-a1");

        rawBody(put("/api/sales-orders/7101/price")
                .header("Authorization", "Bearer " + gm)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"newSalePriceCents\":15900000,\"reason\":\"AC5 price\"}"));

        JsonNode gmTimeline = rawBody(get("/api/audit-logs/target")
                .header("Authorization", "Bearer " + gm)
                .param("targetType", "SALES_ORDER")
                .param("targetId", "7101"));
        assertThat(gmTimeline.toString()).contains("SALES_ORDER_UPDATE_PRICE");

        JsonNode salesTimeline = rawBody(get("/api/audit-logs/target")
                .header("Authorization", "Bearer " + sales)
                .param("targetType", "SALES_ORDER")
                .param("targetId", "7101"));
        assertThat(salesTimeline.toString()).doesNotContain("SALES_ORDER_UPDATE_PRICE");
    }

    private String login(long tenantId, String username) throws Exception {
        return login(tenantId, username, null);
    }

    private String login(long tenantId, String username, Long storeId) throws Exception {
        String payload = storeId == null
                ? loginPayload(tenantId, username, PASSWORD)
                : "{\"tenantId\":%d,\"username\":\"%s\",\"password\":\"%s\",\"storeId\":\"%d\"}"
                        .formatted(tenantId, username, PASSWORD, storeId);
        JsonNode login = rawBody(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload));
        return login.get("token").asText();
    }

    private String loginPayload(long tenantId, String username, String password) {
        return "{\"tenantId\":%d,\"username\":\"%s\",\"password\":\"%s\"}"
                .formatted(tenantId, username, password);
    }

    private JsonNode rawBody(MockHttpServletRequestBuilder builder) throws Exception {
        String json = mockMvc.perform(builder)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).get("data");
    }
}
