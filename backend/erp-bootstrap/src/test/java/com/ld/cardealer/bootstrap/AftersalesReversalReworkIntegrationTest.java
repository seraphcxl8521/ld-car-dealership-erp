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

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class AftersalesReversalReworkIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void closedWorkOrderCanBeReversedAfterTwoStepApprovalAndReSettled() throws Exception {
        String sa = login(1001, "sa-a1");
        String tech = login(1001, "tech-a1");
        String qc = login(1001, "qc-a1");
        String parts = login(1001, "parts-a1");
        String cashier = login(1001, "cashier-a1");
        String manager = login(1001, "aftmgr-a1");
        String gfinance = login(1001, "gfinance-a");

        long woId = createAndCloseCustomerWorkOrder(sa, tech, qc, parts, cashier);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM aft_work_order WHERE id = ?", String.class, woId))
                .isEqualTo("CLOSED");
        long originalReceivable = jdbcTemplate.queryForObject("""
                SELECT receivable_cents FROM fin_receivable
                WHERE tenant_id = 1001 AND biz_type = 'WORK_ORDER' AND biz_id = ?
                  AND ar_no LIKE '%CUSTOMER%'
                """, Long.class, woId);

        JsonNode reversal = body(post("/api/aftersales/work-orders/" + woId + "/reversal")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"newDiscountCents\":5000,\"reason\":\"correct discount\"}"));
        long reversalId = reversal.get("reversal").get("id").asLong();
        long instanceId = reversal.get("approval").get("instanceId").asLong();
        assertThat(reversal.get("reversal").get("status").asText()).isEqualTo("PENDING");

        // duplicate request rejected
        mockMvc.perform(post("/api/aftersales/work-orders/" + woId + "/reversal")
                        .header("Authorization", "Bearer " + sa)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newDiscountCents\":6000,\"reason\":\"dup\"}"))
                .andExpect(status().isConflict());

        // step 1: aftersales manager, step 2: finance (GROUP_FINANCE allowed)
        mockMvc.perform(post("/api/approvals/" + instanceId + "/approve")
                        .header("Authorization", "Bearer " + sa)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\":\"sa cannot\"}"))
                .andExpect(status().isForbidden());
        body(post("/api/approvals/" + instanceId + "/approve")
                .header("Authorization", "Bearer " + manager)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"manager ok\"}"));
        body(post("/api/approvals/" + instanceId + "/approve")
                .header("Authorization", "Bearer " + gfinance)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"finance ok\"}"));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM aft_work_order WHERE id = ?", String.class, woId))
                .isEqualTo("QC_PASSED");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM aft_work_order_reversal WHERE id = ?", String.class, reversalId))
                .isEqualTo("COMPLETED");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT status FROM fin_receivable
                WHERE tenant_id = 1001 AND biz_type = 'WORK_ORDER' AND biz_id = ?
                  AND ar_no LIKE '%CUSTOMER%'
                """, String.class, woId)).isEqualTo("CLOSED");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM fin_receivable
                WHERE tenant_id = 1001 AND biz_type = 'WORK_ORDER' AND biz_id = ?
                  AND ar_no LIKE '%CUSTOMER%' AND status <> 'CLOSED'
                """, Integer.class, woId)).isZero();
        long newTotal = jdbcTemplate.queryForObject("""
                SELECT new_receivable_cents FROM aft_work_order_reversal WHERE id = ?
                """, Long.class, reversalId);
        assertThat(newTotal).isEqualTo(originalReceivable - 5000);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT refund_cents FROM aft_work_order_reversal WHERE id = ?
                """, Long.class, reversalId)).isEqualTo(5000L);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log WHERE action = 'AFT_WORK_ORDER_REVERSED'
                  AND target_id = ?
                """, Integer.class, woId)).isEqualTo(1);

        // re-settle after reversal creates a new receivable
        body(post("/api/aftersales/work-orders/" + woId + "/settle")
                .header("Authorization", "Bearer " + sa));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM aft_work_order WHERE id = ?", String.class, woId))
                .isEqualTo("SETTLED");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM fin_receivable
                WHERE tenant_id = 1001 AND biz_type = 'WORK_ORDER' AND biz_id = ?
                  AND ar_no LIKE '%CUSTOMER%' AND status <> 'CLOSED'
                """, Integer.class, woId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT receivable_cents FROM fin_receivable
                WHERE tenant_id = 1001 AND biz_type = 'WORK_ORDER' AND biz_id = ?
                  AND ar_no LIKE '%CUSTOMER%' AND status <> 'CLOSED'
                """, Long.class, woId)).isEqualTo(originalReceivable - 5000);
    }

    @Test
    void reworkRequiresClosedOriginalWorkOrderAndDefaultsToStoreInternal() throws Exception {
        String sa = login(1001, "sa-a1");
        String tech = login(1001, "tech-a1");
        String qc = login(1001, "qc-a1");
        String parts = login(1001, "parts-a1");
        String cashier = login(1001, "cashier-a1");

        long closedWoId = createAndCloseCustomerWorkOrder(sa, tech, qc, parts, cashier);

        // missing origWoId -> 400
        JsonNode reception = body(post("/api/aftersales/receptions")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"vin":"VIN-REWORK-MISSING","plateNo":"浙A·R001","customerId":6001,
                         "mileageKm":19000,"fuelLevelPct":50,"customerComplaint":"rework"}
                        """));
        mockMvc.perform(post("/api/aftersales/work-orders")
                        .header("Authorization", "Bearer " + sa)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "receptionId", reception.get("id").asLong(),
                                "repairType", "REWORK",
                                "labors", List.of(Map.of(
                                        "laborCode", "MAINTENANCE_BASIC", "laborName", "返修工时",
                                        "stdHours", 1.0, "hourPriceCents", 15000)),
                                "parts", List.of()))))
                .andExpect(status().isBadRequest());

        // closed original work order accepted; omitted payerType defaults to STORE_INTERNAL
        JsonNode reworkReception = body(post("/api/aftersales/receptions")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"vin":"VIN-REWORK-OK","plateNo":"浙A·R002","customerId":6001,
                         "mileageKm":19500,"fuelLevelPct":50,"customerComplaint":"rework ok"}
                        """));
        JsonNode rework = body(post("/api/aftersales/work-orders")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "receptionId", reworkReception.get("id").asLong(),
                        "repairType", "REWORK",
                        "origWoId", closedWoId,
                        "labors", List.of(Map.of(
                                "laborCode", "MAINTENANCE_BASIC", "laborName", "返修工时",
                                "stdHours", 1.0, "hourPriceCents", 15000)),
                        "parts", List.of(Map.of("partSkuId", 4301, "qty", 1))))));
        long reworkId = rework.get("id").asLong();
        assertThat(jdbcTemplate.queryForObject("""
                SELECT payer_type FROM aft_work_order_labor WHERE wo_id = ?
                """, String.class, reworkId)).isEqualTo("STORE_INTERNAL");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT payer_type FROM aft_work_order_part WHERE wo_id = ?
                """, String.class, reworkId)).isEqualTo("STORE_INTERNAL");
        JsonNode detail = body(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .get("/api/aftersales/work-orders/" + reworkId)
                .header("Authorization", "Bearer " + sa));
        assertThat(detail.get("origWorkOrder").get("id").asLong()).isEqualTo(closedWoId);
        assertThat(detail.get("reworkOrders")).isEmpty();
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log WHERE action = 'AFT_WORK_ORDER_REWORK_CREATED'
                  AND target_id = ?
                """, Integer.class, reworkId)).isEqualTo(1);
    }

    private long createAndCloseCustomerWorkOrder(String sa, String tech, String qc,
                                                 String parts, String cashier) throws Exception {
        String vin = "VIN-REV-" + System.nanoTime();
        JsonNode reception = body(post("/api/aftersales/receptions")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"vin":"%s","plateNo":"浙A·REV01","customerId":6001,
                         "mileageKm":18000,"fuelLevelPct":55,"customerComplaint":"reversal test"}
                        """.formatted(vin)));
        JsonNode wo = body(post("/api/aftersales/work-orders")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "receptionId", reception.get("id").asLong(),
                        "repairType", "MAINTENANCE",
                        "labors", List.of(Map.of(
                                "laborCode", "MAINTENANCE_BASIC", "laborName", "基础保养工时",
                                "stdHours", 1.0, "hourPriceCents", 15000, "payerType", "CUSTOMER")),
                        "parts", List.of(Map.of("partSkuId", 4301, "qty", 1, "payerType", "CUSTOMER"))))));
        long woId = wo.get("id").asLong();
        body(post("/api/aftersales/work-orders/" + woId + "/quote").header("Authorization", "Bearer " + sa));
        body(post("/api/aftersales/work-orders/" + woId + "/contracts?contractType=MAIN")
                .header("Authorization", "Bearer " + sa));
        body(post("/api/aftersales/work-orders/" + woId + "/contracts/sign?contractType=MAIN")
                .header("Authorization", "Bearer " + sa));
        body(post("/api/aftersales/work-orders/" + woId + "/dispatch")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"technicianId\":3012}"));
        body(post("/api/aftersales/work-orders/" + woId + "/start")
                .header("Authorization", "Bearer " + tech));
        long partLineId = jdbcTemplate.queryForObject("""
                SELECT id FROM aft_work_order_part WHERE wo_id = ?
                """, Long.class, woId);
        body(post("/api/aftersales/work-orders/" + woId + "/issue")
                .header("Authorization", "Bearer " + parts)
                .contentType(MediaType.APPLICATION_JSON)
                .content("[{\"partLineId\":%d,\"qty\":1}]".formatted(partLineId)));
        long laborId = jdbcTemplate.queryForObject("""
                SELECT id FROM aft_work_order_labor WHERE wo_id = ?
                """, Long.class, woId);
        body(post("/api/aftersales/work-orders/" + woId + "/labor/" + laborId + "/complete")
                .header("Authorization", "Bearer " + tech));
        body(post("/api/aftersales/work-orders/" + woId + "/qc")
                .header("Authorization", "Bearer " + qc));
        body(post("/api/aftersales/work-orders/" + woId + "/settle")
                .header("Authorization", "Bearer " + sa));
        long arId = jdbcTemplate.queryForObject("""
                SELECT id FROM fin_receivable WHERE tenant_id = 1001 AND biz_type = 'WORK_ORDER'
                  AND biz_id = ? AND ar_no LIKE '%CUSTOMER%'
                """, Long.class, woId);
        long amount = jdbcTemplate.queryForObject(
                "SELECT receivable_cents FROM fin_receivable WHERE id = ?", Long.class, arId);
        JsonNode transfer = body(post("/api/finance/transfers")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"arId\":%d,\"amountCents\":%d,\"voucherNote\":\"pay\"}"
                        .formatted(arId, amount)));
        body(post("/api/finance/payments/" + transfer.get("id").asLong() + "/confirm")
                .header("Authorization", "Bearer " + cashier));
        body(post("/api/aftersales/work-orders/" + woId + "/close")
                .header("Authorization", "Bearer " + sa));
        return woId;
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
