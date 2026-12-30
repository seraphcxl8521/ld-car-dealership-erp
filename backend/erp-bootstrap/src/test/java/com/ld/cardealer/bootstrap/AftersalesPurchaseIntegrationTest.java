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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class AftersalesPurchaseIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void ac4BatchReceiptAllocatesFreightAndCreatesPayable() throws Exception {
        String partsA2 = login(1001, "parts-a2");
        String manager = login(1001, "aftmgr-a2");
        String admin = login(1001, "admin-a");

        JsonNode created = body(post("/api/aftersales/purchase-orders")
                .header("Authorization", "Bearer " + partsA2)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"purchaseScope":"STORE","targetStoreId":1102,"settlementOwner":"TARGET_STORE",
                         "supplierId":6201,"warehouseId":5502,"freightCents":20000,
                         "items":[{"partSkuId":4301,"qty":100,"taxRate":0.13,
                                   "taxIncludedPriceCents":11300,"taxExcludedPriceCents":10000}]}
                        """));
        long poId = created.get("order").get("id").asLong();
        assertThat(created.get("order").get("status").asText()).isEqualTo("DRAFT");
        assertThat(created.get("order").get("tax_included_total_cents").asLong()).isEqualTo(1130000L);

        JsonNode submitted = body(post("/api/aftersales/purchase-orders/" + poId + "/submit")
                .header("Authorization", "Bearer " + partsA2)
                .header("X-Store-Id", "1102"));
        assertThat(submitted.get("order").get("status").asText()).isEqualTo("PENDING_APPROVAL");
        Long instanceId = jdbcTemplate.queryForObject("""
                SELECT id FROM apr_instance WHERE biz_type = 'PART_PURCHASE' AND biz_id = ?
                """, Long.class, poId);
        body(post("/api/approvals/" + instanceId + "/approve")
                .header("Authorization", "Bearer " + manager)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"purchase ok\"}"));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM aft_part_purchase_order WHERE id = ?", String.class, poId))
                .isEqualTo("APPROVED");

        long poItemId = jdbcTemplate.queryForObject("""
                SELECT id FROM aft_part_purchase_order_item WHERE po_id = ?
                """, Long.class, poId);
        JsonNode receipt = body(post("/api/aftersales/purchase-orders/" + poId + "/receipts")
                .header("Authorization", "Bearer " + partsA2)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"items\":[{\"poItemId\":%d,\"qty\":60}]}".formatted(poItemId)));
        assertThat(receipt.get("freightAllocatedCents").asLong()).isEqualTo(12000L);
        assertThat(receipt.get("payableCents").asLong()).isEqualTo(690000L);
        assertThat(receipt.get("status").asText()).isEqualTo("PARTIAL_RECEIVED");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT unit_cost_cents FROM aft_part_stock_batch
                WHERE tenant_id = 1001 AND store_id = 1102 AND part_sku_id = 4301
                  AND source_biz_id = ? AND initial_qty = 60
                """, Long.class, receipt.get("receiptId").asLong())).isEqualTo(10200L);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT original_amount_cents FROM fin_payable WHERE id = ?
                """, Long.class, receipt.get("payableId").asLong())).isEqualTo(690000L);

        // second receipt closes the remaining freight and completes the purchase order
        JsonNode second = body(post("/api/aftersales/purchase-orders/" + poId + "/receipts")
                .header("Authorization", "Bearer " + partsA2)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"items\":[{\"poItemId\":%d,\"qty\":40}]}".formatted(poItemId)));
        assertThat(second.get("freightAllocatedCents").asLong()).isEqualTo(8000L);
        assertThat(second.get("status").asText()).isEqualTo("COMPLETED");

        // target store is the initiating store here, so create a separate central purchase for the
        // write-boundary check; this store purchase is already COMPLETED and cannot be cancelled.
        mockMvc.perform(post("/api/aftersales/purchase-orders/" + poId + "/cancel")
                        .header("Authorization", "Bearer " + partsA2)
                        .header("X-Store-Id", "1102"))
                .andExpect(status().isConflict());
        String tenantB = login(1002, "sales-b1");
        mockMvc.perform(get("/api/aftersales/purchase-orders/" + poId)
                        .header("Authorization", "Bearer " + tenantB))
                .andExpect(status().isNotFound());
    }

    @Test
    void ac5ReturnUsesOriginalBatchAndRejectsExcess() throws Exception {
        String partsA2 = login(1001, "parts-a2");
        String manager = login(1001, "aftmgr-a2");

        long poId = createAndReceive(partsA2, manager, 4302, 20, 2000, 0);
        long batchId = jdbcTemplate.queryForObject("""
                SELECT id FROM aft_part_stock_batch
                WHERE tenant_id = 1001 AND store_id = 1102 AND source_type = 'PURCHASE_IN'
                  AND source_biz_id IN (SELECT id FROM aft_part_purchase_receipt WHERE po_id = ?)
                """, Long.class, poId);
        jdbcTemplate.update("UPDATE aft_part_stock_batch SET remaining_qty = 15 WHERE id = ?", batchId);
        mockMvc.perform(post("/api/aftersales/purchase-orders/" + poId + "/returns")
                        .header("Authorization", "Bearer " + partsA2)
                        .header("X-Store-Id", "1102")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reason":"damaged","items":[{"batchId":%d,"qty":20}]}
                                """.formatted(batchId)))
                .andExpect(status().isConflict());

        JsonNode returned = body(post("/api/aftersales/purchase-orders/" + poId + "/returns")
                .header("Authorization", "Bearer " + partsA2)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"reason":"damaged","items":[{"batchId":%d,"qty":10}]}
                        """.formatted(batchId)));
        assertThat(returned.get("payableReductionCents").asLong()).isGreaterThan(0);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT remaining_qty FROM aft_part_stock_batch WHERE id = ?
                """, Integer.class, batchId)).isEqualTo(5);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM aft_part_stock_txn
                WHERE tenant_id = 1001 AND txn_type = 'PURCHASE_RETURN' AND batch_id = ?
                """, Integer.class, batchId)).isEqualTo(1);

        JsonNode returns = body(get("/api/aftersales/purchase-orders/" + poId + "/returns")
                .header("Authorization", "Bearer " + partsA2)
                .header("X-Store-Id", "1102"));
        assertThat(returns).isNotEmpty();
        assertThat(returns.get(0).get("sku_name").asText()).isEqualTo("原厂前刹车片");
    }

    @Test
    void ac6CentralPurchaseIsVisibleToBothStoresButOnlyTargetStoreReceives() throws Exception {
        String admin = login(1001, "admin-a");
        String partsA2 = login(1001, "parts-a2");
        String manager = login(1001, "aftmgr-a1");

        JsonNode created = body(post("/api/aftersales/purchase-orders")
                .header("Authorization", "Bearer " + admin)
                .header("X-Store-Id", "1101")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"purchaseScope":"GROUP_CENTRAL","targetStoreId":1102,
                         "settlementOwner":"GROUP","supplierId":6201,"warehouseId":5502,
                         "freightCents":0,
                         "items":[{"partSkuId":4301,"qty":2,"taxRate":0.13,
                                   "taxIncludedPriceCents":11300,"taxExcludedPriceCents":10000}]}
                        """));
        long poId = created.get("order").get("id").asLong();
        assertThat(created.get("order").get("settlement_owner").asText()).isEqualTo("GROUP");
        body(post("/api/aftersales/purchase-orders/" + poId + "/submit")
                .header("Authorization", "Bearer " + admin)
                .header("X-Store-Id", "1101"));
        Long instanceId = jdbcTemplate.queryForObject("""
                SELECT id FROM apr_instance WHERE biz_type = 'PART_PURCHASE' AND biz_id = ?
                """, Long.class, poId);
        body(post("/api/approvals/" + instanceId + "/approve")
                .header("Authorization", "Bearer " + manager));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM aft_part_purchase_order WHERE id = ?", String.class, poId))
                .isEqualTo("APPROVED");

        JsonNode targetView = body(get("/api/aftersales/purchase-orders/" + poId)
                .header("Authorization", "Bearer " + partsA2)
                .header("X-Store-Id", "1102"));
        assertThat(targetView.get("order").get("id").asLong()).isEqualTo(poId);
        String tenantB = login(1002, "sales-b1");
        mockMvc.perform(get("/api/aftersales/purchase-orders/" + poId)
                        .header("Authorization", "Bearer " + tenantB))
                .andExpect(status().isNotFound());

        // initiating store cannot receive on behalf of target store
        long poItemId = jdbcTemplate.queryForObject("""
                SELECT id FROM aft_part_purchase_order_item WHERE po_id = ?
                """, Long.class, poId);
        mockMvc.perform(post("/api/aftersales/purchase-orders/" + poId + "/receipts")
                        .header("Authorization", "Bearer " + admin)
                        .header("X-Store-Id", "1101")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"poItemId\":%d,\"qty\":2}]}".formatted(poItemId)))
                .andExpect(status().isForbidden());
    }

    @Test
    void centralPurchaseReturnFromInitiatingStoreUpdatesTargetStoreStock() throws Exception {
        String admin = login(1001, "admin-a");
        String partsA2 = login(1001, "parts-a2");
        String managerA1 = login(1001, "aftmgr-a1");

        JsonNode created = body(post("/api/aftersales/purchase-orders")
                .header("Authorization", "Bearer " + admin)
                .header("X-Store-Id", "1101")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"purchaseScope":"GROUP_CENTRAL","targetStoreId":1102,
                         "settlementOwner":"GROUP","supplierId":6201,"warehouseId":5502,
                         "freightCents":0,
                         "items":[{"partSkuId":4301,"qty":4,"taxRate":0.13,
                                   "taxIncludedPriceCents":11300,"taxExcludedPriceCents":10000}]}
                        """));
        long poId = created.get("order").get("id").asLong();
        body(post("/api/aftersales/purchase-orders/" + poId + "/submit")
                .header("Authorization", "Bearer " + admin)
                .header("X-Store-Id", "1101"));
        Long instanceId = jdbcTemplate.queryForObject("""
                SELECT id FROM apr_instance WHERE biz_type = 'PART_PURCHASE' AND biz_id = ?
                """, Long.class, poId);
        body(post("/api/approvals/" + instanceId + "/approve")
                .header("Authorization", "Bearer " + managerA1));

        long poItemId = jdbcTemplate.queryForObject("""
                SELECT id FROM aft_part_purchase_order_item WHERE po_id = ?
                """, Long.class, poId);
        body(post("/api/aftersales/purchase-orders/" + poId + "/receipts")
                .header("Authorization", "Bearer " + partsA2)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"items\":[{\"poItemId\":%d,\"qty\":4}]}".formatted(poItemId)));

        long batchId = jdbcTemplate.queryForObject("""
                SELECT id FROM aft_part_stock_batch
                WHERE tenant_id = 1001 AND store_id = 1102 AND part_sku_id = 4301
                  AND source_type = 'PURCHASE_IN'
                  AND source_biz_id IN (SELECT id FROM aft_part_purchase_receipt WHERE po_id = ?)
                """, Long.class, poId);
        long payableId = jdbcTemplate.queryForObject("""
                SELECT id FROM fin_payable
                WHERE tenant_id = 1001 AND biz_type = 'PART_PURCHASE_RECEIPT'
                  AND biz_id IN (SELECT id FROM aft_part_purchase_receipt WHERE po_id = ?)
                """, Long.class, poId);
        long payableBefore = jdbcTemplate.queryForObject(
                "SELECT adjusted_amount_cents FROM fin_payable WHERE id = ?", Long.class, payableId);
        int stockBefore = jdbcTemplate.queryForObject("""
                SELECT on_hand_qty FROM aft_part_stock
                WHERE tenant_id = 1001 AND store_id = 1102 AND warehouse_id = 5502 AND part_sku_id = 4301
                """, Integer.class);

        JsonNode returned = body(post("/api/aftersales/purchase-orders/" + poId + "/returns")
                .header("Authorization", "Bearer " + managerA1)
                .header("X-Store-Id", "1101")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"reason":"wrong part","items":[{"batchId":%d,"qty":2}]}
                        """.formatted(batchId)));
        assertThat(returned.get("payableReductionCents").asLong()).isEqualTo(22600L);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT adjusted_amount_cents FROM fin_payable WHERE id = ?", Long.class, payableId))
                .isEqualTo(payableBefore - 22600L);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT remaining_qty FROM aft_part_stock_batch WHERE id = ?
                """, Integer.class, batchId)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT on_hand_qty FROM aft_part_stock
                WHERE tenant_id = 1001 AND store_id = 1102 AND warehouse_id = 5502 AND part_sku_id = 4301
                """, Integer.class)).isEqualTo(stockBefore - 2);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM aft_part_stock_txn
                WHERE tenant_id = 1001 AND store_id = 1102 AND txn_type = 'PURCHASE_RETURN'
                  AND batch_id = ?
                """, Integer.class, batchId)).isEqualTo(1);

        JsonNode targetReturned = body(post("/api/aftersales/purchase-orders/" + poId + "/returns")
                .header("Authorization", "Bearer " + partsA2)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"reason":"target store return","items":[{"batchId":%d,"qty":1}]}
                        """.formatted(batchId)));
        assertThat(targetReturned.get("payableReductionCents").asLong()).isEqualTo(11300L);
    }

    @Test
    void duplicateSkuLinesAreRejectedOnPurchaseCreation() throws Exception {
        String partsA2 = login(1001, "parts-a2");
        mockMvc.perform(post("/api/aftersales/purchase-orders")
                        .header("Authorization", "Bearer " + partsA2)
                        .header("X-Store-Id", "1102")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"purchaseScope":"STORE","targetStoreId":1102,
                                 "settlementOwner":"TARGET_STORE","supplierId":6201,
                                 "warehouseId":5502,"freightCents":0,
                                 "items":[
                                   {"partSkuId":4301,"qty":1,"taxRate":0.13,
                                    "taxIncludedPriceCents":11300,"taxExcludedPriceCents":10000},
                                   {"partSkuId":4301,"qty":2,"taxRate":0.13,
                                    "taxIncludedPriceCents":11300,"taxExcludedPriceCents":10000}
                                 ]}
                                """))
                .andExpect(status().isBadRequest());
    }

    private long createAndReceive(String parts, String manager, long skuId, int qty,
                                  long freight, long priceExtra) throws Exception {
        JsonNode created = body(post("/api/aftersales/purchase-orders")
                .header("Authorization", "Bearer " + parts)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"purchaseScope":"STORE","targetStoreId":1102,"settlementOwner":"TARGET_STORE",
                         "supplierId":6201,"warehouseId":5502,"freightCents":%d,
                         "items":[{"partSkuId":%d,"qty":%d,"taxRate":0.13,
                                   "taxIncludedPriceCents":%d,"taxExcludedPriceCents":%d}]}
                        """.formatted(freight, skuId, qty, 11300 + priceExtra, 10000 + priceExtra)));
        long poId = created.get("order").get("id").asLong();
        body(post("/api/aftersales/purchase-orders/" + poId + "/submit")
                .header("Authorization", "Bearer " + parts)
                .header("X-Store-Id", "1102"));
        Long instanceId = jdbcTemplate.queryForObject("""
                SELECT id FROM apr_instance WHERE biz_type = 'PART_PURCHASE' AND biz_id = ?
                """, Long.class, poId);
        body(post("/api/approvals/" + instanceId + "/approve")
                .header("Authorization", "Bearer " + manager));
        long poItemId = jdbcTemplate.queryForObject("""
                SELECT id FROM aft_part_purchase_order_item WHERE po_id = ?
                """, Long.class, poId);
        body(post("/api/aftersales/purchase-orders/" + poId + "/receipts")
                .header("Authorization", "Bearer " + parts)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"items\":[{\"poItemId\":%d,\"qty\":%d}]}".formatted(poItemId, qty)));
        return poId;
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
