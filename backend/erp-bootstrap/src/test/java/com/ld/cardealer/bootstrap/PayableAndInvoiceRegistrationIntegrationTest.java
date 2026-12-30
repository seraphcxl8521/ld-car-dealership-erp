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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class PayableAndInvoiceRegistrationIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void payablePaymentWritesOutTxnAndRejectsOverpayment() throws Exception {
        String partsA2 = login(1001, "parts-a2");
        String manager = login(1001, "aftmgr-a2");
        String cashier = login(1001, "gfinance-a");
        long payableId = createPayable(partsA2, manager, 4301, 2, 0);
        long amount = jdbcTemplate.queryForObject(
                "SELECT adjusted_amount_cents FROM fin_payable WHERE id = ?", Long.class, payableId);

        JsonNode partial = body(post("/api/finance/payables/" + payableId + "/payments")
                .header("Authorization", "Bearer " + cashier)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amountCents\":100,\"voucherNote\":\"bank slip\"}"));
        assertThat(partial.get("status").asText()).isEqualTo("PARTIAL_PAID");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM fin_payment_txn
                WHERE tenant_id = 1001 AND payable_id = ? AND direction = 'OUT' AND ar_id IS NULL
                """, Integer.class, payableId)).isEqualTo(1);
        mockMvc.perform(post("/api/finance/payables/" + payableId + "/payments")
                        .header("Authorization", "Bearer " + cashier)
                        .header("X-Store-Id", "1102")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountCents\":%d,\"voucherNote\":\"over\"}"
                                .formatted(amount + 1)))
                .andExpect(status().isBadRequest());

        JsonNode paid = body(post("/api/finance/payables/" + payableId + "/payments")
                .header("Authorization", "Bearer " + cashier)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amountCents\":%d,\"voucherNote\":\"rest\"}".formatted(amount - 100)));
        assertThat(paid.get("status").asText()).isEqualTo("PAID");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT paid_amount_cents FROM fin_payable WHERE id = ?", Long.class, payableId))
                .isEqualTo(amount);
    }

    @Test
    void halfPaymentKeepsPayablePartialPaid() throws Exception {
        String partsA2 = login(1001, "parts-a2");
        String manager = login(1001, "aftmgr-a2");
        String cashier = login(1001, "gfinance-a");
        long payableId = createPayable(partsA2, manager, 4301, 1, 0);
        long amount = jdbcTemplate.queryForObject(
                "SELECT adjusted_amount_cents FROM fin_payable WHERE id = ?", Long.class, payableId);
        long half = amount / 2;

        JsonNode partial = body(post("/api/finance/payables/" + payableId + "/payments")
                .header("Authorization", "Bearer " + cashier)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amountCents\":%d,\"voucherNote\":\"half\"}".formatted(half)));
        assertThat(partial.get("status").asText()).isEqualTo("PARTIAL_PAID");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT paid_amount_cents FROM fin_payable WHERE id = ?", Long.class, payableId))
                .isEqualTo(half);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM fin_payable WHERE id = ? AND status = 'PARTIAL_PAID' AND paid_at IS NULL
                """, Integer.class, payableId)).isEqualTo(1);
    }

    @Test
    void inputInvoiceCanBeRegisteredButNotRedFlushed() throws Exception {
        String partsA2 = login(1001, "parts-a2");
        String manager = login(1001, "aftmgr-a2");
        String cashier = login(1001, "gfinance-a");
        long payableId = createPayable(partsA2, manager, 4301, 1, 0);
        long receiptId = jdbcTemplate.queryForObject("""
                SELECT biz_id FROM fin_payable WHERE id = ?
                """, Long.class, payableId);
        JsonNode registered = body(post("/api/finance/invoices/input")
                .header("Authorization", "Bearer " + cashier)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"bizType":"PART_PURCHASE_RECEIPT","bizId":%d,"invoiceType":"VAT_SPECIAL",
                         "invoiceCode":"310026","invoiceNo":"INPUT-%d","sellerName":"华东原厂配件供应中心",
                         "sellerTaxNo":"91310000DEMO","amountCents":10000,"taxCents":1300,
                         "archiveRef":"demo://input/invoice"}
                        """.formatted(receiptId, System.nanoTime())));
        long invoiceId = registered.get("id").asLong();
        assertThat(registered.get("status").asText()).isEqualTo("REGISTERED");
        assertThat(registered.get("invoice_direction").asText()).isEqualTo("INPUT");
        mockMvc.perform(post("/api/finance/invoices/" + invoiceId + "/red-flush")
                        .header("Authorization", "Bearer " + cashier)
                        .header("X-Store-Id", "1102")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"not allowed\"}"))
                .andExpect(status().isConflict());
    }

    private long createPayable(String parts, String manager, long skuId, int qty, long freight)
            throws Exception {
        JsonNode created = body(post("/api/aftersales/purchase-orders")
                .header("Authorization", "Bearer " + parts)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"purchaseScope":"STORE","targetStoreId":1102,"settlementOwner":"TARGET_STORE",
                         "supplierId":6201,"warehouseId":5502,"freightCents":%d,
                         "items":[{"partSkuId":%d,"qty":%d,"taxRate":0.13,
                                   "taxIncludedPriceCents":11300,"taxExcludedPriceCents":10000}]}
                        """.formatted(freight, skuId, qty)));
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
                .content("{\"items\":[{\"poItemId\":%d,\"qty\":%d}]}".formatted(poItemId, qty)));
        return receipt.get("payableId").asLong();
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
