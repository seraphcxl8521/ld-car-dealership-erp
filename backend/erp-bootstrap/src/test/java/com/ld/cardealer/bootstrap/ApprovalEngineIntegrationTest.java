package com.ld.cardealer.bootstrap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.approval.api.ApprovalFacade;
import com.ld.cardealer.infra.tenant.TenantContext;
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

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class ApprovalEngineIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ApprovalFacade approvalFacade;

    @Test
    void ruleCrudMatchesStoreAndConditionsAndSupportsMultiStepApproval() throws Exception {
        String admin = login(1001, "admin-a");
        String gm = login(1001, "gm-a1");
        String gfinance = login(1001, "gfinance-a");
        String sales = login(1001, "sales-a1");

        long ruleId = createRule(admin, 0, "TEST_APPROVAL", "测试审批",
                "{\"amount_cents\":{\"gte\":1000}}",
                "[{\"step\":1,\"role\":\"STORE_GM\"},{\"step\":2,\"role\":\"STORE_FINANCE\"}]", 10, "ACTIVE");

        // below threshold -> no matching rule, fail-closed
        assertThatThrownBy(() -> requestAs(3002L, "sales-a1", 1101L, List.of("SALES_CONSULTANT"),
                new ApprovalFacade.ApprovalRequest("TEST_APPROVAL", 99001L, "T-1", "低额",
                        "{}", Map.of("amount_cents", 999))))
                .isInstanceOf(com.ld.cardealer.common.BizException.class)
                .hasMessageContaining("not configured");

        // matching condition -> PENDING with two tasks
        ApprovalFacade.ApprovalResult created = requestAs(3002L, "sales-a1", 1101L,
                List.of("SALES_CONSULTANT"),
                new ApprovalFacade.ApprovalRequest("TEST_APPROVAL", 99001L, "T-1", "高额",
                        "{}", Map.of("amount_cents", 5000)));
        long instanceId = created.instanceId();
        assertThat(created.status()).isEqualTo("PENDING");
        assertThat(created.tasks()).hasSize(2);
        assertThat(created.tasks().get(0).roleCode()).isEqualTo("STORE_GM");
        assertThat(created.tasks().get(1).roleCode()).isEqualTo("STORE_FINANCE");

        // duplicate pending rejected
        assertThatThrownBy(() -> requestAs(3002L, "sales-a1", 1101L, List.of("SALES_CONSULTANT"),
                new ApprovalFacade.ApprovalRequest("TEST_APPROVAL", 99001L, "T-1", "重复",
                        "{}", Map.of("amount_cents", 5000))))
                .isInstanceOf(com.ld.cardealer.common.BizException.class)
                .hasMessageContaining("already pending");

        // step 1: unauthorized sales rejected, GM approved
        mockMvc.perform(post("/api/approvals/" + instanceId + "/approve")
                        .header("Authorization", "Bearer " + sales)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\":\"sales\"}"))
                .andExpect(status().isForbidden());
        body(post("/api/approvals/" + instanceId + "/approve")
                .header("Authorization", "Bearer " + gm)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"gm ok\"}"));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM apr_instance WHERE id = ?", String.class, instanceId))
                .isEqualTo("PENDING");

        // step 2: GROUP_FINANCE acts as eligible finance role
        body(post("/api/approvals/" + instanceId + "/approve")
                .header("Authorization", "Bearer " + gfinance)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"finance ok\"}"));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM apr_instance WHERE id = ?", String.class, instanceId))
                .isEqualTo("APPROVED");
        mockMvc.perform(post("/api/approvals/" + instanceId + "/approve")
                        .header("Authorization", "Bearer " + gfinance)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\":\"again\"}"))
                .andExpect(status().isConflict());

        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log WHERE action IN
                ('APPROVAL_REQUESTED','APPROVAL_STEP_APPROVED','APPROVAL_COMPLETED')
                  AND target_id = ?
                """, Integer.class, instanceId)).isGreaterThanOrEqualTo(4);

        // update rule and soft-disable
        JsonNode updated = body(put("/api/approvals/rules/" + ruleId)
                .header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"storeId":0,"bizType":"TEST_APPROVAL","ruleName":"测试审批-更新",
                         "conditionJson":"{\\"amount_cents\\":{\\"gte\\":2000}}",
                         "stepsJson":"[{\\"step\\":1,\\"role\\":\\"STORE_GM\\"}]","priority":5,"status":"INACTIVE"}
                        """));
        assertThat(updated.get("status").asText()).isEqualTo("INACTIVE");
        assertThat(updated.get("priority").asInt()).isEqualTo(5);

        // non-admin cannot list rules
        mockMvc.perform(get("/api/approvals/rules")
                        .header("Authorization", "Bearer " + sales))
                .andExpect(status().isForbidden());
    }

    @Test
    void approvalCanBeWithdrawnBeforeAnyStepAndCancelledAfter() throws Exception {
        String admin = login(1001, "admin-a");
        String sales = login(1001, "sales-a1");
        String gm = login(1001, "gm-a1");

        createRule(admin, 0, "TEST_WITHDRAW", "撤回测试", null,
                "[{\"step\":1,\"role\":\"STORE_GM\"},{\"step\":2,\"role\":\"STORE_FINANCE\"}]", 20, "ACTIVE");

        ApprovalFacade.ApprovalResult created = requestAs(3002L, "sales-a1", 1101L,
                List.of("SALES_CONSULTANT"),
                new ApprovalFacade.ApprovalRequest("TEST_WITHDRAW", 99002L, "W-1", "撤回",
                        "{}", Map.of()));
        long instanceId = created.instanceId();

        mockMvc.perform(post("/api/approvals/" + instanceId + "/withdraw")
                        .header("Authorization", "Bearer " + gm)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"not applicant\"}"))
                .andExpect(status().isForbidden());
        body(post("/api/approvals/" + instanceId + "/withdraw")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"changed mind\"}"));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM apr_instance WHERE id = ?", String.class, instanceId))
                .isEqualTo("CANCELLED");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT cancel_reason FROM apr_instance WHERE id = ?", String.class, instanceId))
                .contains("WITHDRAWN");

        // second instance: approve first step then withdraw/cancel is rejected
        ApprovalFacade.ApprovalResult created2 = requestAs(3002L, "sales-a1", 1101L,
                List.of("SALES_CONSULTANT"),
                new ApprovalFacade.ApprovalRequest("TEST_WITHDRAW", 99003L, "W-2", "撤回2",
                        "{}", Map.of()));
        long instanceId2 = created2.instanceId();
        body(post("/api/approvals/" + instanceId2 + "/approve")
                .header("Authorization", "Bearer " + gm)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"gm\"}"));
        mockMvc.perform(post("/api/approvals/" + instanceId2 + "/withdraw")
                        .header("Authorization", "Bearer " + sales)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"too late\"}"))
                .andExpect(status().isConflict());
        body(post("/api/approvals/" + instanceId2 + "/cancel")
                .header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"business cancelled\"}"));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM apr_instance WHERE id = ?", String.class, instanceId2))
                .isEqualTo("CANCELLED");
    }

    @Test
    void todoAndMineListsAreScopedByRoleStoreAndApplicant() throws Exception {
        String admin = login(1001, "admin-a");
        String sales = login(1001, "sales-a1");
        String gm = login(1001, "gm-a1");

        createRule(admin, 0, "TEST_TODO", "待办测试", null,
                "[{\"step\":1,\"role\":\"STORE_GM\"}]", 30, "ACTIVE");
        ApprovalFacade.ApprovalResult created = requestAs(3002L, "sales-a1", 1101L,
                List.of("SALES_CONSULTANT"),
                new ApprovalFacade.ApprovalRequest("TEST_TODO", 99004L, "TODO-1", "待办",
                        "{}", Map.of()));
        long instanceId = created.instanceId();

        JsonNode gmTodo = body(get("/api/approvals/todo?page=1&size=50")
                .header("Authorization", "Bearer " + gm));
        assertThat(gmTodo.get("items").findValuesAsText("bizNo")).contains("TODO-1");
        JsonNode salesTodo = body(get("/api/approvals/todo?page=1&size=50")
                .header("Authorization", "Bearer " + sales));
        assertThat(salesTodo.get("items").findValuesAsText("bizNo")).doesNotContain("TODO-1");

        JsonNode mine = body(get("/api/approvals/mine?page=1&size=50")
                .header("Authorization", "Bearer " + sales));
        assertThat(mine.get("items").findValuesAsText("bizNo")).contains("TODO-1");
        JsonNode filteredTodo = body(get("/api/approvals/todo?page=1&size=50&bizType=TEST_TODO&keyword=TODO-1")
                .header("Authorization", "Bearer " + gm));
        assertThat(filteredTodo.get("items").findValuesAsText("bizNo")).contains("TODO-1");
        JsonNode emptyTodo = body(get("/api/approvals/todo?keyword=NO-SUCH-APPROVAL")
                .header("Authorization", "Bearer " + gm));
        assertThat(emptyTodo.get("total").asLong()).isZero();
        JsonNode pagedMine = body(get("/api/approvals/mine?page=1&size=1")
                .header("Authorization", "Bearer " + sales));
        assertThat(pagedMine.get("page").asInt()).isEqualTo(1);
        assertThat(pagedMine.get("size").asInt()).isEqualTo(1);
        assertThat(pagedMine.get("items").size()).isLessThanOrEqualTo(1);
        org.springframework.test.web.servlet.MvcResult approvalExport = mockMvc.perform(
                        get("/api/approvals/export?scope=todo")
                                .header("Authorization", "Bearer " + gm))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.request()
                        .asyncStarted())
                .andReturn();
        String approvalsCsv = new String(mockMvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                .asyncDispatch(approvalExport))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray(),
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(approvalsCsv).startsWith("\uFEFF业务单号,业务类型,标题")
                .contains("TODO-1", "TEST_TODO");
        JsonNode detail = body(get("/api/approvals/" + instanceId)
                .header("Authorization", "Bearer " + gm));
        assertThat(detail.get("bizType").asText()).isEqualTo("TEST_TODO");
        assertThat(detail.get("tasks")).hasSize(1);

        // cross-tenant user cannot see it
        String otherTenant = login(1002, "sales-b1");
        mockMvc.perform(get("/api/approvals/" + instanceId)
                        .header("Authorization", "Bearer " + otherTenant))
                .andExpect(status().isNotFound());
    }

    private ApprovalFacade.ApprovalResult requestAs(long userId, String userName, long storeId,
                                                     List<String> roles,
                                                     ApprovalFacade.ApprovalRequest request) {
        TenantContext.CurrentUser previous = TenantContext.peek();
        TenantContext.set(new TenantContext.CurrentUser(
                1001L, userId, userName, storeId, roles, "STORE", "HUMAN", null));
        try {
            return approvalFacade.request(request);
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }

    private long createRule(String token, long storeId, String bizType, String name,
                            String condition, String steps, int priority, String status) throws Exception {
        String payload = objectMapper.writeValueAsString(Map.of(
                "storeId", storeId,
                "bizType", bizType,
                "ruleName", name,
                "conditionJson", condition == null ? "" : condition,
                "stepsJson", steps,
                "priority", priority,
                "status", status));
        JsonNode created = body(post("/api/approvals/rules")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload));
        return created.get("id").asLong();
    }

    private String login(long tenantId, String username) throws Exception {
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
