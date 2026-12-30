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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class AftersalesDocumentQueryIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void workOrderListPaginatesFiltersAndSummarizes() throws Exception {
        String advisor = login(1001, "sa-a1");
        JsonNode page = body(get("/api/aftersales/work-orders")
                .header("Authorization", "Bearer " + advisor)
                .param("page", "1")
                .param("size", "2")
                .param("status", "CLOSED")
                .param("orderType", "MAINTENANCE")
                .param("keyword", "WO-")
                .param("timeField", "createdAt")
                .param("startDate", "2026-01-01")
                .param("endDate", "2027-12-31"));
        assertThat(page.get("page").asInt()).isEqualTo(1);
        assertThat(page.get("size").asInt()).isEqualTo(2);
        assertThat(page.get("total").asLong()).isGreaterThanOrEqualTo(0L);
        assertThat(page.get("items").isArray()).isTrue();
        assertThat(page.get("items").size()).isLessThanOrEqualTo(2);
        assertThat(page.get("summary").get("totalCount").asLong()).isEqualTo(page.get("total").asLong());
        assertThat(page.get("summary").has("receivableTotalCents")).isTrue();
        assertThat(page.get("summary").has("paidTotalCents")).isTrue();

        mockMvc.perform(get("/api/aftersales/work-orders")
                        .header("Authorization", "Bearer " + advisor)
                        .param("status", "NOT_A_STATUS"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/aftersales/work-orders")
                        .header("Authorization", "Bearer " + advisor)
                        .param("size", "101"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void workOrderExportMasksMobileAndHidesPartCostWithoutPermission() throws Exception {
        String admin = login(1001, "admin-a");
        String advisor = login(1001, "sa-a1");
        MvcResult adminStarted = mockMvc.perform(get("/api/aftersales/work-orders/export")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andReturn();
        MvcResult adminCsv = mockMvc.perform(asyncDispatch(adminStarted))
                .andExpect(status().isOk())
                .andReturn();
        String adminText = new String(adminCsv.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(adminText).startsWith("\uFEFF");
        assertThat(adminText).contains("配件成本(元)");
        assertThat(adminText).doesNotContain("13812345678");
        assertThat(adminText).contains("WO-");
        assertThat(adminText).contains("138****");
        assertThat(adminCsv.getResponse().getHeader("Content-Type")).contains("text/csv");

        MvcResult advisorStarted = mockMvc.perform(get("/api/aftersales/work-orders/export")
                        .header("Authorization", "Bearer " + advisor))
                .andExpect(status().isOk())
                .andReturn();
        MvcResult advisorCsv = mockMvc.perform(asyncDispatch(advisorStarted))
                .andExpect(status().isOk())
                .andReturn();
        String advisorText = new String(advisorCsv.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(advisorText).doesNotContain("配件成本(元)");

        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log
                WHERE tenant_id = 1001 AND action = 'EXPORT' AND target_type = 'AFT_WORK_ORDER'
                """, Integer.class)).isGreaterThanOrEqualTo(2);
    }

    @Test
    void emptyExportReturnsBadRequest() throws Exception {
        String advisor = login(1001, "sa-a1");
        mockMvc.perform(get("/api/aftersales/receptions/export")
                        .header("Authorization", "Bearer " + advisor)
                        .param("keyword", "NO-SUCH-RECEPTION-ANYWHERE"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void receptionPurchaseTransferAndStocktakeListsReturnPageResult() throws Exception {
        String keeper = login(1001, "parts-a1");
        String advisor = login(1001, "sa-a1");

        JsonNode receptions = body(get("/api/aftersales/receptions")
                .header("Authorization", "Bearer " + advisor)
                .param("page", "1").param("size", "10"));
        assertThat(receptions.get("items").isArray()).isTrue();
        assertThat(receptions.get("total").asLong()).isGreaterThanOrEqualTo(0L);
        assertThat(receptions.has("summary")).isFalse();

        JsonNode purchases = body(get("/api/aftersales/purchase-orders")
                .header("Authorization", "Bearer " + login(1001, "parts-a2"))
                .header("X-Store-Id", "1102")
                .param("page", "1").param("size", "10")
                .param("status", "DRAFT"));
        assertThat(purchases.get("items").isArray()).isTrue();
        assertThat(purchases.get("summary").get("totalCount").asLong())
                .isEqualTo(purchases.get("total").asLong());
        assertThat(purchases.get("summary").has("totalAmountCents")).isTrue();

        JsonNode transfers = body(get("/api/aftersales/transfers")
                .header("Authorization", "Bearer " + login(1001, "parts-a2"))
                .header("X-Store-Id", "1102")
                .param("page", "1").param("size", "10")
                .param("direction", "OUT"));
        assertThat(transfers.get("items").isArray()).isTrue();
        assertThat(transfers.get("summary").has("totalCostCents")).isTrue();

        mockMvc.perform(get("/api/aftersales/transfers")
                        .header("Authorization", "Bearer " + keeper)
                        .param("direction", "SIDEWAYS"))
                .andExpect(status().isBadRequest());

        JsonNode stocktakes = body(get("/api/aftersales/stocktakes")
                .header("Authorization", "Bearer " + keeper)
                .header("X-Store-Id", "1101")
                .param("page", "1").param("size", "10"));
        assertThat(stocktakes.get("items").isArray()).isTrue();
        assertThat(stocktakes.has("summary")).isFalse();
    }

    @Test
    void purchaseExportHidesCostForNonCostRole() throws Exception {
        String keeper = login(1001, "parts-a1");
        body(post("/api/aftersales/purchase-orders")
                .header("Authorization", "Bearer " + keeper)
                .header("X-Store-Id", "1101")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"purchaseScope":"STORE","targetStoreId":1101,"settlementOwner":"TARGET_STORE",
                         "supplierId":6201,"warehouseId":5501,"freightCents":0,
                         "items":[{"partSkuId":4301,"qty":1,"taxRate":0.13,
                                   "taxIncludedPriceCents":11300,"taxExcludedPriceCents":10000}]}
                        """));
        String sales = login(1001, "sa-a1");
        MvcResult started = mockMvc.perform(get("/api/aftersales/purchase-orders/export")
                        .header("Authorization", "Bearer " + sales))
                .andExpect(status().isOk())
                .andReturn();
        MvcResult result = mockMvc.perform(asyncDispatch(started))
                .andExpect(status().isOk())
                .andReturn();
        String csv = new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(csv).doesNotContain("不含税成本(元)");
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
