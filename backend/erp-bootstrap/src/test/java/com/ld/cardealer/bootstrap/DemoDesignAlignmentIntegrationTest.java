package com.ld.cardealer.bootstrap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class DemoDesignAlignmentIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private VehicleLockScheduler vehicleLockScheduler;

    @Test
    void specialDeliveryUsesRuleTasksAndCanBeApprovedByStoreGmThenGroupFinance() throws Exception {
        String admin = login(1001, "admin-a");
        String gm = login(1001, "gm-a1");
        String gfinance = login(1001, "gfinance-a");

        JsonNode me = body(get("/api/auth/me").header("Authorization", "Bearer " + gm));
        assertThat(me.get("storeId").asLong()).isEqualTo(1101L);

        JsonNode vehicles = body(get("/api/vehicles")
                .header("Authorization", "Bearer " + gm)
                .header("X-Store-Id", "1102"));
        JsonNode pledged = null;
        for (JsonNode node : vehicles) {
            if ("VIN-BMW-325-002".equals(node.get("vin").asText())) {
                pledged = node;
            }
        }
        assertThat(pledged).isNotNull();
        long vehicleId = pledged.get("id").asLong();

        JsonNode order = body(post("/api/sales-orders")
                .header("Authorization", "Bearer " + admin)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerId":6002,"vehicleId":%d,"salePriceCents":34000000}
                        """.formatted(vehicleId)));
        long orderId = order.get("id").asLong();
        body(post("/api/vehicles/" + vehicleId + "/pdi?status=PASSED")
                .header("Authorization", "Bearer " + admin)
                .header("X-Store-Id", "1102"));

        JsonNode detail = body(get("/api/sales-orders/" + orderId)
                .header("Authorization", "Bearer " + admin)
                .header("X-Store-Id", "1102"));
        long arId = detail.get("receivables").get(0).get("id").asLong();
        JsonNode transfer = body(post("/api/finance/transfers")
                .header("Authorization", "Bearer " + admin)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"arId":%d,"amountCents":34000000,"voucherNote":"special delivery test"}
                        """.formatted(arId)));
        body(post("/api/finance/payments/" + transfer.get("id").asLong() + "/confirm")
                .header("Authorization", "Bearer " + admin)
                .header("X-Store-Id", "1102"));

        mockMvc.perform(post("/api/sales-orders/" + orderId + "/deliver")
                        .header("Authorization", "Bearer " + admin)
                        .header("X-Store-Id", "1102"))
                .andExpect(status().isConflict());

        JsonNode approval = body(post("/api/sales-orders/" + orderId + "/special-delivery")
                .header("Authorization", "Bearer " + admin)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"exceptionTypes\":[\"CERT_DEFERRED\"]}"));
        assertThat(approval.get("tasks")).hasSize(2);
        assertThat(approval.get("tasks").get(0).get("roleCode").asText()).isEqualTo("STORE_GM");
        assertThat(approval.get("tasks").get(1).get("roleCode").asText()).isEqualTo("STORE_FINANCE");
        long instanceId = approval.get("instanceId").asLong();

        mockMvc.perform(post("/api/sales-orders/special-delivery/" + instanceId + "/approve")
                        .header("Authorization", "Bearer " + admin)
                        .header("X-Store-Id", "1102")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\":\"admin is not GM\"}"))
                .andExpect(status().isForbidden());

        body(post("/api/sales-orders/special-delivery/" + instanceId + "/approve")
                .header("Authorization", "Bearer " + gm)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"gm ok\"}"));

        JsonNode afterGm = body(get("/api/sales-orders/" + orderId)
                .header("Authorization", "Bearer " + gm)
                .header("X-Store-Id", "1102"));
        assertThat(afterGm.get("order").get("status").asText()).isEqualTo("FULL_PAID");
        assertThat(afterGm.get("specialDelivery").get("status").asText()).isEqualTo("PENDING");

        body(post("/api/sales-orders/special-delivery/" + instanceId + "/approve")
                .header("Authorization", "Bearer " + gfinance)
                .header("X-Store-Id", "1102")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"finance ok\"}"));

        JsonNode afterFinance = body(get("/api/sales-orders/" + orderId)
                .header("Authorization", "Bearer " + gm)
                .header("X-Store-Id", "1102"));
        assertThat(afterFinance.get("order").get("status").asText()).isEqualTo("DELIVERY_APPROVED");
        assertThat(afterFinance.get("specialDelivery").get("approved").asBoolean()).isTrue();
    }

    @Test
    void financeDeliveryKeepsLoanUnpaidAndPaidAmountDoesNotCountLoan() throws Exception {
        String sales = login(1001, "sales-a1");
        String keeper = login(1001, "parts-a1");
        String advisor = login(1001, "sa-a1");
        String cashier = login(1001, "cashier-a1");
        String gm = login(1001, "gm-a1");
        String gfinance = login(1001, "gfinance-a");

        String vin = "VIN-ALIGN-" + System.nanoTime();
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
                         "paymentMethod":"FINANCE","financeApprovalFileId":99991}
                        """.formatted(vehicleId)));
        long orderId = order.get("id").asLong();
        body(post("/api/vehicles/" + vehicleId + "/pdi?status=PASSED")
                .header("Authorization", "Bearer " + advisor));
        JsonNode detail = body(get("/api/sales-orders/" + orderId)
                .header("Authorization", "Bearer " + sales));
        assertThat(detail.get("receivables")).hasSize(2);
        long downId = jdbcTemplate.queryForObject("""
                SELECT id FROM fin_receivable WHERE biz_id = ? AND fee_category = 'DOWN_PAYMENT'
                """, Long.class, orderId);
        long downCents = jdbcTemplate.queryForObject(
                "SELECT receivable_cents FROM fin_receivable WHERE id = ?", Long.class, downId);
        JsonNode transfer = body(post("/api/finance/transfers")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"arId":%d,"amountCents":%d,"voucherNote":"down"}
                        """.formatted(downId, downCents)));
        body(post("/api/finance/payments/" + transfer.get("id").asLong() + "/confirm")
                .header("Authorization", "Bearer " + cashier));
        JsonNode approval = body(post("/api/sales-orders/" + orderId + "/special-delivery")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"exceptionTypes\":[\"FINANCE_BALANCE\"]}"));
        long instanceId = approval.get("instanceId").asLong();
        body(post("/api/sales-orders/special-delivery/" + instanceId + "/approve")
                .header("Authorization", "Bearer " + gm)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"gm ok\"}"));
        body(post("/api/sales-orders/special-delivery/" + instanceId + "/approve")
                .header("Authorization", "Bearer " + gfinance)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"finance ok\"}"));

        JsonNode delivered = body(post("/api/sales-orders/" + orderId + "/deliver")
                .header("Authorization", "Bearer " + sales));
        assertThat(delivered.get("order").get("status").asText()).isEqualTo("DELIVERED");
        assertThat(delivered.get("order").get("paidAmountCents").asLong()).isEqualTo(downCents);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT status FROM fin_receivable WHERE biz_id = ? AND fee_category = 'LOAN_BALANCE'
                """, String.class, orderId)).isEqualTo("UNPAID");
        assertThat(delivered.get("receivables")).hasSize(2);
    }

    @Test
    void expiredLockIsReleasedOnlyWhenNoPendingCashierPayment() throws Exception {
        String sales = login(1001, "sales-a1");
        String keeper = login(1001, "parts-a1");
        String vin = "VIN-LOCK-" + System.nanoTime();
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
                        {"customerId":6001,"vehicleId":%d,"salePriceCents":16000000}
                        """.formatted(vehicleId)));
        long orderId = order.get("id").asLong();
        JsonNode detail = body(get("/api/sales-orders/" + orderId)
                .header("Authorization", "Bearer " + sales));
        long arId = detail.get("receivables").get(0).get("id").asLong();
        body(post("/api/finance/transfers")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"arId":%d,"amountCents":1000000,"voucherNote":"pending"}
                        """.formatted(arId)));
        jdbcTemplate.update("UPDATE veh_vehicle_unit SET lock_expire_at = ? WHERE id = ?",
                Timestamp.valueOf(LocalDateTime.now().minusMinutes(5)), vehicleId);
        releaseExpiredLocks();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM veh_vehicle_unit WHERE id = ?", String.class, vehicleId))
                .isEqualTo("SALES_LOCKED");

        jdbcTemplate.update("UPDATE fin_payment_order SET status = 'REJECTED' WHERE biz_id = ?", orderId);
        releaseExpiredLocks();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM veh_vehicle_unit WHERE id = ?", String.class, vehicleId))
                .isEqualTo("IN_STOCK");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM veh_vehicle_txn WHERE vehicle_unit_id = ? AND txn_type = 'UNLOCK'
                """, Integer.class, vehicleId)).isEqualTo(1);
    }

    @Test
    void vehicleMarginRejectsInvalidPeriodAndNegativeRevenue() throws Exception {
        String sales = login(1001, "sales-a1");
        mockMvc.perform(get("/api/finance/vehicle-margin/5001")
                        .header("Authorization", "Bearer " + sales)
                        .param("revenueCents", "-1")
                        .param("deliveryPeriod", YearMonth.now().toString()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/finance/vehicle-margin/5001")
                        .header("Authorization", "Bearer " + sales)
                        .param("revenueCents", "16000000")
                        .param("deliveryPeriod", "2026-13"))
                .andExpect(status().isBadRequest());
    }

    private String cashier(long storeId) throws Exception {
        return loginAs(1001, "cashier-a1", storeId);
    }

    private String loginAs(long tenantId, String username, long storeId) throws Exception {
        JsonNode body = body(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"tenantId":%d,"username":"%s","password":"%s","storeId":%d}
                        """.formatted(tenantId, username, PASSWORD, storeId)));
        return body.get("token").asText();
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
        return objectMapper.readTree(json).get("data");
    }

    private void releaseExpiredLocks() {
        Object target = org.springframework.aop.framework.AopProxyUtils.getSingletonTarget(vehicleLockScheduler);
        ((VehicleLockScheduler) (target != null ? target : vehicleLockScheduler)).releaseExpiredLocks();
    }
}
