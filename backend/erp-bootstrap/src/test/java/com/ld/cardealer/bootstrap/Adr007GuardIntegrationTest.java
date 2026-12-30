package com.ld.cardealer.bootstrap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.infra.period.PeriodPolicy;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.YearMonth;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class Adr007GuardIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PeriodPolicy periodPolicy;

    @Test
    void deliveryRequiresSignedContractAndCertificateHandling() throws Exception {
        String sales = login(1001, "sales-a1");
        String keeper = login(1001, "parts-a1");
        String advisor = login(1001, "sa-a1");
        String cashier = login(1001, "cashier-a1");

        String vin = "VIN-GUARD-" + System.nanoTime();
        JsonNode inbound = body(post("/api/purchases/inbound")
                .header("Authorization", "Bearer " + keeper)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"vin\":\"%s\",\"vehicleSkuId\":4001,\"purchasePriceCents\":14500000}"
                        .formatted(vin)));
        long vehicleId = inbound.get("id").asLong();

        JsonNode order = body(post("/api/sales-orders")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"customerId\":6001,\"vehicleId\":%d,\"salePriceCents\":16000000}"
                        .formatted(vehicleId)));
        long orderId = order.get("id").asLong();
        body(post("/api/vehicles/" + vehicleId + "/pdi?status=PASSED")
                .header("Authorization", "Bearer " + advisor));

        jdbcTemplate.update("DELETE FROM ext_esign_contract WHERE tenant_id = 1001 AND biz_type = 'VEHICLE_SALES' AND biz_id = ?", orderId);
        mockMvc.perform(post("/api/sales-orders/" + orderId + "/deliver")
                        .header("Authorization", "Bearer " + sales))
                .andExpect(status().isConflict());

        long arId = jdbcTemplate.queryForObject(
                "SELECT id FROM fin_receivable WHERE biz_id = ? AND fee_category = 'BALANCE'", Long.class, orderId);
        JsonNode transfer = body(post("/api/finance/transfers")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"arId\":%d,\"amountCents\":16000000,\"voucherNote\":\"guard\"}".formatted(arId)));
        body(post("/api/finance/payments/" + transfer.get("id").asLong() + "/confirm")
                .header("Authorization", "Bearer " + cashier));

        mockMvc.perform(post("/api/sales-orders/" + orderId + "/deliver")
                        .header("Authorization", "Bearer " + sales))
                .andExpect(status().isConflict());

        jdbcTemplate.update("""
                INSERT INTO ext_esign_contract
                (id, tenant_id, store_id, contract_no, contract_type, biz_type, biz_id,
                 provider, sign_status, signed_at, created_at)
                VALUES (?, 1001, 1101, ?, 'MAIN', 'VEHICLE_SALES', ?, 'DEMO_ESIGN', 'SIGNED', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, System.nanoTime(), "GUARD-" + orderId, orderId);

        jdbcTemplate.update("UPDATE veh_vehicle_unit SET cert_status = 'PLEDGED' WHERE id = ?", vehicleId);
        mockMvc.perform(post("/api/sales-orders/" + orderId + "/deliver")
                        .header("Authorization", "Bearer " + sales))
                .andExpect(status().isConflict());

        JsonNode approval = body(post("/api/sales-orders/" + orderId + "/special-delivery")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"exceptionTypes\":[\"CERT_DEFERRED\"]}"));
        long instanceId = approval.get("instanceId").asLong();
        String gm = login(1001, "gm-a1");
        String gfinance = login(1001, "gfinance-a");

        mockMvc.perform(post("/api/sales-orders/special-delivery/" + instanceId + "/approve")
                        .header("Authorization", "Bearer " + sales)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\":\"try\"}"))
                .andExpect(status().isForbidden());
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
        assertThat(delivered.get("vehicle").get("certStatus").asText()).isEqualTo("PLEDGED");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT certificate_handed_over FROM sal_delivery_record WHERE order_id = ?",
                Boolean.class, orderId)).isFalse();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT delivery_approval_id FROM sal_delivery_record WHERE order_id = ?",
                Long.class, orderId)).isEqualTo(instanceId);

        body(post("/api/vehicles/" + vehicleId + "/certificate/redeem")
                .header("Authorization", "Bearer " + cashier));
        body(post("/api/vehicles/" + vehicleId + "/certificate/handover")
                .header("Authorization", "Bearer " + cashier));
        assertThat(jdbcTemplate.queryForObject("SELECT cert_status FROM veh_vehicle_unit WHERE id = ?",
                String.class, vehicleId)).isEqualTo("HANDED_OVER");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT certificate_handed_over FROM sal_delivery_record WHERE order_id = ?",
                Boolean.class, orderId)).isTrue();
    }

    @Test
    void specialDeliveryCannotBeBypassedAndFinanceBalanceStaysUnpaid() throws Exception {
        String sales = login(1001, "sales-a1");
        String keeper = login(1001, "parts-a1");
        String advisor = login(1001, "sa-a1");
        String cashier = login(1001, "cashier-a1");
        String gm = login(1001, "gm-a1");
        String gfinance = login(1001, "gfinance-a");

        String vin = "VIN-FIN-" + System.nanoTime();
        JsonNode inbound = body(post("/api/purchases/inbound")
                .header("Authorization", "Bearer " + keeper)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"vin\":\"%s\",\"vehicleSkuId\":4001,\"purchasePriceCents\":14500000}"
                        .formatted(vin)));
        long vehicleId = inbound.get("id").asLong();
        JsonNode order = body(post("/api/sales-orders")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerId":6001,"vehicleId":%d,"salePriceCents":16000000,
                         "paymentMethod":"FINANCE","financeApprovalFileId":99991}
                        """.formatted(vehicleId)));
        long orderId = order.get("id").asLong();
        body(post("/api/vehicles/" + vehicleId + "/pdi?status=PASSED").header("Authorization", "Bearer " + advisor));

        mockMvc.perform(post("/api/sales-orders/" + orderId + "/deliver")
                        .header("Authorization", "Bearer " + sales))
                .andExpect(status().isConflict());

        long downId = jdbcTemplate.queryForObject("""
                SELECT id FROM fin_receivable WHERE biz_id = ? AND fee_category = 'DOWN_PAYMENT'
                """, Long.class, orderId);
        long downCents = jdbcTemplate.queryForObject(
                "SELECT receivable_cents FROM fin_receivable WHERE id = ?", Long.class, downId);
        JsonNode transfer = body(post("/api/finance/transfers")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"arId\":%d,\"amountCents\":%d,\"voucherNote\":\"down\"}".formatted(downId, downCents)));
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
        assertThat(jdbcTemplate.queryForObject("""
                SELECT status FROM fin_receivable WHERE biz_id = ? AND fee_category = 'LOAN_BALANCE'
                """, String.class, orderId)).isEqualTo("UNPAID");
        assertThat(delivered.get("margin").get("dynamicGrossMarginCents").asLong()).isEqualTo(1500000L);
    }

    @Test
    void accountingPeriodGuardAndMarginAreEnforced() throws Exception {
        String sales = login(1001, "sales-a1");
        String keeper = login(1001, "parts-a1");
        String gfinance = login(1001, "gfinance-a");

        TenantContext.CurrentUser storeUser = new TenantContext.CurrentUser(
                1001, 3002, "李销售", 1101, java.util.List.of("SALES_CONSULTANT"),
                "STORE", "HUMAN", null);
        TenantContext.set(storeUser);
        try {
            assertThat(periodPolicy.inspect(1101, "2026-11")).isEqualTo(PeriodPolicy.PeriodState.CLOSED);
            assertThat(periodPolicy.inspect(1101, "2026-12")).isEqualTo(PeriodPolicy.PeriodState.OPEN);
            assertThat(periodPolicy.inspect(1101, "2099-01")).isNull();
        } finally {
            TenantContext.clear();
        }

        mockMvc.perform(post("/api/finance/accounting-periods/2026-12/close")
                        .header("Authorization", "Bearer " + sales))
                .andExpect(status().isForbidden());

        String vin = "VIN-PERIOD-" + System.nanoTime();
        JsonNode inbound = body(post("/api/purchases/inbound")
                .header("Authorization", "Bearer " + keeper)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"vin\":\"%s\",\"vehicleSkuId\":4001,\"purchasePriceCents\":14500000}"
                        .formatted(vin)));
        long vehicleId = inbound.get("id").asLong();

        body(post("/api/finance/accounting-periods/2026-12/close")
                .header("Authorization", "Bearer " + gfinance));
        mockMvc.perform(post("/api/purchases/inbound")
                        .header("Authorization", "Bearer " + keeper)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vin\":\"%s\",\"vehicleSkuId\":4001,\"purchasePriceCents\":14500000}"
                                .formatted("VIN-CLOSED-" + System.nanoTime())))
                .andExpect(status().isConflict());

        JsonNode reopen = body(post("/api/finance/accounting-periods/2026-12/reopen")
                .header("Authorization", "Bearer " + gfinance)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"test reopen\"}"));
        long reopenApprovalId = reopen.get("reopenApprovalId").asLong();
        assertThat(jdbcTemplate.queryForObject("""
                SELECT status FROM fin_accounting_period
                WHERE tenant_id = 1001 AND store_id = 1101 AND period_month = '2026-12'
                """, String.class)).isEqualTo("CLOSED");
        mockMvc.perform(post("/api/approvals/" + reopenApprovalId + "/approve")
                        .header("Authorization", "Bearer " + sales)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\":\"sales cannot approve reopen\"}"))
                .andExpect(status().isForbidden());
        body(post("/api/approvals/" + reopenApprovalId + "/approve")
                .header("Authorization", "Bearer " + gfinance)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"approve reopen\"}"));
        assertThat(jdbcTemplate.queryForObject("""
                SELECT status FROM fin_accounting_period
                WHERE tenant_id = 1001 AND store_id = 1101 AND period_month = '2026-12'
                """, String.class)).isEqualTo("REOPENED");
        body(post("/api/purchases/inbound")
                .header("Authorization", "Bearer " + keeper)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"vin\":\"%s\",\"vehicleSkuId\":4001,\"purchasePriceCents\":14500000}"
                        .formatted("VIN-REOPEN-" + System.nanoTime())));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_audit_log WHERE action = 'RECORD_REOPENED_WRITE' OR action = 'PERIOD_REOPENED_WRITE'",
                Integer.class)).isGreaterThan(0);

        JsonNode margin = body(get("/api/finance/vehicle-margin/" + vehicleId)
                .header("Authorization", "Bearer " + sales)
                .param("revenueCents", "16000000")
                .param("deliveryPeriod", YearMonth.now().toString()));
        assertThat(margin.get("deliverySnapshotCostCents").asLong()).isEqualTo(14500000L);
        jdbcTemplate.update("""
                INSERT INTO fin_vehicle_cost_item
                (id, tenant_id, store_id, vehicle_unit_id, vin, cost_type, direction, amount_cents,
                 biz_occurred_at, accounting_period, biz_type, biz_id, remark, created_at)
                VALUES (?, 1001, 1101, 5001, 'VIN-LYNKCO-03-001', 'OEM_REBATE', 'DEDUCT', 500000,
                        CURRENT_TIMESTAMP, '2027-01', 'REBATE', 99001, '跨期返利测试', CURRENT_TIMESTAMP)
                """, System.nanoTime());
        JsonNode rebateMargin = body(get("/api/finance/vehicle-margin/5001")
                .header("Authorization", "Bearer " + sales)
                .param("revenueCents", "16000000")
                .param("deliveryPeriod", YearMonth.now().toString()));
        assertThat(rebateMargin.get("dynamicGrossMarginCents").asLong()).isEqualTo(2500000L);
        assertThat(rebateMargin.get("snapshotGrossMarginCents").asLong()).isEqualTo(2000000L);
    }

    @Test
    void storeBrandAuthorizationIsEnforcedAndAuditCanRepresentAgent() throws Exception {
        String admin = login(1001, "admin-a");
        mockMvc.perform(post("/api/purchases/inbound")
                        .header("Authorization", "Bearer " + admin)
                        .header("X-Store-Id", "1102")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vin\":\"VIN-UNAUTH-1\",\"vehicleSkuId\":4005,\"purchasePriceCents\":31000000}"))
                .andExpect(status().isForbidden());

        TenantContext.CurrentUser agent = new TenantContext.CurrentUser(
                1001, 3002, "李销售", 1101, java.util.List.of("SALES_CONSULTANT"),
                "STORE", "AGENT", 3002L);
        TenantContext.set(agent);
        try {
            new com.ld.cardealer.infra.audit.AuditService(jdbcTemplate).record(
                    "WRITE", "AGENT_TEST", "SALES_ORDER", 1L, "SO-1", "VIN-TEST",
                    "agent delegation test", "SUCCESS");
        } finally {
            TenantContext.clear();
        }
        assertThat(jdbcTemplate.queryForObject("""
                SELECT actor_type FROM sys_audit_log WHERE action = 'AGENT_TEST'
                """, String.class)).isEqualTo("AGENT");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT delegated_by_user_id FROM sys_audit_log WHERE action = 'AGENT_TEST'
                """, Long.class)).isEqualTo(3002L);
    }

    private String login(long tenantId, String username) throws Exception {
        JsonNode body = body(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"tenantId\":%d,\"username\":\"%s\",\"password\":\"%s\"}"
                        .formatted(tenantId, username, PASSWORD)));
        return body.get("token").asText();
    }

    private JsonNode body(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder builder)
            throws Exception {
        String json = mockMvc.perform(builder)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).get("data");
    }
}
