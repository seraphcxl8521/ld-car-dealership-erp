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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class AftersalesPartsOpsIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void ac4CrossStoreTransferPreservesGroupCostAndAllowsReceivingStoreIssue() throws Exception {
        String partsA1 = login(1001, "parts-a1");
        String partsA2 = login(1001, "parts-a2");
        String manager = login(1001, "aftmgr-a1");

        long groupCostBefore = groupStockCost(1001, 4301);
        JsonNode created = body(post("/api/aftersales/transfers")
                .header("Authorization", "Bearer " + partsA2)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"fromStoreId":1102,"fromWarehouseId":5502,
                         "toStoreId":1101,"toWarehouseId":5501,
                         "items":[{"partSkuId":4301,"qty":2}]}
                        """));
        long transferId = created.get("order").get("id").asLong();
        assertThat(created.get("order").get("status").asText()).isEqualTo("DRAFT");
        assertThat(created.get("order").get("total_cost_cents").asLong()).isEqualTo(10000L);

        // approve requires AFTERSALES_MANAGER
        body(post("/api/aftersales/transfers/" + transferId + "/approve")
                .header("Authorization", "Bearer " + partsA2)
                .header("X-Store-Id", "1102"));
        // approval workflow: manager at the receiving store approves the pending instance
        Long instanceId = jdbcTemplate.queryForObject("""
                SELECT id FROM apr_instance WHERE biz_type = 'AFTER_TRANSFER' AND biz_id = ?
                """, Long.class, transferId);
        body(post("/api/approvals/" + instanceId + "/approve")
                .header("Authorization", "Bearer " + manager)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"transfer ok\"}"));

        JsonNode shipped = body(post("/api/aftersales/transfers/" + transferId + "/ship")
                .header("Authorization", "Bearer " + partsA2)
                .header("X-Store-Id", "1102"));
        assertThat(shipped.get("order").get("status").asText()).isEqualTo("SHIPPED");
        assertThat(groupStockCost(1001, 4301)).isEqualTo(groupCostBefore - 10000L);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM aft_part_stock_txn
                WHERE tenant_id = 1001 AND biz_type = 'PART_TRANSFER' AND biz_id = ?
                  AND txn_type = 'TRANSFER_OUT'
                """, Integer.class, transferId)).isEqualTo(1);

        // receiving store confirms receipt -> creates TRANSFER_IN batch at same cost
        JsonNode received = body(post("/api/aftersales/transfers/" + transferId + "/receive")
                .header("Authorization", "Bearer " + partsA1)
                .header("X-Store-Id", "1101"));
        assertThat(received.get("order").get("status").asText()).isEqualTo("RECEIVED");
        assertThat(groupStockCost(1001, 4301)).isEqualTo(groupCostBefore);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM aft_part_stock_batch
                WHERE tenant_id = 1001 AND store_id = 1101 AND source_type = 'TRANSFER_IN'
                  AND source_biz_id = ? AND remaining_qty = 2 AND unit_cost_cents = 5000
                """, Integer.class, transferId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM aft_part_stock_txn
                WHERE tenant_id = 1001 AND biz_type = 'PART_TRANSFER' AND biz_id = ?
                  AND txn_type = 'TRANSFER_IN'
                """, Integer.class, transferId)).isEqualTo(1);

        // third store cannot view or receive
        String adminA = login(1001, "admin-a");
        mockMvc.perform(get("/api/aftersales/transfers/" + transferId)
                        .header("Authorization", "Bearer " + adminA)
                        .header("X-Store-Id", "1103"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/aftersales/transfers/" + transferId + "/receive")
                        .header("Authorization", "Bearer " + partsA1)
                        .header("X-Store-Id", "1102"))
                .andExpect(status().isForbidden());
    }

    @Test
    void stocktakeFreezesStockAndAppliesLossAndGainAfterApproval() throws Exception {
        String partsA1 = login(1001, "parts-a1");
        String manager = login(1001, "aftmgr-a1");

        // use a dedicated store/warehouse so other tests' stock changes cannot interfere
        jdbcTemplate.update("""
                INSERT INTO mst_warehouse
                (id, tenant_id, store_id, warehouse_code, warehouse_name, warehouse_type, address, status, created_at)
                VALUES (5599, 1001, 1101, 'WH-ST-TEST', '盘点测试仓', 'PART', '测试仓', 'ACTIVE', CURRENT_TIMESTAMP)
                """);
        jdbcTemplate.update("""
                INSERT INTO aft_part_stock
                (id, tenant_id, store_id, warehouse_id, part_sku_id, on_hand_qty, reserved_qty, available_qty,
                 total_cost_cents, min_safety_qty, max_safety_qty, last_outbound_at, is_frozen, version, created_at)
                VALUES
                (5691, 1001, 1101, 5599, 4301, 8, 0, 8, 37000, 0, 20, NULL, FALSE, 0, CURRENT_TIMESTAMP),
                (5692, 1001, 1101, 5599, 4303, 8, 0, 8, 37000, 0, 20, NULL, FALSE, 0, CURRENT_TIMESTAMP)
                """);
        jdbcTemplate.update("""
                INSERT INTO aft_part_stock_batch
                (id, tenant_id, store_id, warehouse_id, part_sku_id, batch_no, source_type, source_biz_id,
                 initial_qty, remaining_qty, unit_cost_cents, received_at, created_at)
                VALUES
                (5791, 1001, 1101, 5599, 4301, 'B-ST-LOSS', 'PURCHASE_IN', 1, 8, 8, 4000,
                 CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
                (5792, 1001, 1101, 5599, 4303, 'B-ST-GAIN', 'PURCHASE_IN', 1, 8, 8, 4000,
                 CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """);
        try {
            JsonNode created = body(post("/api/aftersales/stocktakes")
                    .header("Authorization", "Bearer " + partsA1)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"warehouseId\":5599,\"scopeType\":\"SPOT\",\"blind\":true}"));
            long stocktakeId = created.get("order").get("id").asLong();
            assertThat(created.get("order").get("status").asText()).isEqualTo("IN_PROGRESS");
            assertThat(jdbcTemplate.queryForObject("""
                    SELECT is_frozen FROM aft_part_stock
                    WHERE tenant_id = 1001 AND warehouse_id = 5599 AND part_sku_id = 4303
                    """, Boolean.class)).isTrue();

            List<Map<String, Object>> items = jdbcTemplate.queryForList("""
                    SELECT * FROM aft_part_stocktake_item
                    WHERE tenant_id = 1001 AND stocktake_id = ? ORDER BY id
                    """, stocktakeId);
            long lossItemId = 0;
            long gainItemId = 0;
            for (Map<String, Object> item : items) {
                long sku = ((Number) item.get("part_sku_id")).longValue();
                if (sku == 4301L) {
                    lossItemId = ((Number) item.get("id")).longValue();
                }
                if (sku == 4303L) {
                    gainItemId = ((Number) item.get("id")).longValue();
                }
            }
            // 4301 book 8 -> 7 (loss 1), 4303 book 8 -> 9 (gain 1)
            body(post("/api/aftersales/stocktakes/" + stocktakeId + "/count")
                    .header("Authorization", "Bearer " + partsA1)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(Map.of(
                            "items", List.of(
                                    Map.of("itemId", lossItemId, "countedQty", 7, "remark", "loss"),
                                    Map.of("itemId", gainItemId, "countedQty", 9, "remark", "gain"))))));

            JsonNode submitted = body(post("/api/aftersales/stocktakes/" + stocktakeId + "/submit")
                    .header("Authorization", "Bearer " + partsA1));
            assertThat(submitted.get("order").get("status").asText()).isEqualTo("PENDING_APPROVAL");
            Long instanceId = jdbcTemplate.queryForObject("""
                    SELECT id FROM apr_instance WHERE biz_type = 'AFTER_STOCKTAKE' AND biz_id = ?
                    """, Long.class, stocktakeId);
            body(post("/api/approvals/" + instanceId + "/approve")
                    .header("Authorization", "Bearer " + manager)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"comment\":\"stocktake ok\"}"));
            assertThat(jdbcTemplate.queryForObject("""
                    SELECT status FROM aft_part_stocktake_order WHERE id = ?
                    """, String.class, stocktakeId)).isEqualTo("COMPLETED");
            assertThat(jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM aft_part_stock
                    WHERE tenant_id = 1001 AND warehouse_id = 5599 AND is_frozen = TRUE
                    """, Integer.class)).isZero();
            assertThat(jdbcTemplate.queryForObject("""
                    SELECT on_hand_qty FROM aft_part_stock
                    WHERE tenant_id = 1001 AND warehouse_id = 5599 AND part_sku_id = 4301
                    """, Integer.class)).isEqualTo(7);
            assertThat(jdbcTemplate.queryForObject("""
                    SELECT on_hand_qty FROM aft_part_stock
                    WHERE tenant_id = 1001 AND warehouse_id = 5599 AND part_sku_id = 4303
                    """, Integer.class)).isEqualTo(9);
            assertThat(jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM aft_part_stock_txn
                    WHERE tenant_id = 1001 AND biz_type = 'PART_STOCKTAKE' AND biz_id = ?
                      AND txn_type = 'STOCK_ADJUST'
                    """, Integer.class, stocktakeId)).isEqualTo(2);
            // group cost is conserved: loss 4000, gain 4000
            assertThat(jdbcTemplate.queryForObject("""
                    SELECT total_cost_cents FROM aft_part_stock
                    WHERE tenant_id = 1001 AND warehouse_id = 5599 AND part_sku_id = 4301
                    """, Long.class)).isEqualTo(33000L);
            assertThat(jdbcTemplate.queryForObject("""
                    SELECT total_cost_cents FROM aft_part_stock
                    WHERE tenant_id = 1001 AND warehouse_id = 5599 AND part_sku_id = 4303
                    """, Long.class)).isEqualTo(41000L);
        } finally {
            jdbcTemplate.update("DELETE FROM aft_part_stock_txn WHERE tenant_id = 1001 AND warehouse_id = 5599");
            jdbcTemplate.update("DELETE FROM aft_part_stock_batch WHERE tenant_id = 1001 AND warehouse_id = 5599");
            jdbcTemplate.update("DELETE FROM aft_part_stocktake_item WHERE tenant_id = 1001 AND stocktake_id IN (SELECT id FROM aft_part_stocktake_order WHERE warehouse_id = 5599)");
            jdbcTemplate.update("DELETE FROM aft_part_stocktake_order WHERE tenant_id = 1001 AND warehouse_id = 5599");
            jdbcTemplate.update("DELETE FROM aft_part_stock WHERE tenant_id = 1001 AND warehouse_id = 5599");
            jdbcTemplate.update("DELETE FROM mst_warehouse WHERE tenant_id = 1001 AND id = 5599");
        }
    }

    private long groupStockCost(long tenantId, long partSkuId) {
        return jdbcTemplate.queryForObject("""
                SELECT COALESCE(SUM(total_cost_cents), 0) FROM aft_part_stock
                WHERE tenant_id = ? AND part_sku_id = ?
                """, Long.class, tenantId, partSkuId);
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
