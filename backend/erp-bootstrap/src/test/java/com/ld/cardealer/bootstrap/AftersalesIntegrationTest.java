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

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class AftersalesIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void ac1UnsignedContractBlocksDispatchAndIssueThenSignUnlocks() throws Exception {
        String sa = login(1001, "sa-a1");
        String parts = login(1001, "parts-a1");
        long woId = createWorkOrder(sa, "MAINTENANCE", List.of(
                Map.of("laborCode", "MAINTENANCE_BASIC", "laborName", "基础保养工时",
                        "stdHours", 1.0, "hourPriceCents", 15000, "payerType", "CUSTOMER")),
                List.of(Map.of("partSkuId", 4301, "qty", 1, "payerType", "CUSTOMER")));

        body(post("/api/aftersales/work-orders/" + woId + "/quote").header("Authorization", "Bearer " + sa));

        mockMvc.perform(post("/api/aftersales/work-orders/" + woId + "/dispatch")
                        .header("Authorization", "Bearer " + sa)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"technicianId\":3012}"))
                .andExpect(status().isConflict());

        long partLineId = jdbcTemplate.queryForObject(
                "SELECT id FROM aft_work_order_part WHERE wo_id = ?", Long.class, woId);
        mockMvc.perform(post("/api/aftersales/work-orders/" + woId + "/issue")
                        .header("Authorization", "Bearer " + parts)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"partLineId\":%d,\"qty\":1}]".formatted(partLineId)))
                .andExpect(status().isConflict());

        body(post("/api/aftersales/work-orders/" + woId + "/contracts?contractType=MAIN")
                .header("Authorization", "Bearer " + sa));
        body(post("/api/aftersales/work-orders/" + woId + "/contracts/sign?contractType=MAIN")
                .header("Authorization", "Bearer " + sa));
        body(post("/api/aftersales/work-orders/" + woId + "/dispatch")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"technicianId\":3012}"));

        String tech = login(1001, "tech-a1");
        body(post("/api/aftersales/work-orders/" + woId + "/start")
                .header("Authorization", "Bearer " + tech));
        body(post("/api/aftersales/work-orders/" + woId + "/issue")
                .header("Authorization", "Bearer " + parts)
                .contentType(MediaType.APPLICATION_JSON)
                .content("[{\"partLineId\":%d,\"qty\":1}]".formatted(partLineId)));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM aft_work_order WHERE id = ?", String.class, woId))
                .isEqualTo("IN_REPAIR");
    }

    @Test
    void ac2UnconfirmedAddendumBlocksIssueAndCompletion() throws Exception {
        String sa = login(1001, "sa-a1");
        String tech = login(1001, "tech-a1");
        String parts = login(1001, "parts-a1");
        long woId = signedAndDispatchedWorkOrder(sa, tech, "REPAIR",
                List.of(Map.of("laborCode", "DIAGNOSIS", "laborName", "故障诊断工时",
                        "stdHours", 1.0, "hourPriceCents", 18000, "payerType", "CUSTOMER")),
                List.of());
        body(post("/api/aftersales/work-orders/" + woId + "/start").header("Authorization", "Bearer " + tech));

        body(post("/api/aftersales/work-orders/" + woId + "/addenda")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"labors":[{"laborCode":"BRAKE_REPLACE","laborName":"更换刹车片工时",
                          "stdHours":1.5,"hourPriceCents":20000,"payerType":"CUSTOMER"}],
                         "parts":[{"partSkuId":4302,"qty":1,"payerType":"CUSTOMER"}]}
                        """));
        long addendumPartId = jdbcTemplate.queryForObject(
                "SELECT id FROM aft_work_order_part WHERE wo_id = ? AND is_addendum = TRUE", Long.class, woId);
        mockMvc.perform(post("/api/aftersales/work-orders/" + woId + "/issue")
                        .header("Authorization", "Bearer " + parts)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"partLineId\":%d,\"qty\":1}]".formatted(addendumPartId)))
                .andExpect(status().isConflict());
        long addendumLaborId = jdbcTemplate.queryForObject(
                "SELECT id FROM aft_work_order_labor WHERE wo_id = ? AND is_addendum = TRUE", Long.class, woId);
        mockMvc.perform(post("/api/aftersales/work-orders/" + woId + "/labor/" + addendumLaborId + "/complete")
                        .header("Authorization", "Bearer " + tech))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/aftersales/work-orders/" + woId + "/addenda/confirm")
                        .header("Authorization", "Bearer " + sa))
                .andExpect(status().isConflict());
        body(post("/api/aftersales/work-orders/" + woId + "/contracts?contractType=SUPPLEMENT")
                .header("Authorization", "Bearer " + sa));
        body(post("/api/aftersales/work-orders/" + woId + "/contracts/sign?contractType=SUPPLEMENT")
                .header("Authorization", "Bearer " + sa));
        body(post("/api/aftersales/work-orders/" + woId + "/addenda/confirm")
                .header("Authorization", "Bearer " + sa));
        body(post("/api/aftersales/work-orders/" + woId + "/issue")
                .header("Authorization", "Bearer " + parts)
                .contentType(MediaType.APPLICATION_JSON)
                .content("[{\"partLineId\":%d,\"qty\":1}]".formatted(addendumPartId)));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT issued_qty FROM aft_work_order_part WHERE id = ?", Integer.class, addendumPartId))
                .isEqualTo(1);
    }

    @Test
    void ac3MultiBatchFifoIssueAndReturnRestoresExactCost() throws Exception {
        String sa = login(1001, "sa-a1");
        String tech = login(1001, "tech-a1");
        String parts = login(1001, "parts-a1");
        long woId = signedAndDispatchedWorkOrder(sa, tech, "MAINTENANCE",
                List.of(Map.of("laborCode", "MAINTENANCE_BASIC", "laborName", "基础保养工时",
                        "stdHours", 1.0, "hourPriceCents", 15000, "payerType", "CUSTOMER")),
                List.of(Map.of("partSkuId", 4303, "qty", 5, "payerType", "CUSTOMER")));
        body(post("/api/aftersales/work-orders/" + woId + "/start").header("Authorization", "Bearer " + tech));
        long partLineId = jdbcTemplate.queryForObject(
                "SELECT id FROM aft_work_order_part WHERE wo_id = ?", Long.class, woId);

        body(post("/api/aftersales/work-orders/" + woId + "/issue")
                .header("Authorization", "Bearer " + parts)
                .contentType(MediaType.APPLICATION_JSON)
                .content("[{\"partLineId\":%d,\"qty\":5}]".formatted(partLineId)));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT fifo_cost_total_cents FROM aft_work_order_part WHERE id = ?", Long.class, partLineId))
                .isEqualTo(22000L);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT remaining_qty FROM aft_part_stock_batch WHERE id = 5705", Integer.class))
                .isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT remaining_qty FROM aft_part_stock_batch WHERE id = 5706", Integer.class))
                .isEqualTo(3);

        body(post("/api/aftersales/work-orders/" + woId + "/return")
                .header("Authorization", "Bearer " + parts)
                .contentType(MediaType.APPLICATION_JSON)
                .content("[{\"partLineId\":%d,\"qty\":2}]".formatted(partLineId)));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT fifo_cost_total_cents FROM aft_work_order_part WHERE id = ?", Long.class, partLineId))
                .isEqualTo(12000L);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT remaining_qty FROM aft_part_stock_batch WHERE id = 5706", Integer.class))
                .isEqualTo(5);
        List<String> types = jdbcTemplate.queryForList(
                "SELECT txn_type FROM aft_part_stock_txn WHERE biz_id = ? ORDER BY id", String.class, woId);
        assertThat(types).contains("WO_ISSUE", "WO_RETURN");
    }

    @Test
    void noNegativeStockIsEnforced() throws Exception {
        String sa = login(1001, "sa-a1");
        String tech = login(1001, "tech-a1");
        String parts = login(1001, "parts-a1");
        long woId = signedAndDispatchedWorkOrder(sa, tech, "MAINTENANCE",
                List.of(Map.of("laborCode", "MAINTENANCE_BASIC", "laborName", "基础保养工时",
                        "stdHours", 1.0, "hourPriceCents", 15000, "payerType", "CUSTOMER")),
                List.of(Map.of("partSkuId", 4302, "qty", 10, "payerType", "CUSTOMER")));
        body(post("/api/aftersales/work-orders/" + woId + "/start").header("Authorization", "Bearer " + tech));
        long partLineId = jdbcTemplate.queryForObject(
                "SELECT id FROM aft_work_order_part WHERE wo_id = ?", Long.class, woId);
        Integer before = jdbcTemplate.queryForObject(
                "SELECT available_qty FROM aft_part_stock WHERE id = 5602", Integer.class);
        mockMvc.perform(post("/api/aftersales/work-orders/" + woId + "/issue")
                        .header("Authorization", "Bearer " + parts)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"partLineId\":%d,\"qty\":10}]".formatted(partLineId)))
                .andExpect(status().isConflict());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT available_qty FROM aft_part_stock WHERE id = 5602", Integer.class))
                .isEqualTo(before);
    }

    @Test
    void ac5MixedPayerSettlementAndReleaseGuard() throws Exception {
        String sa = login(1001, "sa-a1");
        String tech = login(1001, "tech-a1");
        String qc = login(1001, "qc-a1");
        String cashier = login(1001, "cashier-a1");
        long woId = signedAndDispatchedWorkOrder(sa, tech, "ACCIDENT",
                List.of(
                        Map.of("laborCode", "DIAGNOSIS", "laborName", "故障诊断工时",
                                "stdHours", 1.0, "hourPriceCents", 18000, "payerType", "CUSTOMER"),
                        Map.of("laborCode", "BRAKE_REPLACE", "laborName", "更换刹车片工时",
                                "stdHours", 1.5, "hourPriceCents", 20000, "payerType", "INSURANCE",
                                "payerId", 8801)),
                List.of(Map.of("partSkuId", 4302, "qty", 1, "payerType", "INSURANCE", "payerId", 8801)));
        body(post("/api/aftersales/work-orders/" + woId + "/start").header("Authorization", "Bearer " + tech));
        long partLineId = jdbcTemplate.queryForObject(
                "SELECT id FROM aft_work_order_part WHERE wo_id = ?", Long.class, woId);
        body(post("/api/aftersales/work-orders/" + woId + "/issue")
                .header("Authorization", "Bearer " + login(1001, "parts-a1"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("[{\"partLineId\":%d,\"qty\":1}]".formatted(partLineId)));
        for (Long laborId : jdbcTemplate.queryForList(
                "SELECT id FROM aft_work_order_labor WHERE wo_id = ?", Long.class, woId)) {
            body(post("/api/aftersales/work-orders/" + woId + "/labor/" + laborId + "/complete")
                    .header("Authorization", "Bearer " + tech));
        }
        mockMvc.perform(post("/api/aftersales/work-orders/" + woId + "/qc")
                        .header("Authorization", "Bearer " + tech))
                .andExpect(status().isForbidden());
        body(post("/api/aftersales/work-orders/" + woId + "/qc")
                .header("Authorization", "Bearer " + qc));
        body(post("/api/aftersales/work-orders/" + woId + "/settle")
                .header("Authorization", "Bearer " + sa));

        List<Map<String, Object>> ars = jdbcTemplate.queryForList("""
                SELECT id, ar_no, receivable_cents, status FROM fin_receivable
                WHERE tenant_id = 1001 AND biz_type = 'WORK_ORDER' AND biz_id = ?
                """, woId);
        assertThat(ars).hasSize(2);
        Map<String, Object> customer = ars.stream().filter(r -> r.get("ar_no").toString().contains("-CUSTOMER-"))
                .findFirst().orElseThrow();
        assertThat(((Number) customer.get("receivable_cents")).longValue()).isEqualTo(18000L);
        assertThat(ars.stream().anyMatch(r -> r.get("ar_no").toString().contains("-INSURANCE-"))).isTrue();

        mockMvc.perform(post("/api/aftersales/work-orders/" + woId + "/close")
                        .header("Authorization", "Bearer " + sa))
                .andExpect(status().isConflict());

        JsonNode transfer = body(post("/api/finance/transfers")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"arId\":%d,\"amountCents\":18000,\"voucherNote\":\"customer self pay\"}"
                        .formatted(((Number) customer.get("id")).longValue())));
        body(post("/api/finance/payments/" + transfer.get("id").asLong() + "/confirm")
                .header("Authorization", "Bearer " + cashier));
        mockMvc.perform(post("/api/aftersales/work-orders/" + woId + "/close")
                        .header("Authorization", "Bearer " + sa))
                .andExpect(status().isConflict());
        body(post("/api/aftersales/work-orders/" + woId + "/claim-doc")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"fileId\":99001}"));
        JsonNode closed = body(post("/api/aftersales/work-orders/" + woId + "/close")
                .header("Authorization", "Bearer " + sa));
        assertThat(closed.get("status").asText()).isEqualTo("CLOSED");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT status FROM fin_receivable WHERE biz_type = 'WORK_ORDER' AND biz_id = ?
                  AND ar_no LIKE '%INSURANCE%'
                """, String.class, woId)).isEqualTo("UNPAID");

        mockMvc.perform(post("/api/aftersales/work-orders/" + woId + "/addenda")
                        .header("Authorization", "Bearer " + sa)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"labors\":[{\"laborCode\":\"X\",\"laborName\":\"X\",\"stdHours\":1,\"hourPriceCents\":100}],\"parts\":[]}"))
                .andExpect(status().isConflict());
    }

    @Test
    void discountRequiresAftersalesManagerApprovalBeforeSettlement() throws Exception {
        String sa = login(1001, "sa-a1");
        String tech = login(1001, "tech-a1");
        String qc = login(1001, "qc-a1");
        String manager = login(1001, "aftmgr-a1");
        long woId = signedAndDispatchedWorkOrder(sa, tech, "MAINTENANCE",
                List.of(Map.of("laborCode", "MAINTENANCE_BASIC", "laborName", "基础保养工时",
                        "stdHours", 1.0, "hourPriceCents", 15000, "payerType", "CUSTOMER")),
                List.of(Map.of("partSkuId", 4301, "qty", 1, "payerType", "CUSTOMER")));
        body(post("/api/aftersales/work-orders/" + woId + "/start").header("Authorization", "Bearer " + tech));
        long laborId = jdbcTemplate.queryForObject(
                "SELECT id FROM aft_work_order_labor WHERE wo_id = ?", Long.class, woId);
        body(post("/api/aftersales/work-orders/" + woId + "/labor/" + laborId + "/complete")
                .header("Authorization", "Bearer " + tech));
        body(post("/api/aftersales/work-orders/" + woId + "/qc").header("Authorization", "Bearer " + qc));

        long approvalId = body(post("/api/aftersales/work-orders/" + woId + "/discount")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"discountCents\":3000,\"reason\":\"demo discount\"}"))
                .get("discountApprovalId").asLong();
        mockMvc.perform(post("/api/aftersales/work-orders/" + woId + "/settle")
                        .header("Authorization", "Bearer " + sa))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/aftersales/approvals/" + approvalId + "/approve")
                        .header("Authorization", "Bearer " + sa)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\":\"should be forbidden\"}"))
                .andExpect(status().isForbidden());
        body(post("/api/aftersales/approvals/" + approvalId + "/approve")
                .header("Authorization", "Bearer " + manager)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"manager ok\"}"));
        body(post("/api/aftersales/work-orders/" + woId + "/settle")
                .header("Authorization", "Bearer " + sa));
        assertThat(jdbcTemplate.queryForObject("""
                SELECT receivable_cents FROM fin_receivable
                WHERE tenant_id = 1001 AND biz_type = 'WORK_ORDER' AND biz_id = ?
                  AND ar_no LIKE '%CUSTOMER%'
                """, Long.class, woId)).isEqualTo(20000L);
    }

    private long createWorkOrder(String sa, String repairType, List<Map<String, Object>> labors,
                                 List<Map<String, Object>> parts) throws Exception {
        String vin = "VIN-AFT-" + System.nanoTime();
        JsonNode reception = body(post("/api/aftersales/receptions")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"vin":"%s","plateNo":"浙A·TEST01","customerId":6001,
                         "mileageKm":18000,"fuelLevelPct":55,"customerComplaint":"demo complaint"}
                        """.formatted(vin)));
        JsonNode wo = body(post("/api/aftersales/work-orders")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "receptionId", reception.get("id").asLong(),
                        "repairType", repairType,
                        "labors", labors,
                        "parts", parts))));
        return wo.get("id").asLong();
    }

    private long signedAndDispatchedWorkOrder(String sa, String tech, String repairType,
                                              List<Map<String, Object>> labors,
                                              List<Map<String, Object>> parts) throws Exception {
        long woId = createWorkOrder(sa, repairType, labors, parts);
        body(post("/api/aftersales/work-orders/" + woId + "/quote").header("Authorization", "Bearer " + sa));
        body(post("/api/aftersales/work-orders/" + woId + "/contracts?contractType=MAIN")
                .header("Authorization", "Bearer " + sa));
        body(post("/api/aftersales/work-orders/" + woId + "/contracts/sign?contractType=MAIN")
                .header("Authorization", "Bearer " + sa));
        body(post("/api/aftersales/work-orders/" + woId + "/dispatch")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"technicianId\":3012}"));
        return woId;
    }

    private String login(long tenantId, String username) throws Exception {
        JsonNode body = body(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"tenantId\":%d,\"username\":\"%s\",\"password\":\"%s\"}"
                        .formatted(tenantId, username, PASSWORD)));
        return body.get("token").asText();
    }

    private JsonNode body(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder builder)
            throws Exception {
        String json = mockMvc.perform(builder)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).get("data");
    }
}
