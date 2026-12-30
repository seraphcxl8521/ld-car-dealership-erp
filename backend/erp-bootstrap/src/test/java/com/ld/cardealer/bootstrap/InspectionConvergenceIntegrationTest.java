package com.ld.cardealer.bootstrap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.finance.application.ReconciliationService;
import com.ld.cardealer.vehicle.application.VehicleLockScheduler;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class InspectionConvergenceIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private VehicleLockScheduler vehicleLockScheduler;
    @Autowired
    private ReconciliationService reconciliationService;

    @Test
    void aftersalesAndWarehouseRolesOpenOperatingAnalyticsWithout403() throws Exception {
        String advisor = login(1001, "sa-a1");
        String warehouse = login(1001, "parts-a1");
        String aftersalesManager = login(1001, "aftmgr-a1");

        JsonNode advisorAftersales = body(get("/api/analytics/operating/aftersales")
                .header("Authorization", "Bearer " + advisor)
                .param("period", "2026-12"));
        assertThat(advisorAftersales.get("costVisible").asBoolean()).isFalse();
        assertThat(advisorAftersales.toString()).doesNotContain("fifoCostCents", "directMarginCents");

        JsonNode warehouseInventory = body(get("/api/analytics/operating/inventory")
                .header("Authorization", "Bearer " + warehouse)
                .param("period", "2026-12"));
        // WAREHOUSE_KEEPER may see part cost, but never vehicle purchase price / vehicle margin.
        assertThat(warehouseInventory.get("costVisible").asBoolean()).isFalse();
        assertThat(warehouseInventory.toString())
                .doesNotContain("purchasePriceCents", "INVENTORY_CAPITAL_CENTS");
        JsonNode warehouseAftersales = body(get("/api/analytics/operating/aftersales")
                .header("Authorization", "Bearer " + warehouse)
                .param("period", "2026-12"));
        assertThat(warehouseAftersales.get("costVisible").asBoolean()).isTrue();
        MvcResult warehouseInventoryCsv = mockMvc.perform(get("/api/analytics/export")
                        .header("Authorization", "Bearer " + warehouse)
                        .param("report", "OPERATING")
                        .param("drillType", "INVENTORY")
                        .param("period", "2026-12"))
                .andExpect(status().isOk()).andReturn();
        String warehouseInventoryText = new String(
                warehouseInventoryCsv.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(warehouseInventoryText).doesNotContain("purchasePriceCents");
        assertThat(warehouseInventoryText).contains("vehicleId,storeId,vin");

        mockMvc.perform(get("/api/analytics/operating/orders")
                        .header("Authorization", "Bearer " + advisor)
                        .param("period", "2026-12"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/analytics/operating/customers")
                        .header("Authorization", "Bearer " + advisor)
                        .param("period", "2026-12"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/analytics/operating/crm")
                        .header("Authorization", "Bearer " + advisor)
                        .param("period", "2026-12"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/analytics/operating/inventory")
                        .header("Authorization", "Bearer " + advisor)
                        .param("period", "2026-12"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/analytics/operating/orders")
                        .header("Authorization", "Bearer " + warehouse)
                        .param("period", "2026-12"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/analytics/operating/customers")
                        .header("Authorization", "Bearer " + warehouse)
                        .param("period", "2026-12"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/analytics/operating/crm")
                        .header("Authorization", "Bearer " + warehouse)
                        .param("period", "2026-12"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/analytics/operating/orders")
                        .header("Authorization", "Bearer " + aftersalesManager)
                        .param("period", "2026-12"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/analytics/operating/customers")
                        .header("Authorization", "Bearer " + aftersalesManager)
                        .param("period", "2026-12"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/analytics/operating/crm")
                        .header("Authorization", "Bearer " + aftersalesManager)
                        .param("period", "2026-12"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/analytics/operating/inventory")
                        .header("Authorization", "Bearer " + aftersalesManager)
                        .param("period", "2026-12"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/analytics/operating/aftersales")
                        .header("Authorization", "Bearer " + aftersalesManager)
                        .param("period", "2026-12"))
                .andExpect(status().isOk());
    }

    @Test
    void auditTargetTimelineFailsClosedAndRejectsOtherUsersOrdersForSelfScope() throws Exception {
        String gm = login(1001, "gm-a1");
        String admin = login(1001, "admin-a");

        mockMvc.perform(get("/api/audit-logs/target")
                        .header("Authorization", "Bearer " + gm)
                        .param("targetType", "UNKNOWN_TARGET")
                        .param("targetId", "7101"))
                .andExpect(status().isBadRequest());

        // sales-a1 (SELF) has audit view enabled for its own timeline, but cannot read another owner's order.
        jdbcTemplate.update("""
                INSERT INTO sys_permission (id, tenant_id, perm_code, perm_name, created_at, updated_at)
                SELECT ?, 1001, 'audit:log:view', '查看操作审计日志', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
                FROM DUAL WHERE NOT EXISTS (
                    SELECT 1 FROM sys_permission WHERE tenant_id = 1001 AND perm_code = 'audit:log:view'
                )
                """, 991801L);
        String sales = login(1001, "sales-a1");
        mockMvc.perform(get("/api/audit-logs/target")
                        .header("Authorization", "Bearer " + sales)
                        .param("targetType", "SALES_ORDER")
                        .param("targetId", "7101"))
                .andExpect(status().isOk());

        jdbcTemplate.update("""
                INSERT INTO sal_order
                (id, tenant_id, store_id, order_no, customer_id, sales_consultant_id, vehicle_unit_id, vin,
                 vehicle_sale_price_cents, paid_amount_cents, status, order_mode, payment_method,
                 created_at, updated_at)
                VALUES (?, 1001, 1101, ?, 6001, 3005, NULL, NULL, 1000000, 0, 'SIGNED', 'SPOT', 'FULL',
                        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, 991901L, "SO-AUDIT-OTHER-" + System.nanoTime());
        try {
            mockMvc.perform(get("/api/audit-logs/target")
                            .header("Authorization", "Bearer " + sales)
                            .param("targetType", "SALES_ORDER")
                            .param("targetId", "991901"))
                    .andExpect(status().isForbidden());
        } finally {
            jdbcTemplate.update("DELETE FROM sal_order WHERE id = 991901");
        }

        // GM in store 1101 cannot access an instance from another store.
        mockMvc.perform(get("/api/audit-logs/target")
                        .header("Authorization", "Bearer " + gm)
                        .param("targetType", "SALES_ORDER")
                        .param("targetId", "7101")
                        .param("storeId", "1102"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/audit-logs/target")
                        .header("Authorization", "Bearer " + admin)
                        .param("targetType", "SALES_ORDER")
                        .param("targetId", "7101"))
                .andExpect(status().isOk());
    }

    @Test
    void expiredVehicleLockClearsSalesOrderVehicleAndVin() throws Exception {
        String sales = login(1001, "sales-a1");
        long orderId = 991902L;
        long vehicleId = 991903L;
        jdbcTemplate.update("""
                INSERT INTO veh_vehicle_unit
                (id, tenant_id, store_id, vin, vehicle_sku_id, purchase_price_cents, cert_status, status,
                 damage_status, pdi_status, locked_biz_type, locked_biz_id, lock_expire_at, inbound_at,
                 version, created_at, updated_at)
                VALUES (?, 1001, 1101, ?, 4001, 14500000, 'IN_STORE', 'SALES_LOCKED', 'NONE', 'PENDING',
                        'SALES_ORDER', ?, ?, CURRENT_TIMESTAMP, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, vehicleId, "VIN-EXPIRED-" + System.nanoTime(), orderId, LocalDateTime.now().minusMinutes(5));
        jdbcTemplate.update("""
                INSERT INTO sal_order
                (id, tenant_id, store_id, order_no, customer_id, sales_consultant_id, vehicle_unit_id, vin,
                 vehicle_sale_price_cents, paid_amount_cents, status, order_mode, payment_method,
                 created_at, updated_at)
                VALUES (?, 1001, 1101, ?, 6001, 3002, ?, 'VIN-EXPIRED', 16000000, 0, 'SIGNED', 'SPOT', 'FULL',
                        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, orderId, "SO-EXPIRED-" + System.nanoTime(), vehicleId);
        try {
            vehicleLockScheduler.releaseExpiredLocks();
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT status FROM veh_vehicle_unit WHERE id = ?", String.class, vehicleId))
                    .isEqualTo("IN_STOCK");
            Map<String, Object> order = jdbcTemplate.queryForMap(
                    "SELECT vehicle_unit_id, vin FROM sal_order WHERE id = ?", orderId);
            assertThat(order.get("vehicle_unit_id")).isNull();
            assertThat(order.get("vin")).isNull();
        } finally {
            jdbcTemplate.update("DELETE FROM veh_vehicle_txn WHERE vehicle_unit_id = ?", vehicleId);
            jdbcTemplate.update("DELETE FROM sal_order WHERE id = ?", orderId);
            jdbcTemplate.update("DELETE FROM veh_vehicle_unit WHERE id = ?", vehicleId);
        }
    }

    @Test
    void priceChangeRecalculatesReceivableAndRejectsOverpaid() throws Exception {
        String admin = login(1001, "admin-a");
        String cashier = login(1001, "cashier-a1");
        long orderId = 991904L;
        long arId = 991905L;
        jdbcTemplate.update("""
                INSERT INTO sal_order
                (id, tenant_id, store_id, order_no, customer_id, sales_consultant_id, vehicle_unit_id, vin,
                 vehicle_sale_price_cents, paid_amount_cents, status, order_mode, payment_method,
                 created_at, updated_at)
                VALUES (?, 1001, 1101, ?, 6001, 3002, NULL, NULL, 16000000, 0, 'SIGNED', 'SPOT', 'FULL',
                        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, orderId, "SO-PRICE-" + System.nanoTime());
        jdbcTemplate.update("""
                INSERT INTO fin_receivable
                (id, tenant_id, store_id, ar_no, biz_type, biz_id, payer_name, fee_category,
                 receivable_cents, received_cents, status, created_at, updated_at)
                VALUES (?, 1001, 1101, ?, 'VEHICLE_SALES', ?, '周先生', 'BALANCE',
                        16000000, 0, 'UNPAID', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, arId, "AR-PRICE-" + orderId, orderId);
        try {
            JsonNode changed = body(put("/api/sales-orders/" + orderId + "/price")
                    .header("Authorization", "Bearer " + admin)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"newSalePriceCents\":15000000,\"reason\":\"convergence test\"}"));
            assertThat(changed.get("vehicleSalePriceCents").asLong()).isEqualTo(15000000L);
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT receivable_cents FROM fin_receivable WHERE id = ?", Long.class, arId))
                    .isEqualTo(15000000L);

            JsonNode transfer = body(post("/api/finance/transfers")
                    .header("Authorization", "Bearer " + admin)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"arId\":%d,\"amountCents\":15000000,\"voucherNote\":\"paid\"}".formatted(arId)));
            body(post("/api/finance/payments/" + transfer.get("id").asLong() + "/confirm")
                    .header("Authorization", "Bearer " + cashier));
            mockMvc.perform(put("/api/sales-orders/" + orderId + "/price")
                            .header("Authorization", "Bearer " + admin)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"newSalePriceCents\":14000000,\"reason\":\"overpaid\"}"))
                    .andExpect(status().isConflict());
        } finally {
            jdbcTemplate.update("DELETE FROM fin_payment_txn WHERE ar_id = ?", arId);
            jdbcTemplate.update("DELETE FROM fin_payment_order WHERE ar_id = ?", arId);
            jdbcTemplate.update("DELETE FROM fin_receivable WHERE id = ?", arId);
            jdbcTemplate.update("DELETE FROM sal_order WHERE id = ?", orderId);
        }
    }

    @Test
    void reconciliationSupplementCreatesConfirmedPaymentAndUsesBillDateForPeriodLock() throws Exception {
        String cashier = login(1001, "cashier-a1");
        LocalDate billDate = LocalDate.now().minusDays(1);
        String channel = "CONV_CHANNEL_" + System.nanoTime();
        String payOrderNo = "SUP-" + System.nanoTime();
        JsonNode batch = body(post("/api/finance/reconciliation-batches")
                .header("Authorization", "Bearer " + cashier)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"billDate":"%s","payChannel":"%s","channelBills":[
                          {"payOrderNo":"%s","extTradeNo":"EXT-CONV","amountCents":12345}
                        ]}
                        """.formatted(billDate, channel, payOrderNo)));
        long batchId = batch.get("batch").get("id").asLong();
        JsonNode diff = batch.get("diffs").get(0);
        long diffId = diff.get("id").asLong();
        try {
            body(post("/api/finance/reconciliation-diffs/" + diffId + "/resolve")
                    .header("Authorization", "Bearer " + cashier)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"action\":\"SUPPLEMENT\",\"remark\":\"real supplement\"}"));
            Map<String, Object> pay = jdbcTemplate.queryForMap("""
                    SELECT status, amount_cents FROM fin_payment_order
                    WHERE tenant_id = 1001 AND pay_order_no = ?
                    """, payOrderNo);
            assertThat(pay.get("status")).isIn("SUCCESS", "CONFIRMED");
            assertThat(((Number) pay.get("amount_cents")).longValue()).isEqualTo(12345L);
            assertThat(jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM fin_payment_txn
                    WHERE tenant_id = 1001 AND pay_order_id IN (
                        SELECT id FROM fin_payment_order WHERE tenant_id = 1001 AND pay_order_no = ?
                    ) AND direction = 'IN' AND amount_cents = 12345
                    """, Integer.class, payOrderNo)).isEqualTo(1);
            mockMvc.perform(post("/api/finance/reconciliation-diffs/" + diffId + "/resolve")
                            .header("Authorization", "Bearer " + cashier)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"action\":\"SUPPLEMENT\",\"remark\":\"duplicate\"}"))
                    .andExpect(status().isConflict());

            // bill_date belongs to the previous month, so that month's close is blocked even if diff.created_at is this month.
            YearMonth billMonth = YearMonth.from(billDate);
            jdbcTemplate.update("""
                    UPDATE fin_accounting_period SET status = 'OPEN', closed_by = NULL, closed_at = NULL,
                        reopen_approval_id = NULL, reopen_reason = NULL
                    WHERE tenant_id = 1001 AND store_id = 1101 AND period_month = ?
                    """, billMonth.toString());
            if (jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM fin_accounting_period
                    WHERE tenant_id = 1001 AND store_id = 1101 AND period_month = ?
                    """, Integer.class, billMonth.toString()) == 0) {
                jdbcTemplate.update("""
                        INSERT INTO fin_accounting_period (id, tenant_id, store_id, period_month, status, created_at)
                        VALUES (?, 1001, 1101, ?, 'OPEN', CURRENT_TIMESTAMP)
                        """, System.nanoTime(), billMonth.toString());
            }
            jdbcTemplate.update("UPDATE fin_reconciliation_diff SET handle_status = 'OPEN' WHERE id = ?", diffId);
            mockMvc.perform(post("/api/finance/accounting-periods/" + billMonth + "/close")
                            .header("Authorization", "Bearer " + cashier))
                    .andExpect(status().isConflict());

            // Closed period must also reject SUPPLEMENT before any payment/ledger write.
            String closedChannel = "CONV_CLOSED_" + System.nanoTime();
            String closedPayOrderNo = "SUP-CLOSED-" + System.nanoTime();
            JsonNode closedBatch = body(post("/api/finance/reconciliation-batches")
                    .header("Authorization", "Bearer " + cashier)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"billDate":"%s","payChannel":"%s","channelBills":[
                              {"payOrderNo":"%s","extTradeNo":"EXT-CLOSED","amountCents":23456}
                            ]}
                            """.formatted(LocalDate.now(), closedChannel, closedPayOrderNo)));
            long closedBatchId = closedBatch.get("batch").get("id").asLong();
            long closedDiffId = closedBatch.get("diffs").get(0).get("id").asLong();
            YearMonth currentMonth = YearMonth.now();
            jdbcTemplate.update("""
                    UPDATE fin_accounting_period SET status = 'CLOSED', closed_by = 3001, closed_at = CURRENT_TIMESTAMP
                    WHERE tenant_id = 1001 AND store_id = 1101 AND period_month = ?
                    """, currentMonth.toString());
            try {
                mockMvc.perform(post("/api/finance/reconciliation-diffs/" + closedDiffId + "/resolve")
                                .header("Authorization", "Bearer " + cashier)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"action\":\"SUPPLEMENT\",\"remark\":\"closed period\"}"))
                        .andExpect(status().isConflict());
                assertThat(jdbcTemplate.queryForObject("""
                        SELECT COUNT(*) FROM fin_payment_order
                        WHERE tenant_id = 1001 AND pay_order_no = ?
                        """, Integer.class, closedPayOrderNo)).isZero();
                assertThat(jdbcTemplate.queryForObject(
                        "SELECT handle_status FROM fin_reconciliation_diff WHERE id = ?",
                        String.class, closedDiffId)).isEqualTo("OPEN");
            } finally {
                jdbcTemplate.update("""
                        UPDATE fin_accounting_period SET status = 'OPEN', closed_by = NULL, closed_at = NULL
                        WHERE tenant_id = 1001 AND store_id = 1101 AND period_month = ?
                        """, currentMonth.toString());
                jdbcTemplate.update("DELETE FROM fin_reconciliation_diff WHERE batch_id = ?", closedBatchId);
                jdbcTemplate.update("DELETE FROM fin_reconciliation_batch WHERE id = ?", closedBatchId);
            }
        } finally {
            jdbcTemplate.update("DELETE FROM fin_payment_txn WHERE ar_id IN (SELECT id FROM fin_receivable WHERE biz_type = 'RECONCILIATION_SUPPLEMENT' AND biz_id = ?)", diffId);
            jdbcTemplate.update("DELETE FROM fin_payment_order WHERE pay_order_no = ?", payOrderNo);
            jdbcTemplate.update("DELETE FROM fin_receivable WHERE biz_type = 'RECONCILIATION_SUPPLEMENT' AND biz_id = ?", diffId);
            jdbcTemplate.update("DELETE FROM fin_reconciliation_diff WHERE batch_id = ?", batchId);
            jdbcTemplate.update("DELETE FROM fin_reconciliation_batch WHERE id = ?", batchId);
        }
    }

    @Test
    void closedPeriodBlocksPartsIssueAndStocktakeAdjustment() throws Exception {
        String parts = login(1001, "parts-a1");
        String manager = login(1001, "aftmgr-a1");
        YearMonth month = YearMonth.now();
        long woId = 7001L;
        String originalWoStatus = jdbcTemplate.queryForObject(
                "SELECT status FROM aft_work_order WHERE id = ?", String.class, woId);
        Long stocktakeId = null;
        jdbcTemplate.update("""
                UPDATE fin_accounting_period SET status = 'CLOSED', closed_by = 3001, closed_at = CURRENT_TIMESTAMP
                WHERE tenant_id = 1001 AND store_id = 1101 AND period_month = ?
                """, month.toString());
        if (jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM fin_accounting_period
                WHERE tenant_id = 1001 AND store_id = 1101 AND period_month = ?
                """, Integer.class, month.toString()) == 0) {
            jdbcTemplate.update("""
                    INSERT INTO fin_accounting_period
                    (id, tenant_id, store_id, period_month, status, closed_by, closed_at, created_at)
                    VALUES (?, 1001, 1101, ?, 'CLOSED', 3001, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                    """, System.nanoTime(), month.toString());
        }
        try {
            jdbcTemplate.update("UPDATE aft_work_order SET status = 'IN_REPAIR' WHERE id = ?", woId);
            long partLineId = jdbcTemplate.queryForObject(
                    "SELECT id FROM aft_work_order_part WHERE wo_id = ? LIMIT 1", Long.class, woId);
            mockMvc.perform(post("/api/aftersales/work-orders/" + woId + "/issue")
                            .header("Authorization", "Bearer " + parts)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("[{\"partLineId\":%d,\"qty\":1}]".formatted(partLineId)))
                    .andExpect(status().isConflict());
            mockMvc.perform(post("/api/aftersales/work-orders/" + woId + "/return")
                            .header("Authorization", "Bearer " + parts)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("[{\"partLineId\":%d,\"qty\":1}]".formatted(partLineId)))
                    .andExpect(status().isConflict());
            mockMvc.perform(post("/api/aftersales/stocktakes")
                            .header("Authorization", "Bearer " + parts)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"warehouseId\":5501,\"scopeType\":\"FULL\",\"blind\":true}"))
                    .andExpect(status().isOk());
            stocktakeId = jdbcTemplate.queryForObject("""
                    SELECT id FROM aft_part_stocktake_order WHERE tenant_id = 1001 AND warehouse_id = 5501
                    ORDER BY created_at DESC, id DESC LIMIT 1
                    """, Long.class);
            long itemId = jdbcTemplate.queryForObject("""
                    SELECT id FROM aft_part_stocktake_item WHERE stocktake_id = ? ORDER BY id LIMIT 1
                    """, Long.class, stocktakeId);
            List<Map<String, Object>> stocktakeItems = jdbcTemplate.queryForList("""
                    SELECT id, book_qty FROM aft_part_stocktake_item
                    WHERE stocktake_id = ? ORDER BY id
                    """, stocktakeId);
            StringBuilder countBody = new StringBuilder("{\"items\":[");
            for (int i = 0; i < stocktakeItems.size(); i++) {
                if (i > 0) {
                    countBody.append(',');
                }
                int bookQty = ((Number) stocktakeItems.get(i).get("book_qty")).intValue();
                int countedQty = i == 0 ? Math.max(0, bookQty - 1) : bookQty;
                countBody.append("{\"itemId\":")
                        .append(((Number) stocktakeItems.get(i).get("id")).longValue())
                        .append(",\"countedQty\":")
                        .append(countedQty)
                        .append(",\"remark\":\"closed period\"}");
            }
            countBody.append("]}");
            body(post("/api/aftersales/stocktakes/" + stocktakeId + "/count")
                    .header("Authorization", "Bearer " + parts)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(countBody.toString()));
            mockMvc.perform(post("/api/aftersales/stocktakes/" + stocktakeId + "/submit")
                            .header("Authorization", "Bearer " + parts))
                    .andExpect(status().isOk());
            Long instanceId = jdbcTemplate.queryForObject("""
                    SELECT approval_instance_id FROM aft_part_stocktake_order WHERE id = ?
                    """, Long.class, stocktakeId);
            mockMvc.perform(post("/api/approvals/" + instanceId + "/approve")
                            .header("Authorization", "Bearer " + manager)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"comment\":\"should be blocked by closed period\"}"))
                    .andExpect(status().isConflict());
        } finally {
            if (stocktakeId != null) {
                jdbcTemplate.update("""
                        DELETE FROM apr_task WHERE instance_id IN (
                            SELECT approval_instance_id FROM aft_part_stocktake_order
                            WHERE id = ? AND approval_instance_id IS NOT NULL
                        )
                        """, stocktakeId);
                jdbcTemplate.update("""
                        DELETE FROM apr_instance WHERE id IN (
                            SELECT approval_instance_id FROM aft_part_stocktake_order
                            WHERE id = ? AND approval_instance_id IS NOT NULL
                        )
                        """, stocktakeId);
                jdbcTemplate.update("DELETE FROM aft_part_stocktake_item WHERE stocktake_id = ?", stocktakeId);
                jdbcTemplate.update("DELETE FROM aft_part_stocktake_order WHERE id = ?", stocktakeId);
            }
            jdbcTemplate.update("UPDATE aft_work_order SET status = ? WHERE id = ?", originalWoStatus, woId);
            jdbcTemplate.update("""
                    UPDATE fin_accounting_period SET status = 'OPEN', closed_by = NULL, closed_at = NULL
                    WHERE tenant_id = 1001 AND store_id = 1101 AND period_month = ?
                    """, month.toString());
            jdbcTemplate.update("UPDATE aft_part_stock SET is_frozen = FALSE WHERE tenant_id = 1001 AND store_id = 1101 AND warehouse_id = 5501");
        }
    }

    @Test
    void voucherExportUsesAccountingPeriodAndBom() throws Exception {
        String admin = login(1001, "admin-a");
        YearMonth month = YearMonth.now();
        long txnId = 991906L;
        jdbcTemplate.update("""
                INSERT INTO fin_payment_order
                (id, tenant_id, store_id, pay_order_no, biz_type, biz_id, pay_channel, amount_cents,
                 status, confirmed_by, confirmed_at, created_at, updated_at)
                VALUES (?, 1001, 1101, ?, 'VOUCHER_TEST', 1, 'BANK_TRANSFER', 10000, 'SUCCESS',
                        3001, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, txnId, "PAY-VOUCHER-" + txnId);
        jdbcTemplate.update("""
                INSERT INTO fin_payment_txn
                (id, tenant_id, store_id, txn_no, direction, pay_channel, pay_order_id, amount_cents,
                 operator_id, occurred_at, accounting_period, created_at, updated_at)
                VALUES (?, 1001, 1101, ?, 'IN', 'BANK_TRANSFER', ?, 10000, 3001,
                        TIMESTAMP '2020-01-15 10:00:00', ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, txnId + 1, "TXN-VOUCHER-" + txnId, txnId, month.toString());
        try {
            MvcResult result = mockMvc.perform(get("/api/finance/exports/vouchers")
                            .header("Authorization", "Bearer " + admin)
                            .param("period", month.toString())
                            .param("template", "KINGDEE"))
                    .andExpect(status().isOk()).andReturn();
            byte[] bytes = result.getResponse().getContentAsByteArray();
            assertThat((bytes[0] & 0xFF)).isEqualTo(0xEF);
            assertThat((bytes[1] & 0xFF)).isEqualTo(0xBB);
            assertThat((bytes[2] & 0xFF)).isEqualTo(0xBF);
            String text = new String(bytes, StandardCharsets.UTF_8);
            assertThat(text).contains("TXN-VOUCHER-" + txnId);
        } finally {
            jdbcTemplate.update("DELETE FROM fin_payment_txn WHERE id = ?", txnId + 1);
            jdbcTemplate.update("DELETE FROM fin_payment_order WHERE id = ?", txnId);
        }
    }

    @Test
    void hrAttendanceSyncSkipsLockedStoreAndContinuesOtherStores() throws Exception {
        String hradmin = login(1001, "hradmin-a");
        String storehr = login(1001, "storehr-a1");
        YearMonth month = YearMonth.now();
        body(post("/api/hr/attendance/locks")
                .header("Authorization", "Bearer " + storehr)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"storeId\":1101,\"yearMonth\":\"%s\"}".formatted(month)));
        try {
            JsonNode log = body(post("/api/hr/sync/attendance")
                    .header("Authorization", "Bearer " + hradmin)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"storeId":0,"startDate":"%s-01","endDate":"%s-02"}
                            """.formatted(month, month)));
            assertThat(log.get("status").asText()).isNotEqualTo("FAILED");
            assertThat(log.get("skippedAdjustedCount").asInt()).isGreaterThanOrEqualTo(0);
        } finally {
            body(post("/api/hr/attendance/locks/unlock")
                    .header("Authorization", "Bearer " + login(1001, "gm-a1"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"storeId\":1101,\"yearMonth\":\"%s\",\"reason\":\"restore after test\"}"
                            .formatted(month)));
        }
    }

    @Test
    void regionScopeCanUseAllStoresAndApproveAcrossStoresWhileMultiStoreRolesSurvive() throws Exception {
        String admin = login(1001, "admin-a");
        long regionRoleId = 990001L;
        long regionUserId = 990002L;
        jdbcTemplate.update("""
                INSERT INTO sys_role (id, tenant_id, role_code, role_name, data_scope, created_at, updated_at)
                VALUES (?, 1001, 'REGION_MANAGER', '大区经理', 'REGION', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, regionRoleId);
        jdbcTemplate.update("""
                INSERT INTO sys_user
                (id, tenant_id, username, password_hash, real_name, primary_store_id, status, created_at, updated_at)
                SELECT ?, 1001, ?, password_hash, '大区经理测试', 1101, 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
                FROM sys_user WHERE tenant_id = 1001 AND id = 3001
                """, regionUserId, "region-a-" + System.nanoTime());
        jdbcTemplate.update("""
                INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, scope_store_id, created_at, updated_at)
                VALUES (?, 1001, ?, ?, 1101, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
                       (?, 1001, ?, ?, 1102, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, regionUserId + 1, regionUserId, regionRoleId,
                regionUserId + 2, regionUserId, regionRoleId);
        String username = jdbcTemplate.queryForObject(
                "SELECT username FROM sys_user WHERE id = ?", String.class, regionUserId);
        String regionToken = login(1001, username);
        try {
            JsonNode all = body(get("/api/vehicles")
                    .header("Authorization", "Bearer " + regionToken)
                    .header("X-Store-Id", "ALL"));
            assertThat(all.size()).isGreaterThan(0);

            // Create an approval in store 1102 and confirm REGION can see it in todo and approve it.
            jdbcTemplate.update("""
                    INSERT INTO apr_instance
                    (id, tenant_id, store_id, biz_type, biz_id, biz_no, rule_id, applicant_id,
                     title, summary_json, current_step, total_steps, status, created_at, updated_at)
                    VALUES (?, 1001, 1102, 'REGION_TEST', 1, 'REGION-1', 8001, 3002,
                            '大区跨店待办', '{}', 0, 1, 'PENDING', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                    """, 991910L);
            jdbcTemplate.update("""
                    INSERT INTO apr_task
                    (id, tenant_id, store_id, instance_id, step_no, assignee_role_id, assignee_user_id,
                     action, created_at, updated_at)
                    VALUES (?, 1001, 1102, ?, 1, ?, NULL, 'PENDING', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                    """, 991911L, 991910L, regionRoleId);
            JsonNode todo = body(get("/api/approvals/todo?page=1&size=50")
                    .header("Authorization", "Bearer " + regionToken));
            assertThat(todo.get("items").findValuesAsText("bizNo")).contains("REGION-1");
            body(get("/api/approvals/991910")
                    .header("Authorization", "Bearer " + regionToken));
            body(post("/api/approvals/991910/approve")
                    .header("Authorization", "Bearer " + regionToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"comment\":\"region ok\"}"));
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT status FROM apr_instance WHERE id = 991910", String.class)).isEqualTo("APPROVED");

            jdbcTemplate.update("""
                    INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, scope_store_id, created_at, updated_at)
                    VALUES (?, 1001, ?, ?, 1101, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                    """, regionUserId + 3, regionUserId, 2002L);

            // Multi-store assignment only replaces bindings for the requested scope store.
            body(put("/api/iam/users/" + regionUserId + "/roles")
                    .header("Authorization", "Bearer " + admin)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"roleIds\":[2016],\"scopeStoreId\":1101}"));
            List<Map<String, Object>> after = jdbcTemplate.queryForList("""
                    SELECT scope_store_id FROM sys_user_role
                    WHERE tenant_id = 1001 AND user_id = ? ORDER BY scope_store_id
                    """, regionUserId);
            assertThat(after).extracting(row -> ((Number) row.get("scope_store_id")).longValue())
                    .contains(1101L, 1102L);
        } finally {
            jdbcTemplate.update("DELETE FROM apr_task WHERE instance_id = 991910");
            jdbcTemplate.update("DELETE FROM apr_instance WHERE id = 991910");
            jdbcTemplate.update("DELETE FROM sys_user_role WHERE user_id = ?", regionUserId);
            jdbcTemplate.update("DELETE FROM sys_user WHERE id = ?", regionUserId);
            jdbcTemplate.update("DELETE FROM sys_role WHERE id = ?", regionRoleId);
            jdbcTemplate.update("UPDATE sys_user_role SET role_id = 2005 WHERE tenant_id = 1001 AND user_id = 3005 AND scope_store_id = 1101");
        }
    }

    @Test
    void regionAllStoresHeaderNeverEscalatesToUnauthorizedStores() throws Exception {
        long regionRoleId = 990011L;
        long regionUserId = 990012L;
        String suffix = String.valueOf(System.nanoTime());
        jdbcTemplate.update("""
                INSERT INTO sys_role (id, tenant_id, role_code, role_name, data_scope, created_at, updated_at)
                VALUES (?, 1001, 'REGION_MANAGER', '大区经理', 'REGION', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, regionRoleId);
        jdbcTemplate.update("""
                INSERT INTO sys_user
                (id, tenant_id, username, password_hash, real_name, primary_store_id, status, created_at, updated_at)
                SELECT ?, 1001, ?, password_hash, '单店大区经理', 1101, 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
                FROM sys_user WHERE tenant_id = 1001 AND id = 3001
                """, regionUserId, "region-limited-" + suffix);
        jdbcTemplate.update("""
                INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, scope_store_id, created_at, updated_at)
                VALUES (?, 1001, ?, ?, 1101, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, regionUserId + 1, regionUserId, regionRoleId);
        jdbcTemplate.update("""
                INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, scope_store_id, created_at, updated_at)
                VALUES (?, 1001, ?, 2003, 1101, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, regionUserId + 8, regionUserId);
        jdbcTemplate.update("""
                INSERT INTO fin_accounting_period (id, tenant_id, store_id, period_month, status, created_at, updated_at)
                SELECT ?, 1001, 1102, ?, 'OPEN', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
                FROM DUAL WHERE NOT EXISTS (
                    SELECT 1 FROM fin_accounting_period
                    WHERE tenant_id = 1001 AND store_id = 1102 AND period_month = ?
                )
                """, regionUserId + 2, YearMonth.now().toString(), YearMonth.now().toString());
        jdbcTemplate.update("""
                INSERT INTO fin_payment_order
                (id, tenant_id, store_id, pay_order_no, biz_type, biz_id, pay_channel, amount_cents,
                 status, confirmed_by, confirmed_at, created_at, updated_at)
                VALUES (?, 1001, 1102, ?, 'REGION_LEAK_TEST', 1, 'BANK_TRANSFER', 7777,
                        'SUCCESS', 3001, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, regionUserId + 3, "PAY-REGION-1102-" + suffix);
        jdbcTemplate.update("""
                INSERT INTO fin_payment_txn
                (id, tenant_id, store_id, txn_no, direction, pay_channel, pay_order_id, amount_cents,
                 operator_id, occurred_at, accounting_period, created_at, updated_at)
                VALUES (?, 1001, 1102, ?, 'IN', 'BANK_TRANSFER', ?, 7777, 3001,
                        CURRENT_TIMESTAMP, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, regionUserId + 4, "TXN-REGION-1102-" + suffix, regionUserId + 3,
                YearMonth.now().toString());
        jdbcTemplate.update("""
                INSERT INTO fin_payment_txn
                (id, tenant_id, store_id, txn_no, direction, pay_channel, pay_order_id, amount_cents,
                 operator_id, occurred_at, accounting_period, created_at, updated_at)
                VALUES (?, 1001, 1101, ?, 'IN', 'BANK_TRANSFER', ?, 8888, 3001,
                        CURRENT_TIMESTAMP, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, regionUserId + 9, "TXN-REGION-1101-" + suffix, regionUserId + 3,
                YearMonth.now().toString());
        jdbcTemplate.update("""
                INSERT INTO sys_audit_log
                (id, tenant_id, store_id, category, risk_level, operator_id, operator_name,
                 action, target_type, target_id, biz_no, summary, result, actor_type,
                 client_ip, trace_id, created_at, updated_at)
                VALUES (?, 1001, 1102, 'WRITE', 'NORMAL', 3001, '王集团', 'REGION_AUDIT_TEST',
                        'REGION_AUDIT', 1, ?, 'store 1102 audit', 'SUCCESS', 'HUMAN',
                        '127.0.0.1', ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, regionUserId + 5, "AUD-REGION-" + suffix, "trace-region-" + suffix);
        jdbcTemplate.update("""
                INSERT INTO apr_instance
                (id, tenant_id, store_id, biz_type, biz_id, biz_no, rule_id, applicant_id,
                 title, summary_json, current_step, total_steps, status, created_at, updated_at)
                VALUES (?, 1001, 1102, 'REGION_SCOPE_TEST', 1, ?, 8001, 3002,
                        '未授权门店待办', '{}', 0, 1, 'PENDING', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, regionUserId + 6, "REGION-1102-" + suffix);
        jdbcTemplate.update("""
                INSERT INTO apr_task
                (id, tenant_id, store_id, instance_id, step_no, assignee_role_id, assignee_user_id,
                 action, created_at, updated_at)
                VALUES (?, 1001, 1102, ?, 1, ?, NULL, 'PENDING', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, regionUserId + 7, regionUserId + 6, regionRoleId);
        String username = jdbcTemplate.queryForObject(
                "SELECT username FROM sys_user WHERE id = ?", String.class, regionUserId);
        String token = login(1001, username);
        try {
            JsonNode vehicles = body(get("/api/vehicles")
                    .header("Authorization", "Bearer " + token)
                    .header("X-Store-Id", "ALL"));
            assertThat(vehicles.toString()).doesNotContain("VIN-LYNKCO-03-002", "VIN-BMW-325-002");

            JsonNode todo = body(get("/api/approvals/todo?page=1&size=50")
                    .header("Authorization", "Bearer " + token)
                    .header("X-Store-Id", "ALL"));
            assertThat(todo.get("items").findValuesAsText("bizNo")).doesNotContain("REGION-1102-" + suffix);
            mockMvc.perform(get("/api/approvals/" + (regionUserId + 6))
                            .header("Authorization", "Bearer " + token)
                            .header("X-Store-Id", "ALL"))
                    .andExpect(status().isNotFound());
            mockMvc.perform(post("/api/approvals/" + (regionUserId + 6) + "/approve")
                            .header("Authorization", "Bearer " + token)
                            .header("X-Store-Id", "ALL")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"comment\":\"must not approve unauthorized store\"}"))
                    .andExpect(status().isNotFound());

            MvcResult voucher = mockMvc.perform(get("/api/finance/exports/vouchers")
                            .header("Authorization", "Bearer " + token)
                            .header("X-Store-Id", "ALL")
                            .param("period", YearMonth.now().toString())
                            .param("template", "KINGDEE"))
                    .andExpect(status().isOk()).andReturn();
            String csv = new String(voucher.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
            assertThat(csv).doesNotContain("TXN-REGION-1102-" + suffix);
            assertThat(csv).contains("TXN-REGION-1101-" + suffix);
            assertThat(csv).contains("FDate,FVoucherGroupID");

            JsonNode audit = body(get("/api/audit-logs")
                    .header("Authorization", "Bearer " + token)
                    .header("X-Store-Id", "ALL")
                    .param("size", "100"));
            assertThat(audit.get("items").toString()).doesNotContain("REGION_AUDIT_TEST");

            JsonNode crmLeads = body(get("/api/crm/leads")
                    .header("Authorization", "Bearer " + token)
                    .header("X-Store-Id", "ALL"));
            assertThat(crmLeads.toString()).doesNotContain("LEAD-DEMO-STORE2");

            JsonNode orders = body(get("/api/analytics/operating/orders")
                    .header("Authorization", "Bearer " + token)
                    .header("X-Store-Id", "ALL")
                    .param("period", "2026-12"));
            assertThat(orders.get("scopeType").asText()).isEqualTo("REGION");
            assertThat(orders.get("orders").toString()).doesNotContain("SO-DEMO-CROSS-001");
            JsonNode inventory = body(get("/api/analytics/operating/inventory")
                    .header("Authorization", "Bearer " + token)
                    .header("X-Store-Id", "ALL")
                    .param("period", "2026-12"));
            assertThat(inventory.get("vehicles").toString())
                    .doesNotContain("VIN-LYNKCO-03-002", "VIN-BMW-325-002");
        } finally {
            jdbcTemplate.update("DELETE FROM apr_task WHERE instance_id = ?", regionUserId + 6);
            jdbcTemplate.update("DELETE FROM apr_instance WHERE id = ?", regionUserId + 6);
            jdbcTemplate.update("DELETE FROM sys_audit_log WHERE id = ?", regionUserId + 5);
            jdbcTemplate.update("DELETE FROM fin_payment_txn WHERE id = ?", regionUserId + 9);
            jdbcTemplate.update("DELETE FROM fin_payment_txn WHERE id = ?", regionUserId + 4);
            jdbcTemplate.update("DELETE FROM fin_payment_order WHERE id = ?", regionUserId + 3);
            jdbcTemplate.update("DELETE FROM sys_user_role WHERE user_id = ?", regionUserId);
            jdbcTemplate.update("DELETE FROM sys_user WHERE id = ?", regionUserId);
            jdbcTemplate.update("DELETE FROM sys_role WHERE id = ?", regionRoleId);
        }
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
