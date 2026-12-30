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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class VehicleSalesDocumentQueryIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void purchaseListPaginatesFiltersAndHidesSummaryAmountWithoutCostPermission() throws Exception {
        String keeper = login(1001, "parts-a1");
        String gm = login(1001, "gm-a1");
        String sales = login(1001, "sales-a1");
        String supplier = "查询测试供应商-" + System.nanoTime();
        String vin = "VIN-Q-PO-" + System.nanoTime();
        JsonNode created = body(post("/api/purchases/orders")
                .header("Authorization", "Bearer " + keeper)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"supplierName":"%s","items":[
                          {"vin":"%s","vehicleSkuId":4001,"unitPriceCents":14500000}
                        ]}
                        """.formatted(supplier, vin)));
        long poId = created.get("order").get("id").asLong();
        String poNo = created.get("order").get("poNo").asText();

        JsonNode gmPage = body(get("/api/purchases")
                .header("Authorization", "Bearer " + gm)
                .param("page", "1")
                .param("size", "10")
                .param("status", "DRAFT")
                .param("keyword", supplier)
                .param("timeField", "createdAt")
                .param("startDate", "2026-01-01")
                .param("endDate", "2027-12-31"));
        assertThat(gmPage.get("total").asLong()).isEqualTo(1L);
        assertThat(gmPage.get("page").asInt()).isEqualTo(1);
        assertThat(gmPage.get("size").asInt()).isEqualTo(10);
        assertThat(gmPage.get("items").get(0).get("poNo").asText()).isEqualTo(poNo);
        assertThat(gmPage.get("summary").get("totalCount").asLong()).isEqualTo(1L);
        assertThat(gmPage.get("summary").get("totalAmountCents").asText()).isEqualTo("14500000");

        JsonNode noCostPage = body(get("/api/purchases")
                .header("Authorization", "Bearer " + sales)
                .param("status", "DRAFT")
                .param("keyword", supplier));
        assertThat(noCostPage.get("summary").get("totalCount").asLong()).isEqualTo(1L);
        assertThat(noCostPage.get("summary").has("totalAmountCents")).isFalse();

        mockMvc.perform(get("/api/purchases")
                        .header("Authorization", "Bearer " + gm)
                        .param("status", "NOT_A_STATUS"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/purchases")
                        .header("Authorization", "Bearer " + gm)
                        .param("size", "101"))
                .andExpect(status().isBadRequest());

        String gmCsv = exportCsv(get("/api/purchases/export")
                .header("Authorization", "Bearer " + gm)
                .param("keyword", supplier));
        assertThat(gmCsv).startsWith("\uFEFF");
        assertThat(gmCsv).contains("采购总额(元)", poNo, "145000.00");

        String salesCsv = exportCsv(get("/api/purchases/export")
                .header("Authorization", "Bearer " + sales)
                .param("keyword", supplier));
        assertThat(salesCsv).contains(poNo);
        assertThat(salesCsv).doesNotContain("采购总额(元)", "145000.00");

        mockMvc.perform(get("/api/purchases/export")
                        .header("Authorization", "Bearer " + gm)
                        .param("keyword", "NO-SUCH-PURCHASE-XYZ"))
                .andExpect(status().isBadRequest());
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log
                WHERE tenant_id = 1001 AND action = 'EXPORT' AND target_type = 'VEH_PURCHASE_ORDER'
                """, Integer.class)).isGreaterThanOrEqualTo(2);
        assertThat(poId).isPositive();
    }

    @Test
    void transferListFiltersByDirectionKeywordAndSummaryCostPermission() throws Exception {
        String keeper = login(1001, "parts-a1");
        String keeperA2 = login(1001, "parts-a2");
        String gm = login(1001, "gm-a1");
        String vin = "VIN-Q-TR-" + System.nanoTime();
        body(post("/api/purchases/inbound")
                .header("Authorization", "Bearer " + keeper)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"vin":"%s","vehicleSkuId":4001,"purchasePriceCents":14500000}
                        """.formatted(vin)));
        JsonNode created = body(post("/api/vehicle-operations/transfers")
                .header("Authorization", "Bearer " + keeper)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"toStoreId":1102,"vehicleUnitIds":[%d]}
                        """.formatted(vehicleIdByVin(vin))));
        String transferNo = created.get("order").get("transferNo").asText();

        JsonNode outPage = body(get("/api/vehicle-operations/transfers")
                .header("Authorization", "Bearer " + gm)
                .param("page", "1")
                .param("size", "10")
                .param("direction", "OUT")
                .param("status", "DRAFT")
                .param("keyword", vin));
        assertThat(outPage.get("total").asLong()).isEqualTo(1L);
        assertThat(outPage.get("items").get(0).get("transferNo").asText()).isEqualTo(transferNo);
        assertThat(outPage.get("summary").get("totalCount").asLong()).isEqualTo(1L);
        assertThat(outPage.get("summary").get("totalCostCents").asText()).isEqualTo("14500000");

        JsonNode inPage = body(get("/api/vehicle-operations/transfers")
                .header("Authorization", "Bearer " + gm)
                .param("direction", "IN")
                .param("keyword", vin));
        assertThat(inPage.get("total").asLong()).isZero();

        JsonNode inboundStorePage = body(get("/api/vehicle-operations/transfers")
                .header("Authorization", "Bearer " + keeperA2)
                .param("direction", "IN")
                .param("keyword", vin));
        assertThat(inboundStorePage.get("total").asLong()).isEqualTo(1L);
        assertThat(inboundStorePage.get("summary").has("totalCostCents")).isFalse();

        mockMvc.perform(get("/api/vehicle-operations/transfers")
                        .header("Authorization", "Bearer " + gm)
                        .param("direction", "SIDEWAYS"))
                .andExpect(status().isBadRequest());

        String gmCsv = exportCsv(get("/api/vehicle-operations/transfers/export")
                .header("Authorization", "Bearer " + gm)
                .param("keyword", vin));
        assertThat(gmCsv).contains("调拨成本(元)", transferNo, "145000.00");
        String keeperCsv = exportCsv(get("/api/vehicle-operations/transfers/export")
                .header("Authorization", "Bearer " + keeper)
                .param("keyword", vin));
        assertThat(keeperCsv).contains(transferNo);
        assertThat(keeperCsv).doesNotContain("调拨成本(元)");
    }

    @Test
    void stocktakeListFiltersByStatusKeywordAndExportsCsv() throws Exception {
        String keeper = login(1001, "parts-a1");
        JsonNode created = body(post("/api/vehicle-operations/stocktakes")
                .header("Authorization", "Bearer " + keeper));
        String stocktakeNo = created.get("order").get("stocktakeNo").asText();

        JsonNode page = body(get("/api/vehicle-operations/stocktakes")
                .header("Authorization", "Bearer " + keeper)
                .param("page", "1")
                .param("size", "10")
                .param("status", "IN_PROGRESS")
                .param("keyword", stocktakeNo)
                .param("timeField", "createdAt")
                .param("startDate", "2026-01-01")
                .param("endDate", "2027-12-31"));
        assertThat(page.get("total").asLong()).isEqualTo(1L);
        assertThat(page.get("items").get(0).get("stocktakeNo").asText()).isEqualTo(stocktakeNo);
        assertThat(page.has("summary")).isFalse();

        mockMvc.perform(get("/api/vehicle-operations/stocktakes")
                        .header("Authorization", "Bearer " + keeper)
                        .param("status", "UNKNOWN"))
                .andExpect(status().isBadRequest());

        String csv = exportCsv(get("/api/vehicle-operations/stocktakes/export")
                .header("Authorization", "Bearer " + keeper)
                .param("keyword", stocktakeNo));
        assertThat(csv).startsWith("\uFEFF");
        assertThat(csv).contains("盘点单号", stocktakeNo, "IN_PROGRESS");
    }

    @Test
    void salesOrderListFiltersSummarizesAndExportMasksMobile() throws Exception {
        String sales = login(1001, "sales-a1");
        String gm = login(1001, "gm-a1");
        String keeper = login(1001, "parts-a1");
        String vin = "VIN-Q-SO-" + System.nanoTime();
        JsonNode inbound = body(post("/api/purchases/inbound")
                .header("Authorization", "Bearer " + keeper)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"vin":"%s","vehicleSkuId":4001,"purchasePriceCents":14500000}
                        """.formatted(vin)));
        JsonNode created = body(post("/api/sales-orders")
                .header("Authorization", "Bearer " + sales)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerId":6001,"vehicleId":%d,"salePriceCents":16000000,
                         "paymentMethod":"FULL","orderMode":"SPOT"}
                        """.formatted(inbound.get("id").asLong())));
        String orderNo = created.get("orderNo").asText();

        JsonNode page = body(get("/api/sales-orders")
                .header("Authorization", "Bearer " + sales)
                .param("page", "1")
                .param("size", "10")
                .param("status", "SIGNED")
                .param("salesConsultantId", "3002")
                .param("orderMode", "SPOT")
                .param("paymentMethod", "FULL")
                .param("keyword", orderNo));
        assertThat(page.get("total").asLong()).isEqualTo(1L);
        assertThat(page.get("items").get(0).get("orderNo").asText()).isEqualTo(orderNo);
        assertThat(page.get("summary").get("totalCount").asLong()).isEqualTo(1L);
        assertThat(page.get("summary").get("totalAmountCents").asText()).isEqualTo("16000000");
        assertThat(page.get("summary").get("paidAmountCents").asText()).isEqualTo("0");

        JsonNode byVin = body(get("/api/sales-orders")
                .header("Authorization", "Bearer " + sales)
                .param("keyword", vin));
        assertThat(byVin.findValuesAsText("orderNo")).contains(orderNo);

        JsonNode byCustomerName = body(get("/api/sales-orders")
                .header("Authorization", "Bearer " + gm)
                .param("keyword", "周先生"));
        assertThat(byCustomerName.findValuesAsText("orderNo")).contains(orderNo);

        JsonNode byMobile = body(get("/api/sales-orders")
                .header("Authorization", "Bearer " + gm)
                .param("keyword", "13800001001"));
        assertThat(byMobile.findValuesAsText("orderNo")).contains(orderNo);

        mockMvc.perform(get("/api/sales-orders")
                        .header("Authorization", "Bearer " + sales)
                        .param("status", "NOT_A_STATUS"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/sales-orders")
                        .header("Authorization", "Bearer " + sales)
                        .param("orderMode", "BAD_MODE"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/sales-orders")
                        .header("Authorization", "Bearer " + sales)
                        .param("paymentMethod", "BAD_METHOD"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/sales-orders")
                        .header("Authorization", "Bearer " + sales)
                        .param("size", "101"))
                .andExpect(status().isBadRequest());

        String csv = exportCsv(get("/api/sales-orders/export")
                .header("Authorization", "Bearer " + gm)
                .param("keyword", orderNo));
        assertThat(csv).startsWith("\uFEFF");
        assertThat(csv).contains("订单号", orderNo, "周先生", "138****1001", "160000.00");
        assertThat(csv).doesNotContain("13800001001");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log
                WHERE tenant_id = 1001 AND action = 'EXPORT' AND target_type = 'SALES_ORDER'
                """, Integer.class)).isGreaterThanOrEqualTo(1);
    }

    @Test
    void salesOrderExportProtectsFormulaInjectionInCustomerName() throws Exception {
        String gm = login(1001, "gm-a1");
        long customerId = 990_000_000L + (System.nanoTime() % 1_000_000L);
        String orderNo = "SO-Q-INJECT-" + System.nanoTime();
        String mobile = "13912345678";
        jdbcTemplate.update("""
                INSERT INTO mst_customer
                (id, tenant_id, customer_no, customer_name, mobile, created_at, updated_at)
                VALUES (?, 1001, ?, '=SUM(1,2)', ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, customerId, "CUS-Q-" + customerId, mobile);
        jdbcTemplate.update("""
                INSERT INTO sal_order
                (id, tenant_id, store_id, order_no, customer_id, sales_consultant_id,
                 vehicle_sale_price_cents, paid_amount_cents, status, order_mode,
                 payment_method, created_at, updated_at)
                VALUES (?, 1001, 1101, ?, ?, 3002, 16000000, 0, 'SIGNED', 'SPOT',
                        'FULL', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, customerId, orderNo, customerId);
        try {
            String csv = exportCsv(get("/api/sales-orders/export")
                    .header("Authorization", "Bearer " + gm)
                    .param("keyword", orderNo));
            assertThat(csv).contains(orderNo, "'=SUM(1,2)", "139****5678");
            assertThat(csv).doesNotContain(mobile);
        } finally {
            jdbcTemplate.update("DELETE FROM sal_order WHERE order_no = ?", orderNo);
            jdbcTemplate.update("DELETE FROM mst_customer WHERE id = ?", customerId);
        }
    }

    @Test
    void deliveryRecordsListFiltersSummarizesAndExportMasksMobile() throws Exception {
        String gm = login(1001, "gm-a1");
        JsonNode page = body(get("/api/sales-orders/delivery-records")
                .header("Authorization", "Bearer " + gm)
                .param("page", "1")
                .param("size", "10")
                .param("accountingPeriod", "2026-06")
                .param("keyword", "VIN-DEMO-RET-SELF")
                .param("timeField", "deliveredAt")
                .param("startDate", "2026-01-01")
                .param("endDate", "2027-12-31"));
        assertThat(page.get("total").asLong()).isEqualTo(1L);
        assertThat(page.get("page").asInt()).isEqualTo(1);
        assertThat(page.get("size").asInt()).isEqualTo(10);
        JsonNode item = page.get("items").get(0);
        assertThat(item.get("vin").asText()).isEqualTo("VIN-DEMO-RET-SELF");
        assertThat(item.get("order_no").asText()).isEqualTo("SO-DEMO-RET-SELF");
        assertThat(item.get("customer_name").asText()).isEqualTo("吴女士");
        assertThat(item.get("customer_mobile").asText()).isEqualTo("138****1002");
        assertThat(page.get("summary").get("totalCount").asLong()).isEqualTo(1L);

        JsonNode byCustomerName = body(get("/api/sales-orders/delivery-records")
                .header("Authorization", "Bearer " + gm)
                .param("keyword", "周先生"));
        assertThat(byCustomerName.findValuesAsText("vin")).contains("VIN-DEMO-RET-DORMANT");

        mockMvc.perform(get("/api/sales-orders/delivery-records")
                        .header("Authorization", "Bearer " + gm)
                        .param("size", "101"))
                .andExpect(status().isBadRequest());

        String csv = exportCsv(get("/api/sales-orders/delivery-records/export")
                .header("Authorization", "Bearer " + gm)
                .param("accountingPeriod", "2026-06")
                .param("keyword", "VIN-DEMO-RET-SELF"));
        assertThat(csv).startsWith("\uFEFF");
        assertThat(csv).contains("订单号", "SO-DEMO-RET-SELF", "VIN-DEMO-RET-SELF",
                "吴女士", "138****1002", "2026-06");
        assertThat(csv).doesNotContain("13800001002");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log
                WHERE tenant_id = 1001 AND action = 'EXPORT' AND target_type = 'SAL_DELIVERY_RECORD'
                """, Integer.class)).isGreaterThanOrEqualTo(1);
    }

    private long vehicleIdByVin(String vin) {
        Long id = jdbcTemplate.queryForObject(
                "SELECT id FROM veh_vehicle_unit WHERE tenant_id = 1001 AND vin = ?", Long.class, vin);
        assertThat(id).isNotNull();
        return id;
    }

    private String exportCsv(MockHttpServletRequestBuilder builder) throws Exception {
        MvcResult started = mockMvc.perform(builder)
                .andExpect(status().isOk())
                .andReturn();
        MvcResult result = mockMvc.perform(asyncDispatch(started))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(result.getResponse().getHeader("Content-Type")).contains("text/csv");
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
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
        JsonNode envelope = objectMapper.readTree(json);
        assertThat(envelope.get("code").asInt()).isZero();
        return envelope.get("data");
    }
}
