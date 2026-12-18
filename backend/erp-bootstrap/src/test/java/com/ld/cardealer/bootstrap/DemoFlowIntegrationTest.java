package com.ld.cardealer.bootstrap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class DemoFlowIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void tenantBoundaryAndTransferReview() throws Exception {
        String sales = login(1001, "sales-a1");
        String cashier = login(1001, "cashier-a1");
        String tenantB = login(1002, "sales-b1");

        JsonNode tenantAStock = body(get("/api/vehicles").header("Authorization", "Bearer " + sales));
        assertThat(tenantAStock).allMatch(node -> node.get("vin").asText().startsWith("VIN-A"));

        JsonNode tenantBStock = body(get("/api/vehicles").header("Authorization", "Bearer " + tenantB));
        assertThat(tenantBStock).allMatch(node -> node.get("vin").asText().startsWith("VIN-B"));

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
