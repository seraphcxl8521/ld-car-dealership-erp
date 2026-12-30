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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class FinanceDocumentQueryIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void receivablePaginationKeywordSummaryAndExport() throws Exception {
        String cashier = login(1001, "cashier-a1");
        String gfinance = login(1001, "gfinance-a");

        JsonNode paged = body(get("/api/finance/receivables")
                .header("Authorization", "Bearer " + gfinance)
                .param("page", "1")
                .param("size", "1"));
        assertThat(paged.get("page").asInt()).isEqualTo(1);
        assertThat(paged.get("size").asInt()).isEqualTo(1);
        assertThat(paged.get("items").size()).isLessThanOrEqualTo(1);
        assertThat(paged.get("total").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(paged.get("summary").get("totalCount").asLong())
                .isEqualTo(paged.get("total").asLong());
        assertThat(paged.get("summary").has("totalReceivableCents")).isTrue();
        assertThat(paged.get("summary").has("totalReceivedCents")).isTrue();
        assertThat(paged.get("summary").has("totalOutstandingCents")).isTrue();

        JsonNode byKeyword = body(get("/api/finance/receivables")
                .header("Authorization", "Bearer " + gfinance)
                .param("keyword", "AR-7101-BALANCE"));
        assertThat(byKeyword.get("total").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(byKeyword.get("items").findValuesAsText("arNo"))
                .contains("AR-7101-BALANCE");

        JsonNode byBizId = body(get("/api/finance/receivables")
                .header("Authorization", "Bearer " + gfinance)
                .param("keyword", "7101"));
        assertThat(byBizId.get("items").findValuesAsText("arNo"))
                .contains("AR-7101-BALANCE");

        JsonNode overdue = body(get("/api/finance/receivables")
                .header("Authorization", "Bearer " + gfinance)
                .param("overdueOnly", "true"));
        assertThat(overdue.get("total").asLong()).isEqualTo(0);
        assertThat(overdue.get("summary").get("totalCount").asLong()).isEqualTo(0);

        mockMvc.perform(get("/api/finance/receivables")
                        .header("Authorization", "Bearer " + gfinance)
                        .param("status", "NOT_A_STATUS"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/finance/receivables")
                        .header("Authorization", "Bearer " + gfinance)
                        .param("size", "101"))
                .andExpect(status().isBadRequest());

        String csv = exportCsv(get("/api/finance/receivables/export")
                .header("Authorization", "Bearer " + cashier));
        assertThat(csv).startsWith("\uFEFF应收单号,归属门店,业务类型");
        assertThat(csv).contains("AR-7101-BALANCE");

        mockMvc.perform(get("/api/finance/receivables/export")
                        .header("Authorization", "Bearer " + gfinance)
                        .param("keyword", "NO-SUCH-RECEIVABLE"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void payablePaymentOrderAndTxnQueriesAndExports() throws Exception {
        String cashier = login(1001, "cashier-a1");
        String admin = login(1001, "admin-a");
        String gfinance = login(1001, "gfinance-a");
        String parts = login(1001, "parts-a2");
        String aftManager = login(1001, "aftmgr-a2");

        JsonNode created = body(post("/api/aftersales/purchase-orders")
                .header("Authorization", "Bearer " + parts)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"purchaseScope":"STORE","targetStoreId":1102,"settlementOwner":"TARGET_STORE",
                         "supplierId":6201,"warehouseId":5502,"freightCents":0,
                         "items":[{"partSkuId":4301,"qty":1,"taxRate":0.13,
                                   "taxIncludedPriceCents":11300,"taxExcludedPriceCents":10000}]}
                        """));
        long poId = created.get("order").get("id").asLong();
        body(post("/api/aftersales/purchase-orders/" + poId + "/submit")
                .header("Authorization", "Bearer " + parts)
                .header("X-Store-Id", "1102"));
        Long instanceId = jdbcTemplate.queryForObject(
                "SELECT id FROM apr_instance WHERE biz_type = 'PART_PURCHASE' AND biz_id = ?",
                Long.class, poId);
        body(post("/api/approvals/" + instanceId + "/approve")
                .header("Authorization", "Bearer " + aftManager));
        long poItemId = jdbcTemplate.queryForObject(
                "SELECT id FROM aft_part_purchase_order_item WHERE po_id = ?", Long.class, poId);
        JsonNode receipt = body(post("/api/aftersales/purchase-orders/" + poId + "/receipts")
                .header("Authorization", "Bearer " + parts)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"items\":[{\"poItemId\":%d,\"qty\":1}]}".formatted(poItemId)));
        long receiptId = receipt.get("receiptId").asLong();
        long payableId = receipt.get("payableId").asLong();
        String receiptNo = jdbcTemplate.queryForObject(
                "SELECT receipt_no FROM aft_part_purchase_receipt WHERE id = ?", String.class, receiptId);
        body(post("/api/finance/payables/" + payableId + "/payments")
                .header("Authorization", "Bearer " + gfinance)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amountCents\":100,\"voucherNote\":\"T5 payable payment\"}"));

        JsonNode payables = body(get("/api/finance/payables")
                .header("Authorization", "Bearer " + gfinance)
                .param("keyword", "AP-" + receiptId));
        assertThat(payables.get("total").asLong()).isEqualTo(1);
        assertThat(payables.get("items").get(0).get("receipt_no").asText()).isEqualTo(receiptNo);
        assertThat(payables.get("items").get(0).get("supplier_name").asText()).isNotBlank();
        assertThat(payables.get("items").get(0).get("status").asText()).isEqualTo("PARTIAL_PAID");
        assertThat(payables.get("summary").has("totalPayableCents")).isTrue();
        assertThat(payables.get("summary").has("totalPaidCents")).isTrue();
        assertThat(payables.get("summary").has("totalOutstandingCents")).isTrue();

        String payablesCsv = exportCsv(get("/api/finance/payables/export")
                .header("Authorization", "Bearer " + gfinance)
                .param("keyword", "AP-" + receiptId));
        assertThat(payablesCsv).startsWith("\uFEFF应付单号,归属门店,供应商");
        assertThat(payablesCsv).contains(receiptNo);

        JsonNode orders = body(get("/api/finance/payment-orders")
                .header("Authorization", "Bearer " + admin)
                .param("page", "1")
                .param("size", "10"));
        assertThat(orders.get("items").isArray()).isTrue();
        assertThat(orders.get("summary").has("totalAmountCents")).isTrue();
        assertThat(orders.get("summary").get("totalCount").asLong())
                .isEqualTo(orders.get("total").asLong());

        String ordersCsv = exportCsv(get("/api/finance/payment-orders/export")
                .header("Authorization", "Bearer " + admin));
        assertThat(ordersCsv).startsWith("\uFEFF支付单号,归属门店,业务类型");

        JsonNode txns = body(get("/api/finance/payment-txns")
                .header("Authorization", "Bearer " + admin)
                .param("page", "1")
                .param("size", "10"));
        assertThat(txns.get("items").isArray()).isTrue();
        assertThat(txns.get("summary").has("totalInCents")).isTrue();
        assertThat(txns.get("summary").has("totalOutCents")).isTrue();

        mockMvc.perform(get("/api/finance/payment-txns")
                        .header("Authorization", "Bearer " + admin)
                        .param("direction", "SIDEWAYS"))
                .andExpect(status().isBadRequest());

        String txnsCsv = exportCsv(get("/api/finance/payment-txns/export")
                .header("Authorization", "Bearer " + admin));
        assertThat(txnsCsv).startsWith("\uFEFF流水号,归属门店,方向");
    }

    @Test
    void refundInvoiceReconciliationAndPeriodQueriesAndExports() throws Exception {
        String cashier = login(1001, "cashier-a1");
        String gfinance = login(1001, "gfinance-a");

        long refundId = 990010001L;
        long invoiceId = 990010002L;
        long batchId = 990010003L;
        String refundNo = "RF-T5-" + System.nanoTime();
        String invoiceNo = "INV-T5-" + System.nanoTime();
        String batchNo = "RCB-T5-" + System.nanoTime();
        jdbcTemplate.update("""
                INSERT INTO fin_refund_order
                (id, tenant_id, store_id, refund_no, ar_id, orig_pay_order_id, refund_cents,
                 penalty_cents, reason, status, pay_channel, created_by, accounting_period,
                 biz_type, biz_id, created_at, updated_at)
                VALUES (?, 1001, 1101, ?, 9401, 0, 120000, 5000, 'T5 refund', 'APPROVED',
                        'BANK_TRANSFER', 3003, '2026-12', 'VEHICLE_SALES', 7101,
                        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, refundId, refundNo);
        jdbcTemplate.update("""
                INSERT INTO fin_invoice_record
                (id, tenant_id, store_id, biz_type, biz_id, invoice_type, invoice_no, buyer_name,
                 amount_cents, tax_cents, status, issued_at, accounting_period, created_at,
                 updated_at, invoice_direction, provider)
                VALUES (?, 1001, 1101, 'VEHICLE_SALES', 7101, 'VAT_NORMAL', ?, 'T5 Buyer',
                        100000, 13000, 'ISSUED', CURRENT_TIMESTAMP, '2026-12', CURRENT_TIMESTAMP,
                        CURRENT_TIMESTAMP, 'OUTPUT', 'DEMO')
                """, invoiceId, invoiceNo);
        jdbcTemplate.update("""
                INSERT INTO fin_reconciliation_batch
                (id, tenant_id, store_id, batch_no, pay_channel, bill_date, channel_count,
                 channel_amount_cents, local_count, local_amount_cents, diff_count, status,
                 created_by, created_at, updated_at)
                VALUES (?, 1001, 1101, ?, 'BANK_TRANSFER', DATE '2026-12-18', 0, 0, 0, 0, 0,
                        'MATCHED', 3003, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, batchId, batchNo);
        try {
            JsonNode refunds = body(get("/api/finance/refunds")
                    .header("Authorization", "Bearer " + gfinance)
                    .param("page", "1")
                    .param("size", "10")
                    .param("keyword", refundNo));
            assertThat(refunds.get("total").asLong()).isEqualTo(1);
            assertThat(refunds.get("summary").has("totalRefundCents")).isTrue();
            assertThat(refunds.get("summary").get("totalCount").asLong()).isEqualTo(1);
            assertThat(refunds.get("summary").get("totalRefundCents").asLong()).isEqualTo(120000);

            String refundsCsv = exportCsv(get("/api/finance/refunds/export")
                    .header("Authorization", "Bearer " + cashier)
                    .param("keyword", refundNo));
            assertThat(refundsCsv).startsWith("\uFEFF退款单号,归属门店,业务类型");
            assertThat(refundsCsv).contains(refundNo);

            JsonNode invoices = body(get("/api/finance/invoices")
                    .header("Authorization", "Bearer " + gfinance)
                    .param("direction", "OUTPUT")
                    .param("keyword", invoiceNo));
            assertThat(invoices.get("total").asLong()).isEqualTo(1);
            assertThat(invoices.get("summary").get("totalAmountCents").asLong()).isEqualTo(113000);
            assertThat(invoices.get("summary").get("totalTaxCents").asLong()).isEqualTo(13000);

            String invoicesCsv = exportCsv(get("/api/finance/invoices/export")
                    .header("Authorization", "Bearer " + gfinance)
                    .param("direction", "OUTPUT")
                    .param("keyword", invoiceNo));
            assertThat(invoicesCsv).startsWith("\uFEFF发票号,归属门店,方向");
            assertThat(invoicesCsv).contains(invoiceNo);

            JsonNode batches = body(get("/api/finance/reconciliation-batches")
                    .header("Authorization", "Bearer " + gfinance)
                    .param("page", "1")
                    .param("size", "10")
                    .param("month", "2026-12"));
            assertThat(batches.get("items").isArray()).isTrue();
            assertThat(batches.has("summary")).isFalse();

            String batchesCsv = exportCsv(get("/api/finance/reconciliation-batches/export")
                    .header("Authorization", "Bearer " + gfinance)
                    .param("month", "2026-12"));
            assertThat(batchesCsv).startsWith("\uFEFF批次号,归属门店,支付渠道");
            assertThat(batchesCsv).contains(batchNo);
        } finally {
            jdbcTemplate.update("DELETE FROM fin_refund_order WHERE id = ?", refundId);
            jdbcTemplate.update("DELETE FROM fin_invoice_record WHERE id = ?", invoiceId);
            jdbcTemplate.update("DELETE FROM fin_reconciliation_batch WHERE id = ?", batchId);
        }

        JsonNode periods = body(get("/api/finance/accounting-periods")
                .header("Authorization", "Bearer " + gfinance)
                .param("page", "1")
                .param("size", "10"));
        assertThat(periods.get("items").isArray()).isTrue();
        assertThat(periods.get("total").asLong()).isGreaterThanOrEqualTo(1);

        String periodsCsv = exportCsv(get("/api/finance/accounting-periods/export")
                .header("Authorization", "Bearer " + gfinance));
        assertThat(periodsCsv).startsWith("\uFEFF门店ID,账期,状态");
    }

    @Test
    void financeExportsRespectRoleAndTenantIsolation() throws Exception {
        String sales = login(1001, "sales-a1");
        String gfinance = login(1001, "gfinance-a");
        String otherTenant = login(1002, "sales-b1");

        mockMvc.perform(get("/api/finance/payment-orders")
                        .header("Authorization", "Bearer " + sales))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/finance/payment-orders/export")
                        .header("Authorization", "Bearer " + sales))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/finance/refunds/export")
                        .header("Authorization", "Bearer " + sales))
                .andExpect(status().isForbidden());

        JsonNode otherReceivables = body(get("/api/finance/receivables")
                .header("Authorization", "Bearer " + otherTenant));
        assertThat(otherReceivables.get("total").asLong()).isEqualTo(0);
        assertThat(otherReceivables.get("summary").get("totalReceivableCents").asLong()).isEqualTo(0);

        JsonNode allForGroup = body(get("/api/finance/receivables")
                .header("Authorization", "Bearer " + gfinance));
        assertThat(allForGroup.get("items").findValuesAsText("storeId")).doesNotContain("1201");
    }

    private String exportCsv(MockHttpServletRequestBuilder request) throws Exception {
        MvcResult started = mockMvc.perform(request).andExpect(request().asyncStarted()).andReturn();
        return new String(mockMvc.perform(asyncDispatch(started))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    private JsonNode body(MockHttpServletRequestBuilder request) throws Exception {
        String content = mockMvc.perform(request)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode envelope = objectMapper.readTree(content);
        assertThat(envelope.get("code").asInt()).isEqualTo(0);
        return envelope.get("data");
    }

    private String login(long tenantId, String username) throws Exception {
        JsonNode body = body(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"tenantId":%d,"username":"%s","password":"%s"}
                        """.formatted(tenantId, username, PASSWORD)));
        return body.get("token").asText();
    }
}
