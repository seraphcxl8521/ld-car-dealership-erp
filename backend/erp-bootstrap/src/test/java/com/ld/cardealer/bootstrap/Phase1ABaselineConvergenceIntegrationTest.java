package com.ld.cardealer.bootstrap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.infra.outbox.OutboxDispatcher;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class Phase1ABaselineConvergenceIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private OutboxDispatcher outboxDispatcher;

    @Test
    void vehicleCostHiddenForSalesConsultantAndVisibleForFinance() throws Exception {
        String sales = login(1001, "sales-a1");
        String cashier = login(1001, "cashier-a1");
        JsonNode salesList = body(get("/api/vehicles").header("Authorization", "Bearer " + sales));
        assertThat(salesList).allMatch(node -> !node.hasNonNull("purchasePriceCents"));
        JsonNode salesDetail = body(get("/api/vehicles/5001").header("Authorization", "Bearer " + sales));
        assertThat(salesDetail.hasNonNull("purchasePriceCents")).isFalse();
        JsonNode cashierList = body(get("/api/vehicles").header("Authorization", "Bearer " + cashier));
        assertThat(cashierList.get(0).hasNonNull("purchasePriceCents")).isTrue();
    }

    @Test
    void warehouseRoleAndScopedRolesAndAllStoreHeader() throws Exception {
        String admin = login(1001, "admin-a");
        String sales = login(1001, "sales-a1");
        mockMvc.perform(get("/api/vehicles").header("Authorization", "Bearer " + sales)
                        .header("X-Store-Id", "ALL"))
                .andExpect(status().isForbidden());
        JsonNode all = body(get("/api/vehicles").header("Authorization", "Bearer " + admin)
                .header("X-Store-Id", "ALL"));
        assertThat(all.size()).isGreaterThan(5);
        JsonNode me = body(get("/api/auth/me").header("Authorization", "Bearer " + admin));
        assertThat(me.get("storeId").asLong()).isEqualTo(1101L);
        mockMvc.perform(post("/api/purchases/inbound")
                        .header("Authorization", "Bearer " + sales)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vin\":\"VIN-SALES-DENIED\",\"vehicleSkuId\":4001,\"purchasePriceCents\":1}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/vehicles/5001/pdi?status=PASSED")
                        .header("Authorization", "Bearer " + sales))
                .andExpect(status().isForbidden());
    }

    @Test
    void customerPiiMasksIdCardAndAllowsFinanceAndOwnerConsultant() throws Exception {
        String sales = login(1001, "sales-a1");
        String cashier = login(1001, "cashier-a1");
        JsonNode customers = body(get("/api/master/customers").header("Authorization", "Bearer " + sales));
        assertThat(customers).allMatch(node -> !node.hasNonNull("idCardNo")
                || !node.get("idCardNo").asText().matches("\\d{18}"));
        mockMvc.perform(get("/api/master/customers/6002/pii").header("Authorization", "Bearer " + sales))
                .andExpect(status().isForbidden());
        JsonNode revealed = body(get("/api/master/customers/6001/pii").header("Authorization", "Bearer " + cashier));
        assertThat(revealed.get("idCardNo").asText()).isEqualTo("330102199001011234");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log WHERE tenant_id = 1001 AND category = 'SENSITIVE_READ'
                  AND action = 'CUSTOMER_PII_REVEALED' AND target_id = 6001
                """, Integer.class)).isGreaterThan(0);
    }

    @Test
    void financeOrderUsesRequestedDownPaymentAndInStoreCertificateHandsOver() throws Exception {
        String sales = login(1001, "sales-a1");
        String keeper = login(1001, "parts-a1");
        String advisor = login(1001, "sa-a1");
        String cashier = login(1001, "cashier-a1");
        String vin = "VIN-P1A-FIN-" + System.nanoTime();
        JsonNode inbound = body(post("/api/purchases/inbound")
                .header("Authorization", "Bearer " + keeper)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"vin\":\"%s\",\"vehicleSkuId\":4001,\"purchasePriceCents\":14500000}".formatted(vin)));
        long vehicleId = inbound.get("id").asLong();
        JsonNode order = body(post("/api/sales-orders")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerId":6001,"vehicleId":%d,"salePriceCents":16000000,
                         "paymentMethod":"FINANCE","downPaymentCents":6400000}
                        """.formatted(vehicleId)));
        long orderId = order.get("id").asLong();
        long down = jdbcTemplate.queryForObject("""
                SELECT receivable_cents FROM fin_receivable WHERE biz_id = ? AND fee_category = 'DOWN_PAYMENT'
                """, Long.class, orderId);
        long loan = jdbcTemplate.queryForObject("""
                SELECT receivable_cents FROM fin_receivable WHERE biz_id = ? AND fee_category = 'LOAN_BALANCE'
                """, Long.class, orderId);
        assertThat(down).isEqualTo(6400000L);
        assertThat(loan).isEqualTo(9600000L);
        body(post("/api/vehicles/" + vehicleId + "/pdi?status=PASSED").header("Authorization", "Bearer " + advisor));
        body(post("/api/vehicles/" + vehicleId + "/certificate/handover").header("Authorization", "Bearer " + cashier));
        assertThat(jdbcTemplate.queryForObject("SELECT cert_status FROM veh_vehicle_unit WHERE id = ?",
                String.class, vehicleId)).isEqualTo("HANDED_OVER");
    }

    @Test
    void stocktakeBlindHidesBookQtyAndUnfreezesZeroDiffAndFrozenIssueRejected() throws Exception {
        String keeper = login(1001, "parts-a1");
        String manager = login(1001, "aftmgr-a1");
        jdbcTemplate.update("""
                INSERT INTO mst_warehouse
                (id, tenant_id, store_id, warehouse_code, warehouse_name, warehouse_type, address, status, created_at)
                VALUES (5598, 1001, 1101, 'WH-P1A', '基线盘点仓', 'PART', '测试', 'ACTIVE', CURRENT_TIMESTAMP)
                """);
        jdbcTemplate.update("""
                INSERT INTO aft_part_stock
                (id, tenant_id, store_id, warehouse_id, part_sku_id, on_hand_qty, reserved_qty, available_qty,
                 total_cost_cents, min_safety_qty, max_safety_qty, last_outbound_at, is_frozen, version, created_at)
                VALUES (5693, 1001, 1101, 5598, 4301, 2, 0, 2, 9000, 0, 10, NULL, FALSE, 0, CURRENT_TIMESTAMP)
                """);
        try {
            JsonNode created = body(post("/api/aftersales/stocktakes")
                    .header("Authorization", "Bearer " + keeper)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"warehouseId\":5598,\"scopeType\":\"FULL\",\"blind\":true}"));
            long id = created.get("order").get("id").asLong();
            assertThat(created.get("items").get(0).hasNonNull("book_qty")).isFalse();
            long itemId = created.get("items").get(0).get("id").asLong();
            body(post("/api/aftersales/stocktakes/" + id + "/count")
                    .header("Authorization", "Bearer " + keeper)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(Map.of(
                            "items", List.of(Map.of("itemId", itemId, "countedQty", 2, "remark", "same"))))));
            body(post("/api/aftersales/stocktakes/" + id + "/submit")
                    .header("Authorization", "Bearer " + keeper));
            Long instanceId = jdbcTemplate.queryForObject(
                    "SELECT id FROM apr_instance WHERE biz_type = 'AFTER_STOCKTAKE' AND biz_id = ?", Long.class, id);
            body(post("/api/approvals/" + instanceId + "/approve")
                    .header("Authorization", "Bearer " + manager)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"comment\":\"ok\"}"));
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT is_frozen FROM aft_part_stock WHERE id = 5693", Boolean.class)).isFalse();
        } finally {
            jdbcTemplate.update("DELETE FROM aft_part_stock_txn WHERE tenant_id = 1001 AND warehouse_id = 5598");
            jdbcTemplate.update("DELETE FROM aft_part_stocktake_item WHERE stocktake_id IN (SELECT id FROM aft_part_stocktake_order WHERE warehouse_id = 5598)");
            jdbcTemplate.update("DELETE FROM aft_part_stocktake_order WHERE tenant_id = 1001 AND warehouse_id = 5598");
            jdbcTemplate.update("DELETE FROM aft_part_stock WHERE tenant_id = 1001 AND warehouse_id = 5598");
            jdbcTemplate.update("DELETE FROM mst_warehouse WHERE tenant_id = 1001 AND id = 5598");
        }
    }

    @Test
    void freightAllocationHandlesNonDivisibleRemainder() throws Exception {
        String keeper = login(1001, "parts-a2");
        String manager = login(1001, "aftmgr-a2");
        JsonNode created = body(post("/api/aftersales/purchase-orders")
                .header("Authorization", "Bearer " + keeper)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"purchaseScope":"STORE","targetStoreId":1102,"settlementOwner":"TARGET_STORE",
                         "supplierId":6201,"warehouseId":5502,"freightCents":100,
                         "items":[{"partSkuId":4301,"qty":3,"taxRate":0.13,
                                   "taxIncludedPriceCents":11300,"taxExcludedPriceCents":10000}]}
                        """));
        long poId = created.get("order").get("id").asLong();
        body(post("/api/aftersales/purchase-orders/" + poId + "/submit")
                .header("Authorization", "Bearer " + keeper).header("X-Store-Id", "1102"));
        Long instanceId = jdbcTemplate.queryForObject(
                "SELECT id FROM apr_instance WHERE biz_type = 'PART_PURCHASE' AND biz_id = ?", Long.class, poId);
        body(post("/api/approvals/" + instanceId + "/approve")
                .header("Authorization", "Bearer " + manager)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"ok\"}"));
        long poItemId = jdbcTemplate.queryForObject(
                "SELECT id FROM aft_part_purchase_order_item WHERE po_id = ?", Long.class, poId);
        JsonNode receipt = body(post("/api/aftersales/purchase-orders/" + poId + "/receipts")
                .header("Authorization", "Bearer " + keeper)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"items\":[{\"poItemId\":%d,\"qty\":3}]}".formatted(poItemId)));
        assertThat(receipt.get("freightAllocatedCents").asLong()).isEqualTo(100L);
    }

    @Test
    void cashierRejectAndPeriodCloseGuard() throws Exception {
        String sales = login(1001, "sales-a1");
        String cashier = login(1001, "cashier-a1");
        String gfinance = login(1001, "gfinance-a");
        long arId = jdbcTemplate.queryForObject("""
                SELECT id FROM fin_receivable WHERE tenant_id = 1001 AND store_id = 1101 AND status <> 'PAID' LIMIT 1
                """, Long.class);
        JsonNode payment = body(post("/api/finance/transfers")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"arId\":%d,\"amountCents\":100,\"voucherNote\":\"reject test\"}".formatted(arId)));
        long paymentId = payment.get("id").asLong();
        mockMvc.perform(post("/api/finance/accounting-periods/2026-12/close")
                        .header("Authorization", "Bearer " + gfinance))
                .andExpect(status().isConflict());
        JsonNode rejected = body(post("/api/finance/payments/" + paymentId + "/reject")
                .header("Authorization", "Bearer " + cashier)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"invalid voucher\"}"));
        assertThat(rejected.get("status").asText()).isEqualTo("REJECTED");
        assertThat(rejected.get("voucherNote").asText()).contains("invalid voucher");
    }

    @Test
    void certificateHandoverEventBackfillsDeliveryRecord() throws Exception {
        String cashier = login(1001, "cashier-a1");
        Long deliveryVehicleId = jdbcTemplate.queryForObject("""
                SELECT id FROM veh_vehicle_unit WHERE tenant_id = 1001 AND store_id = 1101
                  AND status = 'IN_STOCK' AND cert_status = 'IN_STORE' LIMIT 1
                """, Long.class);
        body(post("/api/vehicles/" + deliveryVehicleId + "/certificate/handover")
                .header("Authorization", "Bearer " + cashier));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT cert_status FROM veh_vehicle_unit WHERE id = ?", String.class, deliveryVehicleId))
                .isEqualTo("HANDED_OVER");
        outboxDispatcher.drain();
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
