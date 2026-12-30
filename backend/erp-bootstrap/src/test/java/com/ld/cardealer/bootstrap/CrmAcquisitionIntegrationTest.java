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

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class CrmAcquisitionIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void leadAttributionDuplicatePiiAndConversion() throws Exception {
        String admin = login(1001, "admin-a", null);
        String sales = login(1001, "sales-a1", null);
        String gmStore2 = login(1001, "gm-a1", 1102L);

        long channelId = 8103;
        long campaignId = 8201;
        String mobile = "1389999" + String.format("%04d", System.nanoTime() % 10000);

        // Store 1102 lead first
        JsonNode other = body(post("/api/crm/leads")
                .header("Authorization", "Bearer " + gmStore2)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerName":"他店客户","mobile":"%s","channelId":%d,"intentionLevel":"B"}
                        """.formatted(mobile, channelId)));
        assertThat(other.get("lead").get("storeId").asLong()).isEqualTo(1102L);

        // Store 1101 lead -> duplicate candidate present, creation not blocked
        JsonNode created = body(post("/api/crm/leads")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerName":"本店客户","mobile":"%s","channelId":%d,"campaignId":%d,
                         "intentionVehicleSkuId":4001,"intentionLevel":"A"}
                        """.formatted(mobile, channelId, campaignId)));
        long leadId = created.get("lead").get("id").asLong();
        long customerId = created.get("lead").get("customerId").asLong();
        assertThat(created.get("lead").get("status").asText()).isEqualTo("NEW");
        assertThat(created.get("lead").get("isGroupDuplicate").asBoolean()).isTrue();
        assertThat(created.get("maskedMobile").asText()).startsWith("138****");
        assertThat(created.get("duplicates")).isNotEmpty();
        assertThat(created.get("duplicates").get(0).get("maskedMobile").asText()).startsWith("138****");

        // First-touch attribution comes from the first lead (store 1102); later lead only fills blanks
        Map<String, Object> customer = jdbcTemplate.queryForMap("""
                SELECT first_channel_id, first_campaign_id, source_store_id, customer_type
                FROM mst_customer WHERE id = ?
                """, customerId);
        assertThat(((Number) customer.get("first_channel_id")).longValue()).isEqualTo(channelId);
        assertThat(((Number) customer.get("first_campaign_id")).longValue()).isEqualTo(campaignId);
        assertThat(((Number) customer.get("source_store_id")).longValue()).isEqualTo(1102L);
        assertThat(customer.get("customer_type")).isEqualTo("INDIVIDUAL");

        // Follow-up advances to FOLLOWING then TEST_DRIVEN
        body(post("/api/crm/leads/" + leadId + "/follow-ups")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"followType":"PHONE","content":"首次电话沟通"}
                        """));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM crm_lead WHERE id = ?", String.class, leadId))
                .isEqualTo("FOLLOWING");
        body(post("/api/crm/leads/" + leadId + "/follow-ups")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"followType":"TEST_DRIVE","content":"到店试驾"}
                        """));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM crm_lead WHERE id = ?", String.class, leadId))
                .isEqualTo("TEST_DRIVEN");

        // Masked list, PII reveal audit
        JsonNode list = body(get("/api/crm/leads?keyword=" + mobile)
                .header("Authorization", "Bearer " + sales));
        assertThat(list.get("total").asLong()).isEqualTo(1);
        assertThat(list.get("items")).hasSize(1);
        assertThat(list.get("items").get(0).get("maskedMobile").asText()).startsWith("138****");
        org.springframework.test.web.servlet.MvcResult leadExport = mockMvc.perform(
                        get("/api/crm/leads/export?keyword=" + mobile)
                                .header("Authorization", "Bearer " + sales))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.request()
                        .asyncStarted())
                .andReturn();
        String exportCsv = new String(mockMvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                .asyncDispatch(leadExport))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray(),
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(exportCsv).startsWith("\uFEFF线索编号,客户姓名,手机号")
                .contains("本店客户", "138****")
                .doesNotContain(mobile);
        JsonNode pii = body(get("/api/crm/leads/" + leadId + "/pii")
                .header("Authorization", "Bearer " + sales));
        assertThat(pii.get("mobile").asText()).isEqualTo(mobile);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log
                WHERE tenant_id = 1001 AND category = 'SENSITIVE_READ' AND action = 'CRM_LEAD_PII_REVEALED'
                  AND target_id = ?
                """, Integer.class, leadId)).isEqualTo(1);

        // Master customers list is masked
        JsonNode customers = body(get("/api/master/customers")
                .header("Authorization", "Bearer " + sales));
        assertThat(customers).allMatch(node -> !node.get("mobile").asText().matches("\\d{11}"));

        // Convert lead by creating a sales order against a freshly inbound vehicle
        String keeper = login(1001, "parts-a1", null);
        String vin = "VIN-CRM-E2E-" + System.nanoTime();
        JsonNode inbound = body(post("/api/purchases/inbound")
                .header("Authorization", "Bearer " + keeper)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"vin":"%s","vehicleSkuId":4001,"purchasePriceCents":18000000}
                        """.formatted(vin)));
        long vehicleId = inbound.get("id").asLong();
        JsonNode order = body(post("/api/sales-orders")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerId":%d,"vehicleId":%d,"salePriceCents":20000000,"leadId":%d}
                        """.formatted(customerId, vehicleId, leadId)));
        long orderId = order.get("id").asLong();
        Map<String, Object> orderRow = jdbcTemplate.queryForMap("""
                SELECT lead_id, source_channel_id, source_campaign_id FROM sal_order WHERE id = ?
                """, orderId);
        assertThat(((Number) orderRow.get("lead_id")).longValue()).isEqualTo(leadId);
        assertThat(((Number) orderRow.get("source_channel_id")).longValue()).isEqualTo(channelId);
        assertThat(((Number) orderRow.get("source_campaign_id")).longValue()).isEqualTo(campaignId);
        Map<String, Object> leadRow = jdbcTemplate.queryForMap(
                "SELECT status, converted_order_id FROM crm_lead WHERE id = ?", leadId);
        assertThat(leadRow.get("status")).isEqualTo("ORDERED");
        assertThat(((Number) leadRow.get("converted_order_id")).longValue()).isEqualTo(orderId);

        // Second conversion rejected
        mockMvc.perform(post("/api/sales-orders")
                        .header("Authorization", "Bearer " + sales)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId":%d,"vehicleId":%d,"salePriceCents":20000000,"leadId":%d}
                                """.formatted(customerId, vehicleId, leadId)))
                .andExpect(status().isConflict());

        // ROI row for campaign includes lead and delivered order counts only after delivery, so just verify CPL math now
        JsonNode roi = body(get("/api/crm/roi?campaignId=" + campaignId)
                .header("Authorization", "Bearer " + admin));
        assertThat(roi).isNotEmpty();
        JsonNode campaignRow = roi.get(0);
        assertThat(campaignRow.get("leadCount").asLong()).isGreaterThanOrEqualTo(1);
        long cost = campaignRow.get("actualCostCents").asLong();
        long leads = campaignRow.get("leadCount").asLong();
        assertThat(campaignRow.get("cplCents").asLong()).isEqualTo(cost / leads);
    }

    private String login(long tenantId, String username, Long storeId) throws Exception {
        String store = storeId == null ? "" : ",\"storeId\":\"" + storeId + "\"";
        JsonNode body = body(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"tenantId":%d,"username":"%s","password":"%s"%s}
                        """.formatted(tenantId, username, PASSWORD, store)));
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
