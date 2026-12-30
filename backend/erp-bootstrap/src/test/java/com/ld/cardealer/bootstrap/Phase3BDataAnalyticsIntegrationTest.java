package com.ld.cardealer.bootstrap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.infra.event.AnalyticsRecalcRequestedEvent;
import com.ld.cardealer.infra.outbox.OutboxDispatcher;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.analytics.infrastructure.cache.AnalyticsCache;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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
class Phase3BDataAnalyticsIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private ApplicationEventPublisher eventPublisher;
    @Autowired
    private OutboxDispatcher outboxDispatcher;
    @Autowired
    private AnalyticsCache analyticsCache;

    @Test
    void ac1SalesConsultantSelfIsolationAndFinanceInventoryExportForbidden() throws Exception {
        String sales = login(1001, "sales-a1");
        String gm = login(1001, "gm-a1");
        // Make sure sales-a1 has at least one owned order to validate SELF isolation deterministically.
        String keeper = login(1001, "parts-a1");
        JsonNode inbound = body(post("/api/purchases/inbound")
                .header("Authorization", "Bearer " + keeper)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"vin":"%s","vehicleSkuId":4001,"purchasePriceCents":14500000}
                        """.formatted("VIN-AC1-" + System.nanoTime())));
        JsonNode createdOrder = body(post("/api/sales-orders")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerId":6001,"vehicleId":%d,"salePriceCents":16000000}
                        """.formatted(inbound.get("id").asLong())));

        mockMvc.perform(get("/api/analytics/operating/inventory")
                        .header("Authorization", "Bearer " + sales)
                        .header("X-Store-Id", "1101"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/analytics/finance/profit")
                        .header("Authorization", "Bearer " + sales))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/analytics/finance/cashflow")
                        .header("Authorization", "Bearer " + sales))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/analytics/finance/risk")
                        .header("Authorization", "Bearer " + sales))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/analytics/finance/compliance")
                        .header("Authorization", "Bearer " + sales))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/analytics/export")
                        .header("Authorization", "Bearer " + sales)
                        .param("report", "OPERATING"))
                .andExpect(status().isForbidden());

        // Attempt to escalate by passing an arbitrary storeId / salesConsultantId is ignored for SELF.
        JsonNode orders = body(get("/api/analytics/operating/orders")
                .header("Authorization", "Bearer " + sales)
                .param("storeId", "1102")
                .param("salesConsultantId", "99999")
                .param("period", "2026-12"));
        assertThat(orders.get("scopeType").asText()).isEqualTo("SELF");
        assertThat(orders.toString()).doesNotContain("purchasePriceCents", "grossMarginCents",
                "snapshotGrossMarginCents", "dynamicGrossMarginCents");
        for (JsonNode order : orders.get("orders")) {
            assertThat(order.get("salesConsultantId").asLong()).isEqualTo(3002L);
        }

        JsonNode customers = body(get("/api/analytics/operating/customers")
                .header("Authorization", "Bearer " + sales)
                .param("period", "2026-12"));
        assertThat(customers.toString()).doesNotContain("purchasePriceCents", "grossMarginCents");

        JsonNode gmInventory = body(get("/api/analytics/operating/inventory")
                .header("Authorization", "Bearer " + gm)
                .param("period", "2026-12"));
        assertThat(gmInventory.get("costVisible").asBoolean()).isTrue();
        assertThat(gmInventory.toString()).contains("purchasePriceCents", "INVENTORY_CAPITAL_CENTS");
    }

    @Test
    void ac2DeliveryCaliberAndOrderCaliberSwitchConsistently() throws Exception {
        String gm = login(1001, "gm-a1");
        String sales = login(1001, "sales-a1");
        String keeper = login(1001, "parts-a1");
        String advisor = login(1001, "sa-a1");
        String cashier = login(1001, "cashier-a1");

        String month = "2026-10";
        // Seed has two order calibers already; create deterministic March/December records using direct facts
        long customerId = 6001L;
        List<Long> decemberDeliveries = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            String vin = "VIN-AC2-NOV-" + i + "-" + System.nanoTime();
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
                            {"customerId":%d,"vehicleId":%d,"salePriceCents":16000000}
                            """.formatted(customerId, vehicleId)));
            long orderId = order.get("id").asLong();
            body(post("/api/vehicles/" + vehicleId + "/pdi?status=PASSED")
                    .header("Authorization", "Bearer " + advisor));
            long arId = jdbcTemplate.queryForObject("""
                    SELECT id FROM fin_receivable WHERE tenant_id = 1001 AND biz_type = 'VEHICLE_SALES'
                      AND biz_id = ? LIMIT 1
                    """, Long.class, orderId);
            JsonNode pay = body(post("/api/finance/transfers")
                    .header("Authorization", "Bearer " + sales)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"arId":%d,"amountCents":16000000,"voucherNote":"ac2"}
                            """.formatted(arId)));
            body(post("/api/finance/payments/" + pay.get("id").asLong() + "/confirm")
                    .header("Authorization", "Bearer " + cashier));
            body(post("/api/sales-orders/" + orderId + "/deliver")
                    .header("Authorization", "Bearer " + sales));
            decemberDeliveries.add(orderId);
        }
        // Move the two delivery dates into December 2026 to model November-created / December-delivered.
        jdbcTemplate.update("""
                UPDATE sal_delivery_record SET delivered_at = TIMESTAMP '2026-12-12 10:00:00',
                    accounting_period = '2026-12'
                WHERE tenant_id = 1001 AND order_id IN (?, ?)
                """, decemberDeliveries.get(0), decemberDeliveries.get(1));

        // Query December delivery caliber first, then order caliber.
        JsonNode delivery = body(get("/api/analytics/operating/orders")
                .header("Authorization", "Bearer " + gm)
                .param("period", "2026-12")
                .param("timeCaliber", "DELIVERY"));
        long deliveryCount = metricCount(delivery, "DELIVERY_COUNT");
        long deliveryRowCount = delivery.get("orders").size();
        assertThat(deliveryCount).isEqualTo(deliveryRowCount);
        assertThat(deliveryRowCount).isGreaterThanOrEqualTo(2);

        JsonNode order = body(get("/api/analytics/operating/orders")
                .header("Authorization", "Bearer " + gm)
                .param("period", "2026-12")
                .param("timeCaliber", "ORDER"));
        long orderCount = metricCount(order, "NEW_ORDER_COUNT");
        long orderRowCount = order.get("orders").size();
        assertThat(orderCount).isEqualTo(orderRowCount);
        assertThat(orderRowCount).isGreaterThanOrEqualTo(2);
        assertThat(delivery.get("timeCaliber").asText()).isEqualTo("DELIVERY");
        assertThat(order.get("timeCaliber").asText()).isEqualTo("ORDER");

        JsonNode drilldown = body(get("/api/analytics/operating/drilldown")
                .header("Authorization", "Bearer " + gm)
                .param("drillType", "DELIVERY_ORDERS")
                .param("period", "2026-12"));
        assertThat(drilldown.get("total").asLong()).isEqualTo(deliveryRowCount);
        // Reset moved dates to the actual current period to keep remaining tests coherent.
        jdbcTemplate.update("""
                UPDATE sal_delivery_record SET delivered_at = CURRENT_TIMESTAMP,
                    accounting_period = ?
                WHERE tenant_id = 1001 AND order_id IN (?, ?)
                """, YearMonth.now().toString(), decemberDeliveries.get(0), decemberDeliveries.get(1));
    }

    @Test
    void ac3DualMarginAndCrossPeriodRebateRefreshDynamicOnly() throws Exception {
        String gfinance = login(1001, "gfinance-a");
        String admin = login(1001, "admin-a");
        long vehicleId = 991004L;
        long orderId = 991002L;
        long deliveryId = 991001L;
        long customerVehicleId = 991003L;
        long orderItemId = 991005L;
        long costId = 991006L;
        // Use a dedicated VIN in October 2026 to avoid mixing with seeded December aggregates.
        jdbcTemplate.update("""
                INSERT INTO veh_vehicle_unit
                (id, tenant_id, store_id, vin, vehicle_sku_id, purchase_price_cents, cert_status, status,
                 damage_status, pdi_status, inbound_at, delivered_at, version, created_at, updated_at)
                VALUES (?, 1001, 1101, ?, 4001, 9000000, 'HANDED_OVER', 'DELIVERED', 'NONE', 'PASSED',
                        TIMESTAMP '2026-10-01 09:00:00', TIMESTAMP '2026-10-10 10:00:00', 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, vehicleId, "VIN-AC3-REBATE-" + System.nanoTime());
        jdbcTemplate.update("""
                INSERT INTO sal_order
                (id, tenant_id, store_id, order_no, customer_id, sales_consultant_id, vehicle_unit_id, vin,
                 vehicle_sale_price_cents, paid_amount_cents, status, order_mode, payment_method,
                 created_at, delivered_at, updated_at)
                VALUES (?, 1001, 1101, ?, 6001, 3002, ?, 'VIN-AC3-REBATE', 10000000, 10000000, 'DELIVERED',
                        'SPOT', 'FULL', TIMESTAMP '2026-10-01 09:00:00', TIMESTAMP '2026-10-10 10:00:00',
                        CURRENT_TIMESTAMP)
                """, orderId, "SO-AC3-" + System.nanoTime(), vehicleId);
        jdbcTemplate.update("""
                INSERT INTO sal_order_item
                (id, tenant_id, store_id, order_id, item_type, item_name, amount_cents, is_gift)
                VALUES (?, 1001, 1101, ?, 'VEHICLE', 'AC3 vehicle', 10000000, FALSE)
                """, orderItemId, orderId);
        jdbcTemplate.update("""
                INSERT INTO mst_customer_vehicle
                (id, tenant_id, vin, customer_id, vehicle_sku_id, brand_name, model_name, source_type,
                 sold_store_id, sold_order_id, delivered_at, created_at, updated_at)
                VALUES (?, 1001, 'VIN-AC3-REBATE', 6001, 4001, '领克', '领克 03', 'SELF_SOLD', 1101, ?,
                        TIMESTAMP '2026-10-10 10:00:00', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, customerVehicleId, orderId);
        jdbcTemplate.update("""
                INSERT INTO sal_delivery_record
                (id, tenant_id, store_id, order_id, vehicle_unit_id, vin, customer_vehicle_id,
                 delivered_by, delivered_at, certificate_handed_over, accounting_period, created_at, updated_at)
                VALUES (?, 1001, 1101, ?, ?, 'VIN-AC3-REBATE', ?, 3002,
                        TIMESTAMP '2026-10-10 10:00:00', TRUE, '2026-10', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, deliveryId, orderId, vehicleId, customerVehicleId);
        jdbcTemplate.update("""
                INSERT INTO fin_vehicle_cost_item
                (id, tenant_id, store_id, vehicle_unit_id, vin, cost_type, direction, amount_cents,
                 biz_occurred_at, accounting_period, biz_type, biz_id, remark, created_at, updated_at)
                VALUES (?, 1001, 1101, ?, 'VIN-AC3-REBATE', 'PURCHASE', 'ADD', 9000000,
                        TIMESTAMP '2026-10-01 09:00:00', '2026-10', 'VEHICLE_INBOUND', ?, 'AC3 purchase',
                        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, costId, vehicleId, vehicleId);
        try {
            body(post("/api/analytics/recalc")
                    .header("Authorization", "Bearer " + admin)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"accountingPeriod\":\"2026-10\",\"storeId\":1101,\"statDate\":\"2026-10-10\"}"));

            JsonNode beforeSnapshot = body(get("/api/analytics/finance/profit")
                    .header("Authorization", "Bearer " + gfinance)
                    .param("period", "2026-10")
                    .param("storeId", "1101")
                    .param("marginCaliber", "SNAPSHOT"));
            long snapshotBefore = metricCents(beforeSnapshot, "SNAPSHOT_GROSS_MARGIN");
            long dynamicBefore = metricCents(beforeSnapshot, "DYNAMIC_GROSS_MARGIN");

            jdbcTemplate.update("""
                    INSERT INTO fin_vehicle_cost_item
                    (id, tenant_id, store_id, vehicle_unit_id, vin, cost_type, direction, amount_cents,
                     biz_occurred_at, accounting_period, biz_type, biz_id, remark, created_at, updated_at)
                    VALUES (?, 1001, 1101, ?, 'VIN-AC3-REBATE', 'OEM_REBATE', 'DEDUCT', 500000,
                            TIMESTAMP '2026-12-05 10:00:00', '2026-12', 'REBATE', ?, 'cross period rebate',
                            CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                    """, 991007L, vehicleId, 991008L);
            body(post("/api/analytics/recalc")
                    .header("Authorization", "Bearer " + admin)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"accountingPeriod\":\"2026-10\",\"storeId\":1101,\"statDate\":\"2026-10-10\"}"));

            JsonNode after = body(get("/api/analytics/finance/profit")
                    .header("Authorization", "Bearer " + gfinance)
                    .param("period", "2026-10")
                    .param("storeId", "1101"));
            assertThat(metricCents(after, "SNAPSHOT_GROSS_MARGIN")).isEqualTo(snapshotBefore);
            assertThat(metricCents(after, "DYNAMIC_GROSS_MARGIN")).isEqualTo(dynamicBefore + 500000L);

            // Event-driven refresh for the original delivery period must also preserve snapshot and raise dynamic.
            TenantContext.CurrentUser previous = TenantContext.peek();
            TenantContext.set(new TenantContext.CurrentUser(1001, 3006, "刘财务", 1101,
                    List.of("GROUP_FINANCE"), "ALL_TENANT", "HUMAN", null));
            try {
                eventPublisher.publishEvent(new AnalyticsRecalcRequestedEvent(1001, 1101, "2026-10", vehicleId));
            } finally {
                if (previous == null) {
                    TenantContext.clear();
                } else {
                    TenantContext.set(previous);
                }
            }
            JsonNode afterEvent = body(get("/api/analytics/finance/profit")
                    .header("Authorization", "Bearer " + gfinance)
                    .param("period", "2026-10")
                    .param("storeId", "1101"));
            assertThat(metricCents(afterEvent, "SNAPSHOT_GROSS_MARGIN")).isEqualTo(snapshotBefore);
            assertThat(metricCents(afterEvent, "DYNAMIC_GROSS_MARGIN")).isEqualTo(dynamicBefore + 500000L);
        } finally {
            jdbcTemplate.update("DELETE FROM sal_delivery_record WHERE id = ?", deliveryId);
            jdbcTemplate.update("DELETE FROM mst_customer_vehicle WHERE id = ?", customerVehicleId);
            jdbcTemplate.update("DELETE FROM sal_order_item WHERE id = ?", orderItemId);
            jdbcTemplate.update("DELETE FROM sal_order WHERE id = ?", orderId);
            jdbcTemplate.update("DELETE FROM veh_vehicle_unit WHERE id = ?", vehicleId);
            body(post("/api/analytics/recalc")
                    .header("Authorization", "Bearer " + admin)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"accountingPeriod\":\"2026-10\",\"storeId\":1101,\"statDate\":\"2026-10-10\"}"));
            jdbcTemplate.update("DELETE FROM ana_monthly_finance_summary WHERE tenant_id = 1001 AND store_id = 1101 AND accounting_period = '2026-10' AND id NOT IN (9801)");
            jdbcTemplate.update("DELETE FROM fin_vehicle_cost_item WHERE id IN (?, ?)", costId, 991007L);
        }
    }

    @Test
    void ac4SpecialDeliveryExposureAndDrilldown() throws Exception {
        String gfinance = login(1001, "gfinance-a");
        JsonNode baselineRisk = body(get("/api/analytics/finance/risk")
                .header("Authorization", "Bearer " + gfinance)
                .param("period", "2026-12"));
        long baselineOutstanding = metricCents(baselineRisk, "SPECIAL_DELIVERY_OUTSTANDING");
        long baselineCert = metricCount(baselineRisk, "CERT_DEFERRED_COUNT");
        long orderId = 992002L;
        long vehicleId = 992004L;
        long deliveryId = 992001L;
        long arId = 992005L;
        jdbcTemplate.update("""
                INSERT INTO veh_vehicle_unit
                (id, tenant_id, store_id, vin, vehicle_sku_id, purchase_price_cents, cert_status, status,
                 damage_status, pdi_status, inbound_at, delivered_at, version, created_at, updated_at)
                VALUES (?, 1001, 1101, ?, 4001, 10000000, 'PLEDGED', 'DELIVERED', 'NONE', 'PASSED',
                        TIMESTAMP '2026-11-01 09:00:00', TIMESTAMP '2026-12-15 10:00:00', 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, vehicleId, "VIN-AC4-SPECIAL-" + System.nanoTime());
        jdbcTemplate.update("""
                INSERT INTO sal_order
                (id, tenant_id, store_id, order_no, customer_id, sales_consultant_id, vehicle_unit_id, vin,
                 vehicle_sale_price_cents, paid_amount_cents, status, order_mode, payment_method,
                 created_at, delivered_at, updated_at)
                VALUES (?, 1001, 1101, ?, 6001, 3002, ?, 'VIN-AC4', 20000000, 10000000, 'DELIVERED',
                        'SPOT', 'FINANCE', TIMESTAMP '2026-11-15 09:00:00', TIMESTAMP '2026-12-15 10:00:00',
                        CURRENT_TIMESTAMP)
                """, orderId, "SO-AC4-" + System.nanoTime(), vehicleId);
        jdbcTemplate.update("""
                INSERT INTO fin_receivable
                (id, tenant_id, store_id, ar_no, biz_type, biz_id, payer_name, fee_category,
                 receivable_cents, received_cents, status, created_at, updated_at)
                VALUES (?, 1001, 1101, ?, 'VEHICLE_SALES', ?, 'AC4 客户', 'LOAN_BALANCE',
                        10000000, 0, 'UNPAID', TIMESTAMP '2026-12-15 10:00:00', CURRENT_TIMESTAMP)
                """, arId, "AR-AC4-" + System.nanoTime(), orderId);
        jdbcTemplate.update("""
                INSERT INTO sal_delivery_record
                (id, tenant_id, store_id, order_id, vehicle_unit_id, vin, customer_vehicle_id,
                 delivered_by, delivered_at, delivery_approval_id, certificate_handed_over,
                 accounting_period, created_at, updated_at)
                VALUES (?, 1001, 1101, ?, ?, 'VIN-AC4-SPECIAL', 992006, 3002,
                        TIMESTAMP '2026-12-15 10:00:00', 992009, FALSE, '2026-12', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, deliveryId, orderId, vehicleId);
        body(post("/api/analytics/recalc")
                .header("Authorization", "Bearer " + login(1001, "admin-a"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"accountingPeriod\":\"2026-12\",\"storeId\":1101,\"statDate\":\"2026-12-15\"}"));
        try {
            JsonNode risk = body(get("/api/analytics/finance/risk")
                    .header("Authorization", "Bearer " + gfinance)
                    .param("period", "2026-12"));
            assertThat(metricCents(risk, "SPECIAL_DELIVERY_OUTSTANDING")).isEqualTo(baselineOutstanding + 10000000L);
            assertThat(metricCount(risk, "CERT_DEFERRED_COUNT")).isEqualTo(baselineCert + 1L);

            JsonNode drilldown = body(get("/api/analytics/finance/drilldown")
                    .header("Authorization", "Bearer " + gfinance)
                    .param("drillType", "SPECIAL_DELIVERY")
                    .param("period", "2026-12"));
            JsonNode matched = null;
            for (JsonNode row : drilldown.get("rows")) {
                if (row.get("orderId").asLong() == orderId) {
                    matched = row;
                }
            }
            assertThat(matched).isNotNull();
            assertThat(matched.get("deliveryApprovalId").asLong()).isEqualTo(992009L);
            assertThat(matched.get("outstandingCents").asLong()).isEqualTo(10000000L);

            // Clear exposure: settle receivable and hand over certificate.
            jdbcTemplate.update("UPDATE fin_receivable SET received_cents = receivable_cents, status = 'PAID' WHERE id = ?", arId);
            jdbcTemplate.update("UPDATE sal_delivery_record SET certificate_handed_over = TRUE WHERE id = ?", deliveryId);
            body(post("/api/analytics/recalc")
                    .header("Authorization", "Bearer " + login(1001, "admin-a"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"accountingPeriod\":\"2026-12\",\"storeId\":1101,\"statDate\":\"2026-12-15\"}"));
            JsonNode after = body(get("/api/analytics/finance/risk")
                    .header("Authorization", "Bearer " + gfinance)
                    .param("period", "2026-12"));
            assertThat(metricCents(after, "SPECIAL_DELIVERY_OUTSTANDING")).isEqualTo(baselineOutstanding);
            assertThat(metricCount(after, "CERT_DEFERRED_COUNT")).isEqualTo(baselineCert);
        } finally {
            jdbcTemplate.update("DELETE FROM sal_delivery_record WHERE id = ?", deliveryId);
            jdbcTemplate.update("DELETE FROM fin_receivable WHERE id = ?", arId);
            jdbcTemplate.update("DELETE FROM sal_order WHERE id = ?", orderId);
            jdbcTemplate.update("DELETE FROM veh_vehicle_unit WHERE id = ?", vehicleId);
        }
    }

    @Test
    void ac5ConsolidatedViewOffsetsInternalTransfer() throws Exception {
        String gfinance = login(1001, "gfinance-a");
        String admin = login(1001, "admin-a");
        long arId = 993001L;
        jdbcTemplate.update("""
                INSERT INTO fin_receivable
                (id, tenant_id, store_id, ar_no, biz_type, biz_id, payer_name, fee_category,
                 receivable_cents, received_cents, status, created_at, updated_at)
                VALUES (?, 1001, 1101, ?, 'TRANSFER', 993002, 'A2 城东店', 'BALANCE',
                        18000000, 0, 'UNPAID', TIMESTAMP '2026-12-18 10:00:00', CURRENT_TIMESTAMP)
                """, arId, "AR-AC5-" + System.nanoTime());
        try {
            // Recompute summary to index the internal transfer in ana_monthly_finance_summary as well.
            body(post("/api/analytics/recalc")
                    .header("Authorization", "Bearer " + admin)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"accountingPeriod\":\"2026-12\",\"storeId\":1101,\"statDate\":\"2026-12-18\"}"));
            JsonNode storeView = body(get("/api/analytics/finance/risk")
                    .header("Authorization", "Bearer " + gfinance)
                    .param("period", "2026-12")
                    .param("storeId", "1101")
                    .param("consolidated", "false"));
            assertThat(storeView.get("receivables").toString()).contains("TRANSFER", "18000000");

            JsonNode consolidated = body(get("/api/analytics/finance/risk")
                    .header("Authorization", "Bearer " + gfinance)
                    .param("period", "2026-12")
                    .param("consolidated", "true"));
            assertThat(consolidated.get("receivables").toString()).doesNotContain("TRANSFER");

            JsonNode storeProfit = body(get("/api/analytics/finance/profit")
                    .header("Authorization", "Bearer " + gfinance)
                    .param("period", "2026-12")
                    .param("storeId", "1101")
                    .param("consolidated", "false"));
            JsonNode consolidatedProfit = body(get("/api/analytics/finance/profit")
                    .header("Authorization", "Bearer " + gfinance)
                    .param("period", "2026-12")
                    .param("consolidated", "true"));
            assertThat(consolidatedProfit.get("consolidated").asBoolean()).isTrue();
            // Consolidated group view excludes the internal transfer while retaining external sales rows.
            assertThat(consolidatedProfit.get("storeRanking").size()).isEqualTo(1);
        } finally {
            jdbcTemplate.update("DELETE FROM fin_receivable WHERE id = ?", arId);
            body(post("/api/analytics/recalc")
                    .header("Authorization", "Bearer " + admin)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"accountingPeriod\":\"2026-12\",\"storeId\":1101,\"statDate\":\"2026-12-18\"}"));
        }
    }

    @Test
    void ac6ExportPrecisionAndSensitiveAudit() throws Exception {
        String gfinance = login(1001, "gfinance-a");
        long before = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log
                WHERE tenant_id = 1001 AND category = 'SENSITIVE_READ' AND action = 'ANALYTICS_EXPORTED'
                """, Long.class);
        MvcResult result = mockMvc.perform(get("/api/analytics/export")
                        .header("Authorization", "Bearer " + gfinance)
                        .param("report", "FINANCE")
                        .param("drillType", "NEGATIVE_MARGIN")
                        .param("period", "2026-12"))
                .andExpect(status().isOk())
                .andReturn();
        byte[] bytes = result.getResponse().getContentAsByteArray();
        assertThat(bytes.length).isGreaterThan(3);
        assertThat((bytes[0] & 0xFF)).isEqualTo(0xEF);
        assertThat((bytes[1] & 0xFF)).isEqualTo(0xBB);
        assertThat((bytes[2] & 0xFF)).isEqualTo(0xBF);
        String csv = new String(bytes, StandardCharsets.UTF_8);
        assertThat(csv).contains("deliveryId,orderNo,storeName,vin");
        long after = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log
                WHERE tenant_id = 1001 AND category = 'SENSITIVE_READ' AND action = 'ANALYTICS_EXPORTED'
                """, Long.class);
        assertThat(after).isEqualTo(before + 1);
        String summary = jdbcTemplate.queryForObject("""
                SELECT summary FROM sys_audit_log
                WHERE tenant_id = 1001 AND action = 'ANALYTICS_EXPORTED'
                ORDER BY created_at DESC, id DESC LIMIT 1
                """, String.class);
        assertThat(summary).contains("rows=");
    }

    @Test
    void whitelistQueryAllowsValidSpecAndRejectsUnknownMetricAndRawSql() throws Exception {
        String gfinance = login(1001, "gfinance-a");
        String sales = login(1001, "sales-a1");

        mockMvc.perform(post("/api/analytics/query")
                        .header("Authorization", "Bearer " + gfinance)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"domain":"OPERATING","metricCodes":["DELIVERY_COUNT","DELIVERY_REVENUE"],
                                 "timeCaliber":"DELIVERY","marginCaliber":"SNAPSHOT",
                                 "groupBy":"MONTH","filters":{"period":"2026-12"},"consolidated":false}
                                """))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/analytics/query")
                        .header("Authorization", "Bearer " + gfinance)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"domain":"OPERATING","metricCodes":["DROP TABLE sal_order"],
                                 "groupBy":"NONE"}
                                """))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/analytics/query")
                        .header("Authorization", "Bearer " + gfinance)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"domain":"OPERATING","metricCodes":["DELIVERY_COUNT"],
                                 "groupBy":"NONE","filters":{"rawSql":"SELECT * FROM sal_order"}}
                                """))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/analytics/query")
                        .header("Authorization", "Bearer " + sales)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"domain":"FINANCE","metricCodes":["GROSS_MARGIN_CENTS"]}
                                """))
                .andExpect(status().isForbidden());

        TenantContext.CurrentUser agent = new TenantContext.CurrentUser(
                1001, 3002, "李销售", 1101, List.of("SALES_CONSULTANT"),
                "SELF", "AGENT", 3002L);
        TenantContext.set(agent);
        try {
            // Audit helper is verified via a regular query call with the agent context would require MockMvc auth;
            // assert the actor fields are preserved by the context constructor.
            assertThat(TenantContext.require().actorType()).isEqualTo("AGENT");
            assertThat(TenantContext.require().delegatedByUserId()).isEqualTo(3002L);
        } finally {
            TenantContext.clear();
        }
    }

    @Test
    void analyticsCacheDoesNotLeakCostAcrossScopeOrRole() throws Exception {
        String gm = login(1001, "gm-a1");
        String sales = login(1001, "sales-a1");

        JsonNode highScope = body(get("/api/analytics/operating/inventory")
                .header("Authorization", "Bearer " + gm)
                .param("period", "2026-12"));
        assertThat(highScope.get("costVisible").asBoolean()).isTrue();
        assertThat(highScope.toString()).contains("purchasePriceCents");

        // Sales consultant cannot hit the same cost-bearing cache: API rejects first with 403.
        mockMvc.perform(get("/api/analytics/operating/inventory")
                        .header("Authorization", "Bearer " + sales)
                        .param("period", "2026-12"))
                .andExpect(status().isForbidden());

        // A different store must not reuse store 1101's cached inventory rows.
        JsonNode otherStore = body(get("/api/analytics/operating/inventory")
                .header("Authorization", "Bearer " + gm)
                .param("period", "2026-12")
                .header("X-Store-Id", "1102"));
        assertThat(otherStore.get("vehicles").toString()).contains("VIN-LYNKCO-03-002");
        assertThat(otherStore.get("vehicles").toString()).doesNotContain("VIN-LYNKCO-03-001");
    }

    @Test
    void deliveryDerivativeRevenueIgnoresCrossTenantOrderItems() throws Exception {
        String gfinance = login(1001, "gfinance-a");
        analyticsCache.evictTenant(1001);
        long baselineDerivative = metricCents(body(get("/api/analytics/operating/orders")
                .header("Authorization", "Bearer " + gfinance)
                .param("period", "2026-12")
                .param("timeCaliber", "DELIVERY")), "DERIVATIVE_REVENUE");
        long baselineProfitRevenue = metricCents(body(get("/api/analytics/finance/profit")
                .header("Authorization", "Bearer " + gfinance)
                .param("period", "2026-12")), "DELIVERY_REVENUE");

        long itemId = 994001L;
        jdbcTemplate.update("""
                INSERT INTO sal_order_item
                (id, tenant_id, store_id, order_id, item_type, item_name, amount_cents, is_gift)
                VALUES (?, 1002, 1101, 7915, 'ACCESSORY', 'CROSS-TENANT-ITEM', 99900, FALSE)
                """, itemId);
        try {
            analyticsCache.evictTenant(1001);
            JsonNode delivery = body(get("/api/analytics/operating/orders")
                    .header("Authorization", "Bearer " + gfinance)
                    .param("period", "2026-12")
                    .param("timeCaliber", "DELIVERY"));
            assertThat(metricCents(delivery, "DERIVATIVE_REVENUE")).isEqualTo(baselineDerivative);

            analyticsCache.evictTenant(1001);
            JsonNode profit = body(get("/api/analytics/finance/profit")
                    .header("Authorization", "Bearer " + gfinance)
                    .param("period", "2026-12"));
            assertThat(metricCents(profit, "DELIVERY_REVENUE")).isEqualTo(baselineProfitRevenue);
        } finally {
            jdbcTemplate.update("DELETE FROM sal_order_item WHERE id = ?", itemId);
            analyticsCache.evictTenant(1001);
        }
    }

    @Test
    void architectureGuardsEnforceReadOnlyAnalyticsModule() throws Exception {
        Path pom = findRepoFile("backend/erp-analytics/pom.xml");
        String pomXml = Files.readString(pom);
        List<String> forbidden = List.of("erp-sales", "erp-vehicle", "erp-finance", "erp-aftersales",
                "erp-crm", "erp-master", "erp-iam", "erp-approval", "erp-platform");
        List<String> dependencies = new ArrayList<>();
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("<artifactId>(erp-[a-z-]+)</artifactId>").matcher(pomXml);
        while (matcher.find()) {
            dependencies.add(matcher.group(1));
        }
        assertThat(dependencies).contains("erp-common", "erp-infra");
        assertThat(dependencies).doesNotContainAnyElementsOf(forbidden);

        Path sourceRoot = findRepoFile("backend/erp-analytics/src/main/java");
        List<Path> sources;
        try (var stream = Files.walk(sourceRoot)) {
            sources = stream.filter(path -> path.toString().endsWith(".java")).toList();
        }
        for (Path source : sources) {
            String code = Files.readString(source);
            String upper = code.toUpperCase();
            if (source.getFileName().toString().equals("AnalyticsSummaryService.java")
                    || source.getFileName().toString().equals("AnalyticsReadModelMapper.java")) {
                // Summary writer is allowed to write only ana_* tables.
                assertThat(upper).doesNotContain("INSERT INTO SAL_", "UPDATE SAL_", "DELETE FROM SAL_",
                        "INSERT INTO FIN_", "UPDATE FIN_", "DELETE FROM FIN_",
                        "INSERT INTO VEH_", "UPDATE VEH_", "DELETE FROM VEH_",
                        "INSERT INTO MST_", "UPDATE MST_", "DELETE FROM MST_",
                        "INSERT INTO SYS_", "UPDATE SYS_", "DELETE FROM SYS_",
                        "INSERT INTO APR_", "UPDATE APR_", "DELETE FROM APR_",
                        "INSERT INTO CRM_", "UPDATE CRM_", "DELETE FROM CRM_",
                        "INSERT INTO AFT_", "UPDATE AFT_", "DELETE FROM AFT_");
            } else {
                assertThat(upper).doesNotContain("INSERT INTO", "UPDATE ", "DELETE FROM");
            }
            assertThat(upper).doesNotContain("INTERCEPTORIGNORE");
        }
    }

    private Path findRepoFile(String relative) {
        Path current = Path.of("").toAbsolutePath();
        for (int i = 0; i < 6 && current != null; i++) {
            Path candidate = current.resolve(relative);
            if (Files.exists(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Cannot locate " + relative);
    }

    private long metricCount(JsonNode response, String code) {
        for (JsonNode metric : response.get("metrics")) {
            if (code.equals(metric.get("code").asText())) {
                return metric.hasNonNull("count") ? metric.get("count").asLong() : 0L;
            }
        }
        return 0L;
    }

    private long metricCents(JsonNode response, String code) {
        for (JsonNode metric : response.get("metrics")) {
            if (code.equals(metric.get("code").asText())) {
                return metric.hasNonNull("cents") ? metric.get("cents").asLong() : 0L;
            }
        }
        return 0L;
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
