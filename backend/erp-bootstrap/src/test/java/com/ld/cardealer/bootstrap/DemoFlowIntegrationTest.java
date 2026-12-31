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

import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class DemoFlowIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void tenantBoundaryAndTransferReview() throws Exception {
        String sales = login(1001, "sales-a1");
        String cashier = login(1001, "cashier-a1");
        String tenantB = login(1002, "sales-b1");

        JsonNode tenantAStock = body(get("/api/vehicles").header("Authorization", "Bearer " + sales));
        assertThat(tenantAStock).allMatch(node -> node.get("vin").asText().startsWith("VIN-"));
        assertThat(tenantAStock).allMatch(node -> node.hasNonNull("vehicleSkuId")
                && node.hasNonNull("certStatus"));

        JsonNode tenantBStock = body(get("/api/vehicles").header("Authorization", "Bearer " + tenantB));
        assertThat(tenantBStock).allMatch(node -> node.get("vin").asText().startsWith("VIN-LYNKCO-08")
                || node.get("vin").asText().startsWith("VIN-B1-"));

        JsonNode order = body(post("/api/sales-orders")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerId":6001,"vehicleId":5001,"salePriceCents":20000000}
                        """));
        long orderId = order.get("id").asLong();
        JsonNode detail = body(get("/api/sales-orders/" + orderId)
                .header("Authorization", "Bearer " + sales));
        long arId = detail.get("receivables").get(0).get("id").asLong();

        JsonNode transfer = body(post("/api/finance/transfers")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"arId":%d,"amountCents":20000000,"voucherNote":"test slip"}
                        """.formatted(arId)));
        assertThat(transfer.get("status").asText()).isEqualTo("PENDING_CASHIER_CONFIRM");
        long paymentId = transfer.get("id").asLong();

        JsonNode afterSubmit = body(get("/api/sales-orders/" + orderId)
                .header("Authorization", "Bearer " + sales));
        assertThat(afterSubmit.get("receivables").get(0).get("receivedCents").asLong()).isZero();

        mockMvc.perform(post("/api/finance/payments/" + paymentId + "/confirm")
                        .header("Authorization", "Bearer " + sales))
                .andExpect(status().isForbidden());

        body(post("/api/finance/payments/" + paymentId + "/confirm")
                .header("Authorization", "Bearer " + cashier));
        JsonNode confirmed = body(get("/api/sales-orders/" + orderId)
                .header("Authorization", "Bearer " + sales));
        assertThat(confirmed.get("order").get("status").asText()).isEqualTo("FULL_PAID");
        assertThat(confirmed.get("receivables").get(0).get("status").asText()).isEqualTo("PAID");

        mockMvc.perform(post("/api/sales-orders/" + orderId + "/deliver")
                        .header("Authorization", "Bearer " + sales))
                .andExpect(status().isConflict());
    }

    @Test
    void inboundDeliveryPersistsCatalogSnapshotsAndAccountingPeriods() throws Exception {
        String sales = login(1001, "sales-a1");
        String keeper = login(1001, "parts-a1");
        String advisor = login(1001, "sa-a1");
        String cashier = login(1001, "cashier-a1");

        JsonNode skus = body(get("/api/master/vehicle-skus").header("Authorization", "Bearer " + sales));
        assertThat(skus).anyMatch(node -> node.get("id").asLong() == 4001
                && "LYNKCO-03-2026".equals(node.get("skuCode").asText())
                && "领克 03 2026 2.0TD 劲Pro".equals(node.get("skuName").asText()));

        String vin = "VIN-INIT-" + System.nanoTime();
        JsonNode inbound = body(post("/api/purchases/inbound")
                .header("Authorization", "Bearer " + keeper)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"vin":"%s","vehicleSkuId":4001,"purchasePriceCents":18000000}
                        """.formatted(vin)));
        long vehicleId = inbound.get("id").asLong();
        assertThat(inbound.get("vehicleSkuId").asLong()).isEqualTo(4001);
        assertThat(inbound.get("certStatus").asText()).isEqualTo("IN_STORE");
        assertThat(inbound.get("status").asText()).isEqualTo("IN_STOCK");

        JsonNode order = body(post("/api/sales-orders")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerId":6002,"vehicleId":%d,"salePriceCents":20000000}
                        """.formatted(vehicleId)));
        long orderId = order.get("id").asLong();
        body(post("/api/vehicles/" + vehicleId + "/pdi?status=PASSED")
                .header("Authorization", "Bearer " + advisor));

        JsonNode detail = body(get("/api/sales-orders/" + orderId)
                .header("Authorization", "Bearer " + sales));
        long arId = detail.get("receivables").get(0).get("id").asLong();
        JsonNode transfer = body(post("/api/finance/transfers")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"arId":%d,"amountCents":20000000,"voucherNote":"init flow"}
                        """.formatted(arId)));
        body(post("/api/finance/payments/" + transfer.get("id").asLong() + "/confirm")
                .header("Authorization", "Bearer " + cashier));

        JsonNode delivered = body(post("/api/sales-orders/" + orderId + "/deliver")
                .header("Authorization", "Bearer " + sales));
        assertThat(delivered.get("order").get("status").asText()).isEqualTo("DELIVERED");
        assertThat(delivered.get("vehicle").get("certStatus").asText()).isEqualTo("HANDED_OVER");

        String period = YearMonth.now().toString();
        var delivery = jdbcTemplate.queryForMap("""
                SELECT accounting_period, certificate_handed_over, delivery_approval_id
                FROM sal_delivery_record WHERE tenant_id = 1001 AND order_id = ?
                """, orderId);
        assertThat(delivery.get("accounting_period")).isEqualTo(period);
        assertThat(delivery.get("certificate_handed_over")).isEqualTo(true);
        assertThat(delivery.get("delivery_approval_id")).isNull();

        var customerVehicle = jdbcTemplate.queryForMap("""
                SELECT vehicle_sku_id, brand_name, model_name, source_type, sold_order_id
                FROM mst_customer_vehicle WHERE tenant_id = 1001 AND vin = ?
                """, vin);
        assertThat(((Number) customerVehicle.get("vehicle_sku_id")).longValue()).isEqualTo(4001L);
        assertThat(customerVehicle.get("brand_name")).isEqualTo("领克");
        assertThat(customerVehicle.get("model_name")).isEqualTo("领克 03 2026 2.0TD 劲Pro");
        assertThat(customerVehicle.get("source_type")).isEqualTo("SELF_SOLD");
        assertThat(((Number) customerVehicle.get("sold_order_id")).longValue()).isEqualTo(orderId);

        String txnPeriod = jdbcTemplate.queryForObject("""
                SELECT accounting_period FROM fin_payment_txn
                WHERE tenant_id = 1001 AND ar_id = ?
                """, String.class, arId);
        assertThat(txnPeriod).isEqualTo(period);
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
}
