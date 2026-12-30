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

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class DocumentTimeQueryIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void salesOrderListEndDateIsInclusiveForWholeDayAndExcludesNextMidnight() throws Exception {
        String sales = login(1001, "sales-a1");
        long endOfDayId = 990000101L;
        long nextMidnightId = 990000102L;
        try {
            insertSalesOrder(endOfDayId, "SO-TIME-END-" + endOfDayId,
                    LocalDateTime.of(2026, 12, 25, 23, 59, 59, 999_000_000));
            insertSalesOrder(nextMidnightId, "SO-TIME-NEXT-" + nextMidnightId,
                    LocalDateTime.of(2026, 12, 26, 0, 0, 0, 0));

            JsonNode day = body(get("/api/sales-orders")
                    .header("Authorization", "Bearer " + sales)
                    .param("timeField", "createdAt")
                    .param("startDate", "2026-12-25")
                    .param("endDate", "2026-12-25"));
            assertThat(day.findValuesAsText("id")).contains(String.valueOf(endOfDayId))
                    .doesNotContain(String.valueOf(nextMidnightId));

            JsonNode inclusive = body(get("/api/sales-orders")
                    .header("Authorization", "Bearer " + sales)
                    .param("timeField", "createdAt")
                    .param("startDate", "2026-12-25")
                    .param("endDate", "2026-12-26"));
            assertThat(inclusive.findValuesAsText("id"))
                    .contains(String.valueOf(endOfDayId), String.valueOf(nextMidnightId));
        } finally {
            jdbcTemplate.update("DELETE FROM sal_order WHERE id IN (?, ?)", endOfDayId, nextMidnightId);
        }
    }

    @Test
    void timeFieldWhitelistAndValidationRejectArbitraryColumns() throws Exception {
        String sales = login(1001, "sales-a1");
        mockMvc.perform(get("/api/sales-orders")
                        .header("Authorization", "Bearer " + sales)
                        .param("timeField", "created_at"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/sales-orders")
                        .header("Authorization", "Bearer " + sales)
                        .param("startDate", "2026-12-25"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/sales-orders")
                        .header("Authorization", "Bearer " + sales)
                        .param("startDate", "2026-12-26")
                        .param("endDate", "2026-12-25"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void dateFieldUsesInclusiveDateFiltering() throws Exception {
        String sales = login(1001, "sales-a1");
        long id = 990000103L;
        try {
            jdbcTemplate.update("""
                    INSERT INTO sal_order
                    (id, tenant_id, store_id, order_no, customer_id, sales_consultant_id,
                     vehicle_sale_price_cents, paid_amount_cents, status, order_mode,
                     payment_method, expected_delivery_date, created_at, updated_at)
                    VALUES (?, 1001, 1101, ?, 6001, 3002, 16000000, 0, 'SIGNED', 'SPOT',
                            'FULL', DATE '2026-12-25', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                    """, id, "SO-DATE-" + id);
            JsonNode matched = body(get("/api/sales-orders")
                    .header("Authorization", "Bearer " + sales)
                    .param("timeField", "expectedDeliveryDate")
                    .param("startDate", "2026-12-25")
                    .param("endDate", "2026-12-25"));
            assertThat(matched.findValuesAsText("id")).contains(String.valueOf(id));
            JsonNode missed = body(get("/api/sales-orders")
                    .header("Authorization", "Bearer " + sales)
                    .param("timeField", "expectedDeliveryDate")
                    .param("startDate", "2026-12-26")
                    .param("endDate", "2026-12-26"));
            assertThat(missed.findValuesAsText("id")).doesNotContain(String.valueOf(id));
        } finally {
            jdbcTemplate.update("DELETE FROM sal_order WHERE id = ?", id);
        }
    }

    @Test
    void salesOrderMilestonesAreWrittenByServerAndIgnoreRequestBodyOverrides() throws Exception {
        String sales = login(1001, "sales-a1");
        String keeper = login(1001, "parts-a1");
        String cashier = login(1001, "cashier-a1");
        String vin = "VIN-MILESTONE-" + System.nanoTime();
        JsonNode inbound = body(post("/api/purchases/inbound")
                .header("Authorization", "Bearer " + keeper)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"vin":"%s","vehicleSkuId":4001,"purchasePriceCents":14500000}
                        """.formatted(vin)));
        long vehicleId = inbound.get("id").asLong();
        JsonNode order = body(post("/api/sales-orders")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerId":6001,"vehicleId":%d,"salePriceCents":16000000,
                         "draft":true,"signedAt":"2020-01-01 00:00:00",
                         "expectedDeliveryDate":"2026-12-30"}
                        """.formatted(vehicleId)));
        long orderId = order.get("id").asLong();
        Map<String, Object> created = jdbcTemplate.queryForMap(
                "SELECT signed_at, expected_delivery_date, created_at FROM sal_order WHERE id = ?", orderId);
        assertThat(created.get("signed_at")).isNull();
        assertThat(((java.sql.Date) created.get("expected_delivery_date")).toLocalDate())
                .isEqualTo(LocalDate.of(2026, 12, 30));

        JsonNode signed = body(post("/api/sales-orders/" + orderId + "/sign")
                .header("Authorization", "Bearer " + sales));
        assertThat(signed.get("status").asText()).isEqualTo("SIGNED");
        assertThat(signed.get("signedAt").isNull()).isFalse();
        assertThat(signed.get("signedAt").asText()).doesNotStartWith("2020-01-01");

        long arId = jdbcTemplate.queryForObject("""
                SELECT id FROM fin_receivable WHERE tenant_id = 1001 AND biz_type = 'VEHICLE_SALES'
                  AND biz_id = ? LIMIT 1
                """, Long.class, orderId);
        JsonNode transfer = body(post("/api/finance/transfers")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"arId":%d,"amountCents":16000000,"voucherNote":"milestone test"}
                        """.formatted(arId)));
        body(post("/api/finance/payments/" + transfer.get("id").asLong() + "/confirm")
                .header("Authorization", "Bearer " + cashier));
        Map<String, Object> paid = jdbcTemplate.queryForMap("""
                SELECT paid_at, full_paid_at, deposit_paid_at FROM fin_receivable r
                JOIN sal_order o ON o.id = r.biz_id AND o.tenant_id = r.tenant_id
                WHERE r.id = ?
                """, arId);
        assertThat(paid.get("paid_at")).isNotNull();
        assertThat(paid.get("full_paid_at")).isNotNull();
        assertThat(paid.get("deposit_paid_at")).isNotNull();
    }

    @Test
    void purchaseAndAfterSalesListsExposeTimeFieldsAndRejectUnknownField() throws Exception {
        String keeper = login(1001, "parts-a1");
        String advisor = login(1001, "sa-a1");
        JsonNode purchases = body(get("/api/purchases")
                .header("Authorization", "Bearer " + keeper)
                .param("timeField", "expectedArrivalDate")
                .param("startDate", "2026-01-01")
                .param("endDate", "2027-12-31"));
        assertThat(purchases.get("items").isArray()).isTrue();
        assertThat(purchases.get("page").asInt()).isEqualTo(1);
        assertThat(purchases.get("size").asInt()).isEqualTo(20);
        mockMvc.perform(get("/api/purchases")
                        .header("Authorization", "Bearer " + keeper)
                        .param("timeField", "drop_table"))
                .andExpect(status().isBadRequest());
        JsonNode workOrders = body(get("/api/aftersales/work-orders")
                .header("Authorization", "Bearer " + advisor)
                .param("timeField", "closedAt")
                .param("startDate", "2026-01-01")
                .param("endDate", "2027-12-31"));
        assertThat(workOrders.get("items").isArray()).isTrue();
        assertThat(workOrders.get("page").asInt()).isEqualTo(1);
        assertThat(workOrders.get("size").asInt()).isEqualTo(20);
    }

    @Test
    void aftersalesReceiptAndReturnListsFilterByBusinessTime() throws Exception {
        String parts = login(1001, "parts-a2");
        String manager = login(1001, "aftmgr-a2");
        JsonNode created = body(post("/api/aftersales/purchase-orders")
                .header("Authorization", "Bearer " + parts)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"purchaseScope":"STORE","targetStoreId":1102,"settlementOwner":"TARGET_STORE",
                         "supplierId":6201,"warehouseId":5502,"freightCents":0,
                         "items":[{"partSkuId":4301,"qty":2,"taxRate":0.13,
                                   "taxIncludedPriceCents":11300,"taxExcludedPriceCents":10000}]}
                        """));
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
        JsonNode receipt = body(post("/api/aftersales/purchase-orders/" + poId + "/receipts")
                .header("Authorization", "Bearer " + parts)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"items\":[{\"poItemId\":%d,\"qty\":2}]}".formatted(poItemId)));
        long batchId = jdbcTemplate.queryForObject("""
                SELECT id FROM aft_part_stock_batch
                WHERE tenant_id = 1001 AND store_id = 1102 AND source_type = 'PURCHASE_IN'
                  AND source_biz_id = ?
                """, Long.class, receipt.get("receiptId").asLong());
        body(post("/api/aftersales/purchase-orders/" + poId + "/returns")
                .header("Authorization", "Bearer " + parts)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"reason":"filter test","items":[{"batchId":%d,"qty":1}]}
                        """.formatted(batchId)));
        String today = LocalDate.now().toString();
        JsonNode receipts = body(get("/api/aftersales/purchase-orders/" + poId + "/receipts")
                .header("Authorization", "Bearer " + parts)
                .header("X-Store-Id", "1102")
                .param("timeField", "receivedAt")
                .param("startDate", today)
                .param("endDate", today));
        assertThat(receipts).isNotEmpty();
        JsonNode returns = body(get("/api/aftersales/purchase-orders/" + poId + "/returns")
                .header("Authorization", "Bearer " + parts)
                .header("X-Store-Id", "1102")
                .param("timeField", "returnedAt")
                .param("startDate", today)
                .param("endDate", today));
        assertThat(returns).isNotEmpty();
        assertThat(returns.get(0).has("returned_at")).isTrue();
        mockMvc.perform(get("/api/aftersales/purchase-orders/" + poId + "/returns")
                        .header("Authorization", "Bearer " + parts)
                        .header("X-Store-Id", "1102")
                        .param("timeField", "created_at"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void financePaymentAndReceivableListsFilterByTimeField() throws Exception {
        String cashier = login(1001, "cashier-a1");
        String today = LocalDate.now().toString();
        JsonNode orders = body(get("/api/finance/payment-orders")
                .header("Authorization", "Bearer " + cashier)
                .param("timeField", "createdAt")
                .param("startDate", today)
                .param("endDate", today));
        assertThat(orders.has("items")).isTrue();
        assertThat(orders.get("items").isArray()).isTrue();
        JsonNode txns = body(get("/api/finance/payment-txns")
                .header("Authorization", "Bearer " + cashier)
                .param("timeField", "occurredAt")
                .param("startDate", "2026-01-01")
                .param("endDate", "2027-12-31"));
        assertThat(txns.has("items")).isTrue();
        assertThat(txns.get("items").isArray()).isTrue();
        JsonNode receivables = body(get("/api/finance/receivables")
                .header("Authorization", "Bearer " + cashier)
                .param("timeField", "dueDate")
                .param("startDate", "2026-01-01")
                .param("endDate", "2027-12-31"));
        assertThat(receivables.has("items")).isTrue();
        assertThat(receivables.get("items").isArray()).isTrue();
        mockMvc.perform(get("/api/finance/payment-txns")
                        .header("Authorization", "Bearer " + cashier)
                        .param("timeField", "created_at"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void deliveryRecordsListDefaultsToDeliveredAtAndSupportsCreatedAt() throws Exception {
        String sales = login(1001, "sales-a1");
        String today = LocalDate.now().toString();
        JsonNode deliveries = body(get("/api/sales-orders/delivery-records")
                .header("Authorization", "Bearer " + sales)
                .param("startDate", "2026-01-01")
                .param("endDate", "2027-12-31"));
        assertThat(deliveries.get("items").isArray()).isTrue();
        assertThat(deliveries.get("page").asInt()).isEqualTo(1);
        assertThat(deliveries.get("size").asInt()).isEqualTo(20);
        mockMvc.perform(get("/api/sales-orders/delivery-records")
                        .header("Authorization", "Bearer " + sales)
                        .param("timeField", "delivered_at"))
                .andExpect(status().isBadRequest());
        JsonNode created = body(get("/api/sales-orders/delivery-records")
                .header("Authorization", "Bearer " + sales)
                .param("timeField", "createdAt")
                .param("startDate", today)
                .param("endDate", today));
        assertThat(created.get("items").isArray()).isTrue();
    }

    @Test
    void cancelAndVoidNodesWriteTimestampsAndExposeTimeField() throws Exception {
        String sales = login(1001, "sales-a1");
        String keeper = login(1001, "parts-a1");
        String cashier = login(1001, "cashier-a1");
        String advisor = login(1001, "sa-a1");

        JsonNode purchase = body(post("/api/purchases/orders")
                .header("Authorization", "Bearer " + keeper)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"supplierName":"取消测试主机厂","items":[
                          {"vin":"VIN-CANCEL-%d","vehicleSkuId":4001,"unitPriceCents":10000000}
                        ]}
                        """.formatted(System.nanoTime())));
        long poId = purchase.get("order").get("id").asLong();
        body(post("/api/purchases/orders/" + poId + "/cancel")
                .header("Authorization", "Bearer " + keeper)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"cancel test\"}"));
        Map<String, Object> purchaseRow = jdbcTemplate.queryForMap(
                "SELECT status, cancelled_at FROM veh_purchase_order WHERE id = ?", poId);
        assertThat(purchaseRow.get("status")).isEqualTo("CANCELLED");
        assertThat(purchaseRow.get("cancelled_at")).isNotNull();

        String vin = "VIN-VOID-" + System.nanoTime();
        JsonNode inbound = body(post("/api/purchases/inbound")
                .header("Authorization", "Bearer " + keeper)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"vin":"%s","vehicleSkuId":4001,"purchasePriceCents":14500000}
                        """.formatted(vin)));
        JsonNode draft = body(post("/api/sales-orders")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerId":6001,"vehicleId":%d,"salePriceCents":16000000,"draft":true}
                        """.formatted(inbound.get("id").asLong())));
        long orderId = draft.get("id").asLong();
        JsonNode voided = body(post("/api/sales-orders/" + orderId + "/contracts/void")
                .header("Authorization", "Bearer " + sales));
        assertThat(voided.get("signStatus").asText()).isEqualTo("VOIDED");
        assertThat(voided.get("voidedAt").isNull()).isFalse();
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM ext_esign_contract
                WHERE tenant_id = 1001 AND biz_type = 'VEHICLE_SALES' AND biz_id = ?
                  AND sign_status = 'VOIDED' AND voided_at IS NOT NULL
                """, Integer.class, orderId)).isEqualTo(1);

        JsonNode reception = body(post("/api/aftersales/receptions")
                .header("Authorization", "Bearer " + advisor)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"vin":"VIN-REC-CANCEL-%d","plateNo":"浙A·CANCEL","customerId":6001,
                         "mileageKm":10000,"fuelLevelPct":50,"customerComplaint":"cancel test"}
                        """.formatted(System.nanoTime())));
        long receptionId = reception.get("id").asLong();
        JsonNode cancelledReception = body(post("/api/aftersales/receptions/" + receptionId + "/cancel")
                .header("Authorization", "Bearer " + advisor));
        assertThat(cancelledReception.get("status").asText()).isEqualTo("CANCELLED");
        assertThat(cancelledReception.get("cancelledAt").isNull()).isFalse();

        JsonNode receivable = body(get("/api/finance/receivables")
                .header("Authorization", "Bearer " + cashier)
                .param("timeField", "dueDate")
                .param("startDate", "2026-01-01")
                .param("endDate", "2027-12-31"));
        assertThat(receivable.has("items")).isTrue();
        assertThat(receivable.get("items").isArray()).isTrue();
    }

    @Test
    void listSortingHonorsWhitelistAndRejectsUnknownField() throws Exception {
        String sales = login(1001, "sales-a1");
        long idA = 990000201L;
        long idB = 990000202L;
        try {
            insertSalesOrder(idA, "SO-SORT-A-" + idA, LocalDateTime.of(2026, 12, 25, 10, 0));
            insertSalesOrder(idB, "SO-SORT-B-" + idB, LocalDateTime.of(2026, 12, 25, 11, 0));

            JsonNode asc = body(get("/api/sales-orders")
                    .header("Authorization", "Bearer " + sales)
                    .param("keyword", "SO-SORT-")
                    .param("sortField", "orderNo")
                    .param("sortOrder", "asc"));
            assertThat(asc.get("items").findValuesAsText("orderNo")).containsExactly(
                    "SO-SORT-A-" + idA, "SO-SORT-B-" + idB);

            JsonNode desc = body(get("/api/sales-orders")
                    .header("Authorization", "Bearer " + sales)
                    .param("keyword", "SO-SORT-")
                    .param("sortField", "orderNo")
                    .param("sortOrder", "desc"));
            assertThat(desc.get("items").findValuesAsText("orderNo")).containsExactly(
                    "SO-SORT-B-" + idB, "SO-SORT-A-" + idA);

            mockMvc.perform(get("/api/sales-orders")
                            .header("Authorization", "Bearer " + sales)
                            .param("sortField", "drop_table"))
                    .andExpect(status().isBadRequest());
        } finally {
            jdbcTemplate.update("DELETE FROM sal_order WHERE id IN (?, ?)", idA, idB);
        }
    }

    @Test
    void listSkipsCountWhenWithTotalFalseAndReturnsTotalWhenTrue() throws Exception {
        String sales = login(1001, "sales-a1");
        long idA = 990000203L;
        long idB = 990000204L;
        try {
            insertSalesOrder(idA, "SO-TOTAL-A-" + idA, LocalDateTime.of(2026, 12, 26, 10, 0));
            insertSalesOrder(idB, "SO-TOTAL-B-" + idB, LocalDateTime.of(2026, 12, 26, 11, 0));

            JsonNode withoutTotal = body(get("/api/sales-orders")
                    .header("Authorization", "Bearer " + sales)
                    .param("keyword", "SO-TOTAL-")
                    .param("withTotal", "false"));
            assertThat(withoutTotal.get("items")).hasSize(2);
            assertThat(withoutTotal.get("total").asLong()).isZero();
            JsonNode summaryWithoutTotal = withoutTotal.get("summary");
            if (summaryWithoutTotal != null && summaryWithoutTotal.has("totalCount")) {
                assertThat(summaryWithoutTotal.get("totalCount").isNull()).isTrue();
            }

            JsonNode withTotal = body(get("/api/sales-orders")
                    .header("Authorization", "Bearer " + sales)
                    .param("keyword", "SO-TOTAL-")
                    .param("withTotal", "true"));
            assertThat(withTotal.get("total").asLong()).isEqualTo(2L);
            assertThat(withTotal.get("summary").get("totalCount").asLong()).isEqualTo(2L);

            JsonNode defaultTotal = body(get("/api/sales-orders")
                    .header("Authorization", "Bearer " + sales)
                    .param("keyword", "SO-TOTAL-"));
            assertThat(defaultTotal.get("total").asLong()).isEqualTo(2L);
        } finally {
            jdbcTemplate.update("DELETE FROM sal_order WHERE id IN (?, ?)", idA, idB);
        }
    }

    private void insertSalesOrder(long id, String orderNo, LocalDateTime createdAt) {
        Timestamp ts = Timestamp.valueOf(createdAt);
        jdbcTemplate.update("""
                INSERT INTO sal_order
                (id, tenant_id, store_id, order_no, customer_id, sales_consultant_id,
                 vehicle_sale_price_cents, paid_amount_cents, status, order_mode,
                 payment_method, created_at, updated_at)
                VALUES (?, 1001, 1101, ?, 6001, 3002, 16000000, 0, 'SIGNED', 'SPOT',
                        'FULL', ?, ?)
                """, id, orderNo, ts, ts);
    }

    private String login(long tenantId, String username) throws Exception {
        JsonNode body = body(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"tenantId":%d,"username":"%s","password":"%s"}
                        """.formatted(tenantId, username, PASSWORD)));
        return body.get("token").asText();
    }

    private JsonNode body(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder builder)
            throws Exception {
        String json = mockMvc.perform(builder)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode envelope = objectMapper.readTree(json);
        assertThat(envelope.get("code").asInt()).isZero();
        return envelope.get("data");
    }
}
