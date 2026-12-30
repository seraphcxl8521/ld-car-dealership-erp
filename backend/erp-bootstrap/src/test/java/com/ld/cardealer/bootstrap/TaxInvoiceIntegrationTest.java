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
class TaxInvoiceIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void workOrderInvoiceBlocksReversalUntilRedFlushedThenReissuesAfterReSettlement() throws Exception {
        String sa = login(1001, "sa-a1");
        String tech = login(1001, "tech-a1");
        String qc = login(1001, "qc-a1");
        String parts = login(1001, "parts-a1");
        String cashier = login(1001, "cashier-a1");
        String manager = login(1001, "aftmgr-a1");
        String gfinance = login(1001, "gfinance-a");

        long woId = createAndCloseCustomerWorkOrder(sa, tech, qc, parts, cashier);
        long workOrderTotal = jdbcTemplate.queryForObject(
                "SELECT receivable_total_cents FROM aft_work_order WHERE id = ?", Long.class, woId);
        JsonNode issued = body(post("/api/finance/invoices")
                .header("Authorization", "Bearer " + cashier)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"bizType":"WORK_ORDER","bizId":%d,"invoiceType":"VAT_NORMAL","taxRate":0.13}
                        """.formatted(woId)));
        long invoiceId = issued.get("id").asLong();
        assertThat(issued.get("status").asText()).isEqualTo("ISSUED");
        assertThat(issued.get("amount_cents").asLong() + issued.get("tax_cents").asLong())
                .isEqualTo(workOrderTotal);

        // duplicate active invoice rejected
        mockMvc.perform(post("/api/finance/invoices")
                        .header("Authorization", "Bearer " + cashier)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bizType\":\"WORK_ORDER\",\"bizId\":%d}".formatted(woId)))
                .andExpect(status().isConflict());

        JsonNode reversal = body(post("/api/aftersales/work-orders/" + woId + "/reversal")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"newDiscountCents\":5000,\"reason\":\"invoice guard\"}"));
        long reversalId = reversal.get("reversal").get("id").asLong();
        long instanceId = reversal.get("approval").get("instanceId").asLong();

        mockMvc.perform(post("/api/approvals/" + instanceId + "/approve")
                        .header("Authorization", "Bearer " + manager)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\":\"blocked\"}"))
                .andExpect(status().isConflict());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM aft_work_order_reversal WHERE id = ?", String.class, reversalId))
                .isEqualTo("PENDING");

        JsonNode red = body(post("/api/finance/invoices/" + invoiceId + "/red-flush")
                .header("Authorization", "Bearer " + cashier)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"customer discount correction\"}"));
        assertThat(red.get("status").asText()).isEqualTo("RED_DASHED");
        assertThat(red.get("issued_at")).isEqualTo(issued.get("issued_at"));
        assertThat(red.get("amount_cents")).isEqualTo(issued.get("amount_cents"));
        assertThat(red.get("archive_ref")).isEqualTo(issued.get("archive_ref"));
        assertThat(red.get("external_action_no").asText()).startsWith("DEMO-RED-");

        body(post("/api/approvals/" + instanceId + "/approve")
                .header("Authorization", "Bearer " + manager)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"ok\"}"));
        body(post("/api/approvals/" + instanceId + "/approve")
                .header("Authorization", "Bearer " + gfinance)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"ok\"}"));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM aft_work_order_reversal WHERE id = ?", String.class, reversalId))
                .isEqualTo("COMPLETED");

        // cannot reissue until the work order is re-settled
        mockMvc.perform(post("/api/finance/invoices/" + invoiceId + "/reissue")
                        .header("Authorization", "Bearer " + cashier)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isConflict());
        body(post("/api/aftersales/work-orders/" + woId + "/settle")
                .header("Authorization", "Bearer " + sa));
        JsonNode reissued = body(post("/api/finance/invoices/" + invoiceId + "/reissue")
                .header("Authorization", "Bearer " + cashier)
                .contentType(MediaType.APPLICATION_JSON));
        assertThat(reissued.get("status").asText()).isEqualTo("ISSUED");
        assertThat(reissued.get("original_invoice_id").asLong()).isEqualTo(invoiceId);
        assertThat(reissued.get("amount_cents").asLong()).isLessThan(issued.get("amount_cents").asLong());
    }

    @Test
    void outputInvoiceCanBeVoidedOnlyInCurrentPeriodAndReissued() throws Exception {
        String admin = login(1001, "admin-a");
        String cashier = login(1001, "cashier-a1");
        long orderId = createDeliveredOrder(admin, cashier);
        JsonNode issued = body(post("/api/finance/invoices")
                .header("Authorization", "Bearer " + cashier)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"bizType":"VEHICLE_SALES","bizId":%d,"invoiceType":"MOTOR_VEHICLE_UNIFIED",
                         "taxRate":0.13}
                        """.formatted(orderId)));
        long invoiceId = issued.get("id").asLong();
        JsonNode voided = body(post("/api/finance/invoices/" + invoiceId + "/void")
                .header("Authorization", "Bearer " + cashier)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"wrong buyer\"}"));
        assertThat(voided.get("status").asText()).isEqualTo("VOIDED");
        JsonNode reissued = body(post("/api/finance/invoices/" + invoiceId + "/reissue")
                .header("Authorization", "Bearer " + cashier)
                .contentType(MediaType.APPLICATION_JSON));
        assertThat(reissued.get("original_invoice_id").asLong()).isEqualTo(invoiceId);

        // a cross-period invoice cannot be voided; it can only be red-flushed
        jdbcTemplate.update("UPDATE fin_invoice_record SET accounting_period = '2026-11' WHERE id = ?",
                reissued.get("id").asLong());
        mockMvc.perform(post("/api/finance/invoices/" + reissued.get("id").asLong() + "/void")
                        .header("Authorization", "Bearer " + cashier)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"cross period\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void groupFinanceCanIssueAcrossStoresButRespectsTargetStorePeriod() throws Exception {
        String admin = login(1001, "admin-a");
        String cashier = login(1001, "cashier-a1");
        String gfinance = login(1001, "gfinance-a");
        long orderId = createDeliveredOrder(admin, cashier);
        jdbcTemplate.update("UPDATE fin_accounting_period SET status = 'CLOSED' WHERE tenant_id = 1001 AND store_id = 1101 AND period_month = '2026-12'");
        try {
            mockMvc.perform(post("/api/finance/invoices")
                            .header("Authorization", "Bearer " + gfinance)
                            .header("X-Store-Id", "1102")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"bizType":"VEHICLE_SALES","bizId":%d,"invoiceType":"MOTOR_VEHICLE_UNIFIED",
                                     "taxRate":0.13}
                                    """.formatted(orderId)))
                    .andExpect(status().isConflict());
        } finally {
            jdbcTemplate.update("UPDATE fin_accounting_period SET status = 'OPEN' WHERE tenant_id = 1001 AND store_id = 1101 AND period_month = '2026-12'");
        }
        JsonNode issued = body(post("/api/finance/invoices")
                .header("Authorization", "Bearer " + gfinance)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"bizType":"VEHICLE_SALES","bizId":%d,"invoiceType":"MOTOR_VEHICLE_UNIFIED",
                         "taxRate":0.13}
                        """.formatted(orderId)));
        assertThat(issued.get("store_id").asLong()).isEqualTo(1101L);
    }

    private long createDeliveredOrder(String admin, String cashier) throws Exception {
        String vin = "VIN-INV-" + System.nanoTime();
        JsonNode inbound = body(post("/api/purchases/inbound")
                .header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"vin\":\"%s\",\"vehicleSkuId\":4001,\"purchasePriceCents\":14500000}"
                        .formatted(vin)));
        long vehicleId = inbound.get("id").asLong();
        JsonNode order = body(post("/api/sales-orders")
                .header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"customerId\":6001,\"vehicleId\":%d,\"salePriceCents\":16000000}"
                        .formatted(vehicleId)));
        long orderId = order.get("id").asLong();
        body(post("/api/vehicles/" + vehicleId + "/pdi?status=PASSED")
                .header("Authorization", "Bearer " + admin));
        long arId = jdbcTemplate.queryForObject(
                "SELECT id FROM fin_receivable WHERE biz_id = ? AND fee_category = 'BALANCE'",
                Long.class, orderId);
        JsonNode transfer = body(post("/api/finance/transfers")
                .header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"arId\":%d,\"amountCents\":16000000,\"voucherNote\":\"invoice\"}"
                        .formatted(arId)));
        body(post("/api/finance/payments/" + transfer.get("id").asLong() + "/confirm")
                .header("Authorization", "Bearer " + cashier));
        body(post("/api/sales-orders/" + orderId + "/deliver")
                .header("Authorization", "Bearer " + admin));
        return orderId;
    }

    private long createAndCloseCustomerWorkOrder(String sa, String tech, String qc,
                                                 String parts, String cashier) throws Exception {
        String vin = "VIN-INV-WO-" + System.nanoTime();
        JsonNode reception = body(post("/api/aftersales/receptions")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"vin":"%s","plateNo":"浙A·INV01","customerId":6001,
                         "mileageKm":18000,"fuelLevelPct":55,"customerComplaint":"invoice test"}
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
        long partLineId = jdbcTemplate.queryForObject(
                "SELECT id FROM aft_work_order_part WHERE wo_id = ?", Long.class, woId);
        body(post("/api/aftersales/work-orders/" + woId + "/issue")
                .header("Authorization", "Bearer " + parts)
                .contentType(MediaType.APPLICATION_JSON)
                .content("[{\"partLineId\":%d,\"qty\":1}]".formatted(partLineId)));
        long laborId = jdbcTemplate.queryForObject(
                "SELECT id FROM aft_work_order_labor WHERE wo_id = ?", Long.class, woId);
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
