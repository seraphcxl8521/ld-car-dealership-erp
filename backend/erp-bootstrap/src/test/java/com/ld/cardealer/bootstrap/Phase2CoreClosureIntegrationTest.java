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

import java.time.YearMonth;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class Phase2CoreClosureIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void vehiclePurchaseApprovalDamageIsolationAndTransferClosure() throws Exception {
        String keeper = login(1001, "parts-a1");
        String gm = login(1001, "gm-a1");
        String gfinance = login(1001, "gfinance-a");
        String sales = login(1001, "sales-a1");

        String vin = "VIN-P2-PO-" + System.nanoTime();
        JsonNode purchase = body(post("/api/purchases/orders")
                .header("Authorization", "Bearer " + keeper)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"supplierName":"领克主机厂","items":[
                          {"vin":"%s","vehicleSkuId":4001,"unitPriceCents":14500000}
                        ]}
                        """.formatted(vin)));
        long poId = purchase.get("order").get("id").asLong();
        assertThat(purchase.get("order").get("status").asText()).isEqualTo("DRAFT");

        JsonNode submitted = body(post("/api/purchases/orders/" + poId + "/submit")
                .header("Authorization", "Bearer " + keeper));
        assertThat(submitted.get("order").get("status").asText()).isEqualTo("PENDING_APPROVAL");
        long approvalId = jdbcTemplate.queryForObject("""
                SELECT id FROM apr_instance
                WHERE tenant_id = 1001 AND biz_type = 'VEH_PURCHASE' AND biz_id = ?
                """, Long.class, poId);
        body(post("/api/approvals/" + approvalId + "/approve")
                .header("Authorization", "Bearer " + gm)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"gm ok\"}"));
        body(post("/api/approvals/" + approvalId + "/approve")
                .header("Authorization", "Bearer " + gfinance)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"finance ok\"}"));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM veh_purchase_order WHERE id = ?", String.class, poId))
                .isEqualTo("APPROVED");

        JsonNode received = body(post("/api/purchases/orders/" + poId + "/receive")
                .header("Authorization", "Bearer " + keeper)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"items\":[{\"poItemId\":%d,\"damageStatus\":\"DAMAGED_LOCKED\"}]}"
                        .formatted(purchase.get("items").get(0).get("id").asLong())));
        assertThat(received.get("order").get("status").asText()).isEqualTo("COMPLETED");
        long vehicleId = jdbcTemplate.queryForObject(
                "SELECT id FROM veh_vehicle_unit WHERE tenant_id = 1001 AND vin = ?", Long.class, vin);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT damage_status FROM veh_vehicle_unit WHERE id = ?", String.class, vehicleId))
                .isEqualTo("DAMAGED_LOCKED");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM fin_payable WHERE tenant_id = 1001 AND biz_type = 'VEHICLE_PURCHASE' AND biz_id = ?",
                Integer.class, poId)).isEqualTo(1);

        mockMvc.perform(post("/api/sales-orders")
                        .header("Authorization", "Bearer " + sales)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId":6001,"vehicleId":%d,"salePriceCents":16000000}
                                """.formatted(vehicleId)))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/vehicle-operations/transfers")
                        .header("Authorization", "Bearer " + keeper)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"toStoreId":1102,"vehicleUnitIds":[%d]}
                                """.formatted(vehicleId)))
                .andExpect(status().isConflict());

        body(post("/api/vehicles/" + vehicleId + "/damage?status=REPAIRED")
                .header("Authorization", "Bearer " + keeper));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT damage_status FROM veh_vehicle_unit WHERE id = ?", String.class, vehicleId))
                .isEqualTo("REPAIRED");

        JsonNode transfer = body(post("/api/vehicle-operations/transfers")
                .header("Authorization", "Bearer " + keeper)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"toStoreId":1102,"vehicleUnitIds":[%d]}
                        """.formatted(vehicleId)));
        long transferId = transfer.get("order").get("id").asLong();
        body(post("/api/vehicle-operations/transfers/" + transferId + "/submit")
                .header("Authorization", "Bearer " + keeper));
        long transferApprovalId = jdbcTemplate.queryForObject("""
                SELECT id FROM apr_instance
                WHERE tenant_id = 1001 AND biz_type = 'VEH_TRANSFER' AND biz_id = ?
                """, Long.class, transferId);
        body(post("/api/approvals/" + transferApprovalId + "/approve")
                .header("Authorization", "Bearer " + gm)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"approve transfer\"}"));
        String keeperA2 = login(1001, "parts-a2");
        JsonNode shipped = body(post("/api/vehicle-operations/transfers/" + transferId + "/ship")
                .header("Authorization", "Bearer " + keeper));
        assertThat(shipped.get("order").get("status").asText()).isEqualTo("SHIPPED");
        JsonNode transferred = body(post("/api/vehicle-operations/transfers/" + transferId + "/receive")
                .header("Authorization", "Bearer " + keeperA2));
        assertThat(transferred.get("order").get("status").asText()).isEqualTo("RECEIVED");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT store_id FROM veh_vehicle_unit WHERE id = ?", Long.class, vehicleId))
                .isEqualTo(1102L);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM fin_receivable
                WHERE tenant_id = 1001 AND biz_type = 'TRANSFER' AND biz_id = ?
                """, Integer.class, transferId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM fin_payable
                WHERE tenant_id = 1001 AND biz_type = 'TRANSFER' AND biz_id = ?
                """, Integer.class, transferId)).isEqualTo(1);
    }

    @Test
    void vehicleBlindStocktakeHidesBookVinsThenReportsGainAndLoss() throws Exception {
        String keeper = login(1001, "parts-a1");
        JsonNode created = body(post("/api/vehicle-operations/stocktakes")
                .header("Authorization", "Bearer " + keeper));
        long stocktakeId = created.get("order").get("id").asLong();
        assertThat(created.get("order").get("status").asText()).isEqualTo("IN_PROGRESS");
        assertThat(created.get("order").has("bookCount")).isFalse();
        assertThat(created.get("items")).isEmpty();

        JsonNode counted = body(post("/api/vehicle-operations/stocktakes/" + stocktakeId + "/count")
                .header("Authorization", "Bearer " + keeper)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"countedVins":["VIN-LYNKCO-03-001","VIN-NOT-IN-BOOK-P2"]}
                        """));
        assertThat(counted.get("items")).allMatch(node -> !node.hasNonNull("bookPresent"));
        JsonNode completed = body(post("/api/vehicle-operations/stocktakes/" + stocktakeId + "/complete")
                .header("Authorization", "Bearer " + keeper));
        assertThat(completed.get("order").get("status").asText()).isEqualTo("COMPLETED");
        assertThat(completed.get("order").get("gainCount").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(completed.get("order").get("lossCount").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(completed.get("diffs").size()).isGreaterThanOrEqualTo(2);
    }

    @Test
    void preOrderDraftSigningAllocationAndRefundCancellationStayWithinModuleBoundary() throws Exception {
        String sales = login(1001, "sales-a1");
        String keeper = login(1001, "parts-a1");
        String gm = login(1001, "gm-a1");
        String cashier = login(1001, "cashier-a1");

        JsonNode draft = body(post("/api/sales-orders")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerId":6001,"vehicleSkuId":4001,"orderMode":"PRE_ORDER","draft":true,
                         "salePriceCents":16000000}
                        """));
        long orderId = draft.get("id").asLong();
        assertThat(draft.get("status").asText()).isEqualTo("DRAFT");
        assertThat(draft.get("orderMode").asText()).isEqualTo("PRE_ORDER");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT vehicle_unit_id FROM sal_order WHERE id = ?", Long.class, orderId)).isNull();

        JsonNode signed = body(post("/api/sales-orders/" + orderId + "/sign")
                .header("Authorization", "Bearer " + sales));
        assertThat(signed.get("status").asText()).isEqualTo("SIGNED");

        String vin = "VIN-P2-PRE-" + System.nanoTime();
        JsonNode inbound = body(post("/api/purchases/inbound")
                .header("Authorization", "Bearer " + keeper)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"vin":"%s","vehicleSkuId":4001,"purchasePriceCents":14500000}
                        """.formatted(vin)));
        long vehicleId = inbound.get("id").asLong();
        JsonNode allocated = body(post("/api/sales-orders/" + orderId + "/allocate-vehicle")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"vehicleId\":%d}".formatted(vehicleId)));
        assertThat(allocated.get("vin").asText()).isEqualTo(vin);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM veh_vehicle_unit WHERE id = ?", String.class, vehicleId))
                .isEqualTo("SALES_LOCKED");

        long arId = jdbcTemplate.queryForObject("""
                SELECT id FROM fin_receivable
                WHERE tenant_id = 1001 AND biz_type = 'VEHICLE_SALES' AND biz_id = ?
                """, Long.class, orderId);
        JsonNode pay = body(post("/api/finance/transfers")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"arId\":%d,\"amountCents\":16000000,\"voucherNote\":\"deposit\"}"
                        .formatted(arId)));
        body(post("/api/finance/payments/" + pay.get("id").asLong() + "/confirm")
                .header("Authorization", "Bearer " + cashier));

        JsonNode cancel = body(post("/api/sales-orders/" + orderId + "/cancel-request")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"penaltyCents\":2000000,\"reason\":\"customer cancellation\"}"));
        long refundApproval = cancel.get("instanceId").asLong();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM sal_order WHERE id = ?", String.class, orderId))
                .isEqualTo("REFUNDING");
        body(post("/api/approvals/" + refundApproval + "/approve")
                .header("Authorization", "Bearer " + gm)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"gm ok\"}"));
        body(post("/api/approvals/" + refundApproval + "/approve")
                .header("Authorization", "Bearer " + cashier)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"finance ok\"}"));
        JsonNode refundRow = body(get("/api/finance/refunds")
                .header("Authorization", "Bearer " + cashier));
        JsonNode refund = null;
        for (JsonNode item : refundRow.get("items")) {
            if (item.get("bizId").asLong() == orderId) {
                refund = item;
            }
        }
        assertThat(refund).isNotNull();
        assertThat(refund.get("refundCents").asLong()).isEqualTo(14000000L);
        assertThat(refund.get("penaltyCents").asLong()).isEqualTo(2000000L);
        body(post("/api/finance/refunds/" + refund.get("id").asLong() + "/disburse")
                .header("Authorization", "Bearer " + cashier)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"extRefundNo\":\"EXT-RF-P2\"}"));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM sal_order WHERE id = ?", String.class, orderId))
                .isEqualTo("CANCELLED");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM veh_vehicle_unit WHERE id = ?", String.class, vehicleId))
                .isEqualTo("IN_STOCK");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM fin_payment_txn
                WHERE tenant_id = 1001 AND direction = 'OUT' AND amount_cents = 14000000
                """, Integer.class)).isGreaterThanOrEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log WHERE action = 'SALES_ORDER_CANCELLED_AFTER_REFUND'
                  AND target_id = ?
                """, Integer.class, orderId)).isEqualTo(1);
    }

    @Test
    void aftersalesReversalCreatesUnifiedRefundOrder() throws Exception {
        String sa = login(1001, "sa-a1");
        String tech = login(1001, "tech-a1");
        String qc = login(1001, "qc-a1");
        String parts = login(1001, "parts-a1");
        String cashier = login(1001, "cashier-a1");
        String manager = login(1001, "aftmgr-a1");
        String gfinance = login(1001, "gfinance-a");

        String vin = "VIN-P2-REV-" + System.nanoTime();
        JsonNode reception = body(post("/api/aftersales/receptions")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"vin":"%s","plateNo":"浙A·P2REV","customerId":6001,
                         "mileageKm":10000,"fuelLevelPct":50,"customerComplaint":"phase2 reversal"}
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
                        "parts", List.of()))));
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
        JsonNode pay = body(post("/api/finance/transfers")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"arId\":%d,\"amountCents\":%d,\"voucherNote\":\"pay\"}".formatted(arId, amount)));
        body(post("/api/finance/payments/" + pay.get("id").asLong() + "/confirm")
                .header("Authorization", "Bearer " + cashier));

        JsonNode reversal = body(post("/api/aftersales/work-orders/" + woId + "/reversal")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"newDiscountCents\":10000,\"reason\":\"phase2 refund\"}"));
        long instanceId = reversal.get("approval").get("instanceId").asLong();
        body(post("/api/approvals/" + instanceId + "/approve")
                .header("Authorization", "Bearer " + manager)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"ok\"}"));
        body(post("/api/approvals/" + instanceId + "/approve")
                .header("Authorization", "Bearer " + gfinance)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"ok\"}"));
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM fin_refund_order
                WHERE tenant_id = 1001 AND biz_type = 'WORK_ORDER' AND biz_id = ?
                  AND refund_cents = 10000
                """, Integer.class, woId)).isEqualTo(1);
    }

    @Test
    void reconciliationBlocksCloseAndVoucherExportAuditsSensitiveRead() throws Exception {
        String cashier = login(1001, "cashier-a1");
        String admin = login(1001, "admin-a");
        String sales = login(1001, "sales-a1");
        String today = java.time.LocalDate.now().toString();
        String channel = "QA_CHANNEL_" + System.nanoTime();

        JsonNode batch = body(post("/api/finance/reconciliation-batches")
                .header("Authorization", "Bearer " + cashier)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"billDate":"%s","payChannel":"%s","channelBills":[
                          {"payOrderNo":"CHANNEL-ONLY-P2","extTradeNo":"EXT-P2","amountCents":12345}
                        ]}
                        """.formatted(today, channel)));
        long batchId = batch.get("batch").get("id").asLong();
        assertThat(batch.get("batch").get("status").asText()).isEqualTo("HAS_DIFF");
        JsonNode diff = null;
        for (JsonNode item : batch.get("diffs")) {
            if ("CHANNEL_ONLY".equals(item.get("diffType").asText())) {
                diff = item;
            }
        }
        assertThat(diff).isNotNull();
        assertThat(diff.get("diffType").asText()).isEqualTo("CHANNEL_ONLY");

        String month = YearMonth.now().toString();
        jdbcTemplate.update("""
                UPDATE fin_accounting_period SET status = 'OPEN', closed_by = NULL, closed_at = NULL,
                    reopen_approval_id = NULL, reopen_reason = NULL
                WHERE tenant_id = 1001 AND store_id = 1101 AND period_month = ?
                """, month);
        if (jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM fin_accounting_period WHERE tenant_id = 1001 AND store_id = 1101 AND period_month = ?",
                Integer.class, month) == 0) {
            jdbcTemplate.update("""
                    INSERT INTO fin_accounting_period (id, tenant_id, store_id, period_month, status, created_at)
                    VALUES (?, 1001, 1101, ?, 'OPEN', CURRENT_TIMESTAMP)
                    """, System.nanoTime(), month);
        }
        mockMvc.perform(post("/api/finance/accounting-periods/" + month + "/close")
                        .header("Authorization", "Bearer " + cashier))
                .andExpect(status().isConflict());

        body(post("/api/finance/reconciliation-diffs/" + diff.get("id").asLong() + "/resolve")
                .header("Authorization", "Bearer " + cashier)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"action\":\"SUPPLEMENT\",\"remark\":\"supplemented\"}"));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM fin_reconciliation_batch WHERE id = ?", String.class, batchId))
                .isEqualTo("RESOLVED");
        JsonNode closed = body(post("/api/finance/accounting-periods/" + month + "/close")
                .header("Authorization", "Bearer " + cashier));
        assertThat(closed.get("status").asText()).isEqualTo("CLOSED");
        body(post("/api/finance/accounting-periods/" + month + "/reopen")
                .header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"phase2 test restore\"}"));
        long reopenApproval = jdbcTemplate.queryForObject("""
                SELECT reopen_approval_id FROM fin_accounting_period
                WHERE tenant_id = 1001 AND store_id = 1101 AND period_month = ?
                """, Long.class, month);
        body(post("/api/approvals/" + reopenApproval + "/approve")
                .header("Authorization", "Bearer " + login(1001, "gfinance-a"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"restore\"}"));
        jdbcTemplate.update("""
                UPDATE fin_accounting_period SET status = 'OPEN', closed_by = NULL, closed_at = NULL,
                    reopen_approval_id = NULL, reopen_reason = NULL
                WHERE tenant_id = 1001 AND store_id = 1101 AND period_month = ?
                """, month);

        mockMvc.perform(get("/api/finance/exports/vouchers?period=" + month + "&template=KINGDEE")
                        .header("Authorization", "Bearer " + sales))
                .andExpect(status().isForbidden());
        MvcResult export = mockMvc.perform(get("/api/finance/exports/vouchers?period=" + month + "&template=KINGDEE")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(export.getResponse().getContentAsString()).contains("FDate,FVoucherGroupID");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log
                WHERE tenant_id = 1001 AND category = 'SENSITIVE_READ'
                  AND action = 'FINANCE_VOUCHER_EXPORTED'
                """, Integer.class)).isGreaterThanOrEqualTo(1);
        MvcResult yonyou = mockMvc.perform(get("/api/finance/exports/vouchers?period=" + month + "&template=YONYOU")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(yonyou.getResponse().getContentAsString()).contains("凭证类别,制单日期");
    }

    @Test
    void iamLastGroupAdminGuardAndCatalogGuardsAndStorePricing() throws Exception {
        String admin = login(1001, "admin-a");
        String sales = login(1001, "sales-a1");

        JsonNode users = body(get("/api/iam/users").header("Authorization", "Bearer " + admin));
        assertThat(users.size()).isGreaterThanOrEqualTo(3);
        mockMvc.perform(post("/api/iam/users/3001/status")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(get("/api/iam/users").header("Authorization", "Bearer " + sales))
                .andExpect(status().isForbidden());

        String techToken = login(1001, "tech-a1");
        body(post("/api/iam/users/3012/kick-out")
                .header("Authorization", "Bearer " + admin));
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + techToken))
                .andExpect(status().isUnauthorized());

        JsonNode brands = body(get("/api/iam/stores/1101/brands")
                .header("Authorization", "Bearer " + admin));
        assertThat(brands.get("brands").size()).isEqualTo(8);
        JsonNode savedBrands = body(put("/api/iam/stores/1101/brands")
                .header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"grants":[{"brandId":3505,"status":"ACTIVE"},{"brandId":3504,"status":"INACTIVE"}]}
                        """));
        assertThat(savedBrands.get("brands").size()).isEqualTo(8);
        body(put("/api/iam/stores/1101/brands")
                .header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"grants":[{"brandId":3505,"status":"ACTIVE"},{"brandId":3504,"status":"ACTIVE"}]}
                        """));

        JsonNode catalog = body(get("/api/master/catalog").header("Authorization", "Bearer " + admin));
        assertThat(catalog.get("vehicleSkus").size()).isGreaterThanOrEqualTo(5);
        mockMvc.perform(post("/api/master/vehicle-skus/4001/status")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"INACTIVE\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/master/part-skus/4301/status")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"INACTIVE\"}"))
                .andExpect(status().isConflict());

        JsonNode price = body(put("/api/master/store-sku-prices")
                .header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"storeId":1101,"skuType":"PART_SKU","skuId":4301,
                         "storeRetailPriceCents":7900,"status":"ACTIVE"}
                        """));
        long priceId = price.get("id").asLong();
        assertThat(price.get("storeRetailPriceCents").asLong()).isEqualTo(7900L);
        mockMvc.perform(put("/api/master/store-sku-prices")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"storeId":1101,"skuType":"PART_SKU","skuId":4301,
                                 "storeRetailPriceCents":100,"status":"ACTIVE"}
                                """))
                .andExpect(status().isBadRequest());
        body(delete("/api/master/store-sku-prices/" + priceId)
                .header("Authorization", "Bearer " + admin));
    }

    private String login(long tenantId, String username) throws Exception {
        JsonNode body = body(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"tenantId":%d,"username":"%s","password":"%s"}
                        """.formatted(tenantId, username, PASSWORD)));
        return body.get("token").asText();
    }

    private JsonNode body(MockHttpServletRequestBuilder builder) throws Exception {
        String json = mockMvc.perform(builder)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).get("data");
    }
}
