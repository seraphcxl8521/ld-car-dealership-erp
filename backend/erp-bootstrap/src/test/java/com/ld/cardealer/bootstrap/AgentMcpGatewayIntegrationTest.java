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
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class AgentMcpGatewayIntegrationTest {

    private static final String PASSWORD = "demo1234";
    private static final String CLIENT_ID = "demo-mcp-client";
    private static final String REDIRECT_URI = "http://127.0.0.1:18123/callback";
    private static final String SCOPE = "erp:l1:read";
    private static final List<String> ALL_TOOLS = List.of(
            "query_analytics_metrics", "trace_vehicle_by_vin", "search_vehicle_inventory",
            "search_sales_orders", "diagnose_delivery_blockers", "search_aftersales_work_orders",
            "search_crm_leads_and_care", "search_erp_help_docs");
    private static final Pattern PLAIN_MOBILE = Pattern.compile("(?<![0-9*])1[3-9]\\d{9}(?![0-9*])");
    private static final Pattern PLAIN_ID_CARD = Pattern.compile(
            "(?<![0-9A-Za-z])[1-9]\\d{16}[0-9Xx](?![0-9A-Za-z])");

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void ac5McpProtocolAndFourL1ToolGroupsEndToEnd() throws Exception {
        String agentToken = issueAgentToken(1001, "admin-a", List.of(1101L));

        JsonNode init = rpcJson(agentToken, """
                {"jsonrpc":"2.0","id":1,"method":"initialize",
                 "params":{"protocolVersion":"2025-03-26","capabilities":{},
                           "clientInfo":{"name":"it-client","version":"1.0"}}}
                """);
        assertThat(init.path("result").path("serverInfo").path("name").asText())
                .isEqualTo("ld-car-dealership-erp");
        assertThat(init.path("result").path("protocolVersion").asText()).isEqualTo("2025-03-26");

        mockMvc.perform(mcpRequest(agentToken, """
                        {"jsonrpc":"2.0","method":"notifications/initialized"}
                        """))
                .andExpect(status().isAccepted());

        JsonNode ping = rpcJson(agentToken, """
                {"jsonrpc":"2.0","id":2,"method":"ping"}
                """);
        assertThat(ping.path("id").asInt()).isEqualTo(2);
        assertThat(ping.path("result").isObject()).isTrue();
        assertThat(ping.path("result").size()).isZero();

        JsonNode toolsList = rpcJson(agentToken, """
                {"jsonrpc":"2.0","id":3,"method":"tools/list"}
                """);
        List<String> names = toolsList.path("result").path("tools").findValuesAsText("name");
        assertThat(names).containsExactlyInAnyOrderElementsOf(ALL_TOOLS);
        assertThat(names).noneMatch(name ->
                name.toLowerCase().contains("pii") || name.toLowerCase().contains("decrypt")
                        || name.toLowerCase().contains("plain"));

        JsonNode analytics = callTool(agentToken, "query_analytics_metrics", """
                {"domain":"OPERATING","metricCodes":["DELIVERY_COUNT"],"groupBy":"STORE",
                 "filters":{"period":"2026-12","storeId":1101}}
                """);
        assertThat(analytics.path("isError").asBoolean()).isFalse();
        JsonNode analyticsData = toolPayload(analytics);
        assertThat(analyticsData.path("success").asBoolean()).isTrue();
        assertThat(analyticsData.path("data").path("domain").asText()).isEqualTo("OPERATING");

        JsonNode inventory = callTool(agentToken, "search_vehicle_inventory", """
                {"storeId":1101,"size":20}
                """);
        assertThat(inventory.path("isError").asBoolean()).isFalse();
        JsonNode inventoryPayload = toolPayload(inventory);
        assertThat(inventoryPayload.path("data").path("items").size()).isGreaterThan(0);
        for (JsonNode item : inventoryPayload.path("data").path("items")) {
            assertThat(item.path("storeId").asLong()).isEqualTo(1101L);
        }

        JsonNode diagnose = callTool(agentToken, "diagnose_delivery_blockers", """
                {"orderId":7101}
                """);
        assertThat(diagnose.path("isError").asBoolean()).isFalse();
        JsonNode diagnoseData = toolPayload(diagnose).path("data");
        assertThat(diagnoseData.path("orderNo").asText()).isEqualTo("SO-DEMO-SIGNED-001");
        assertThat(diagnoseData.path("blockers").isArray()).isTrue();
        assertThat(diagnoseData.path("canDeliver").isBoolean()).isTrue();

        JsonNode help = callTool(agentToken, "search_erp_help_docs", """
                {"query":"交车","limit":3}
                """);
        assertThat(help.path("isError").asBoolean()).isFalse();
        JsonNode helpData = toolPayload(help).path("data");
        assertThat(helpData.path("hits").isArray()).isTrue();
        assertThat(helpData.path("routes").isArray()).isTrue();

        JsonNode overSize = callTool(agentToken, "search_vehicle_inventory", """
                {"storeId":1101,"size":200}
                """);
        if (overSize.path("isError").asBoolean()) {
            String text = overSize.path("content").get(0).path("text").asText();
            assertThat(text).contains("50").contains("size");
        } else {
            JsonNode data = toolPayload(overSize).path("data");
            assertThat(data.path("size").asInt()).isLessThanOrEqualTo(50);
            assertThat(data.path("items").size()).isLessThanOrEqualTo(50);
        }

        JsonNode maxSize = callTool(agentToken, "search_vehicle_inventory", """
                {"storeId":1101,"size":50}
                """);
        assertThat(maxSize.path("isError").asBoolean()).isFalse();
        assertThat(toolPayload(maxSize).path("data").path("size").asInt()).isEqualTo(50);
    }

    @Test
    void ac5AllEightL1ToolsCoveredAndOverSizeRejected() throws Exception {
        String agentToken = issueAgentToken(1001, "admin-a", List.of(1101L));

        JsonNode orders = callTool(agentToken, "search_sales_orders", """
                {"storeId":1101,"size":20}
                """);
        assertThat(orders.path("isError").asBoolean()).isFalse();
        JsonNode orderItems = toolPayload(orders).path("data").path("items");
        assertThat(orderItems.size()).isGreaterThan(0);
        for (JsonNode item : orderItems) {
            assertThat(item.path("storeId").asLong()).isEqualTo(1101L);
        }

        JsonNode workOrders = callTool(agentToken, "search_aftersales_work_orders", """
                {"storeId":1101,"size":20}
                """);
        assertThat(workOrders.path("isError").asBoolean()).isFalse();
        JsonNode workOrderItems = toolPayload(workOrders).path("data").path("items");
        assertThat(workOrderItems.size()).isGreaterThan(0);
        for (JsonNode item : workOrderItems) {
            assertThat(item.path("storeId").asLong()).isEqualTo(1101L);
        }

        JsonNode leads = callTool(agentToken, "search_crm_leads_and_care", """
                {"type":"LEADS","storeId":1101,"size":20}
                """);
        assertThat(leads.path("isError").asBoolean()).isFalse();
        JsonNode leadItems = toolPayload(leads).path("data").path("items");
        assertThat(leadItems.size()).isGreaterThan(0);
        for (JsonNode item : leadItems) {
            assertThat(item.path("storeId").asLong()).isEqualTo(1101L);
        }

        JsonNode careTasks = callTool(agentToken, "search_crm_leads_and_care", """
                {"type":"CARE_TASKS","storeId":1101,"size":20}
                """);
        assertThat(careTasks.path("isError").asBoolean()).isFalse();
        JsonNode careItems = toolPayload(careTasks).path("data").path("items");
        assertThat(careItems.size()).isGreaterThan(0);
        for (JsonNode item : careItems) {
            assertThat(item.path("storeId").asLong()).isEqualTo(1101L);
        }

        JsonNode overSize = callTool(agentToken, "search_sales_orders", """
                {"storeId":1101,"size":200}
                """);
        assertThat(overSize.path("isError").asBoolean()).isTrue();
        assertThat(overSize.path("content").get(0).path("text").asText()).contains("50");
    }

    @Test
    void ac2GroupAdminNarrowedToAuthorizedStoreSubsetCannotReadOtherStores() throws Exception {
        String groupAdminToken = issueAgentToken(1001, "admin-a", List.of(1101L));
        var adminGrantId = latestGrantId(1001, 3001L);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT allowed_store_ids_json FROM agt_oauth_grant WHERE id = ?",
                String.class, adminGrantId)).contains("1101").doesNotContain("1102", "1103");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_user_role ur JOIN sys_role r ON r.id = ur.role_id "
                        + "WHERE ur.tenant_id = 1001 AND ur.user_id = 3001 AND r.data_scope = 'ALL_TENANT'",
                Integer.class)).isGreaterThan(0);

        JsonNode inventoryDefault = callTool(groupAdminToken, "search_vehicle_inventory", "{}");
        assertThat(inventoryDefault.path("isError").asBoolean()).isFalse();
        JsonNode inventoryItems = toolPayload(inventoryDefault).path("data").path("items");
        assertThat(inventoryItems.size()).isGreaterThan(0);
        for (JsonNode item : inventoryItems) {
            assertThat(item.path("storeId").asLong()).isEqualTo(1101L);
        }

        JsonNode inventoryDenied = callTool(groupAdminToken, "search_vehicle_inventory", """
                {"storeId":1102}
                """);
        assertThat(inventoryDenied.path("isError").asBoolean()).isTrue();
        assertThat(inventoryDenied.path("content").get(0).path("text").asText())
                .contains("authorized Agent store subset");

        JsonNode traceDenied = callTool(groupAdminToken, "trace_vehicle_by_vin", """
                {"vin":"VIN-LYNKCO-03-002"}
                """);
        assertThat(traceDenied.path("isError").asBoolean()).isTrue();
        assertThat(traceDenied.path("content").get(0).path("text").asText())
                .contains("VIN-LYNKCO-03-002");
        assertThat(traceDenied.path("result").isMissingNode()).isTrue();

        JsonNode ordersDenied = callTool(groupAdminToken, "search_sales_orders", """
                {"storeId":1102}
                """);
        assertThat(ordersDenied.path("isError").asBoolean()).isTrue();

        JsonNode analyticsDenied = callTool(groupAdminToken, "query_analytics_metrics", """
                {"domain":"OPERATING","metricCodes":["INVENTORY_TOTAL"],"groupBy":"STORE",
                 "filters":{"period":"2026-12","storeId":1102}}
                """);
        assertThat(analyticsDenied.path("isError").asBoolean()).isTrue();

        JsonNode analyticsDefault = callTool(groupAdminToken, "query_analytics_metrics", """
                {"domain":"OPERATING","metricCodes":["INVENTORY_TOTAL"],"groupBy":"STORE",
                 "filters":{"period":"2026-12"}}
                """);
        assertThat(analyticsDefault.path("isError").asBoolean()).isFalse();
        JsonNode analyticsRows = toolPayload(analyticsDefault).path("data").path("rows");
        assertThat(analyticsRows.isArray()).isTrue();
        for (JsonNode row : analyticsRows) {
            assertThat(row.path("storeId").asLong()).isEqualTo(1101L);
        }

        JsonNode salesAnalytics = callTool(groupAdminToken, "query_analytics_metrics", """
                {"domain":"OPERATING","metricCodes":["DELIVERY_COUNT"],"groupBy":"STORE",
                 "filters":{"period":"2026-12","storeId":1101}}
                """);
        assertThat(salesAnalytics.path("isError").asBoolean())
                .as("salesAnalytics payload: %s", salesAnalytics)
                .isFalse();
        JsonNode deliveryRows = toolPayload(salesAnalytics).path("data").path("rows");
        assertThat(deliveryRows.isArray()).isTrue();
        assertThat(deliveryRows.size()).isGreaterThan(0);
        for (JsonNode row : deliveryRows) {
            assertThat(row.path("storeId").asLong()).isEqualTo(1101L);
        }

        JsonNode aftersalesDenied = callTool(groupAdminToken, "search_aftersales_work_orders", """
                {"storeId":1102}
                """);
        assertThat(aftersalesDenied.path("isError").asBoolean()).isTrue();

        JsonNode aftersalesDefault = callTool(groupAdminToken, "search_aftersales_work_orders", "{}");
        assertThat(aftersalesDefault.path("isError").asBoolean()).isFalse();
        for (JsonNode item : toolPayload(aftersalesDefault).path("data").path("items")) {
            assertThat(item.path("storeId").asLong()).isEqualTo(1101L);
        }

        JsonNode crmDenied = callTool(groupAdminToken, "search_crm_leads_and_care", """
                {"type":"LEADS","storeId":1102}
                """);
        assertThat(crmDenied.path("isError").asBoolean()).isTrue();

        JsonNode crmDefault = callTool(groupAdminToken, "search_crm_leads_and_care", """
                {"type":"LEADS","size":50}
                """);
        assertThat(crmDefault.path("isError").asBoolean()).isFalse();
        for (JsonNode item : toolPayload(crmDefault).path("data").path("items")) {
            assertThat(item.path("storeId").asLong()).isEqualTo(1101L);
        }
    }

    @Test
    void ac2StoreSubsetRejectsOtherStoreAndCrossTenantData() throws Exception {
        String agentToken = issueAgentToken(1001, "gm-a1", List.of(1101L));

        JsonNode deniedStore = callTool(agentToken, "search_vehicle_inventory", """
                {"storeId":1102}
                """);
        assertThat(deniedStore.path("isError").asBoolean()).isTrue();
        assertThat(deniedStore.path("content").get(0).path("text").asText())
                .contains("Store is outside the authorized Agent store subset");

        JsonNode allowedStore = callTool(agentToken, "search_vehicle_inventory", """
                {"storeId":1101}
                """);
        assertThat(allowedStore.path("isError").asBoolean()).isFalse();
        JsonNode allowedItems = toolPayload(allowedStore).path("data").path("items");
        assertThat(allowedItems.size()).isGreaterThan(0);
        for (JsonNode item : allowedItems) {
            assertThat(item.path("storeId").asLong()).isEqualTo(1101L);
        }

        JsonNode defaultScope = callTool(agentToken, "search_vehicle_inventory", "{}");
        assertThat(defaultScope.path("isError").asBoolean()).isFalse();
        for (JsonNode item : toolPayload(defaultScope).path("data").path("items")) {
            assertThat(item.path("storeId").asLong()).isEqualTo(1101L);
        }

        JsonNode deniedAnalytics = callTool(agentToken, "query_analytics_metrics", """
                {"domain":"OPERATING","metricCodes":["DELIVERY_COUNT"],
                 "filters":{"period":"2026-12","storeId":1102}}
                """);
        assertThat(deniedAnalytics.path("isError").asBoolean()).isTrue();
        assertThat(deniedAnalytics.path("content").get(0).path("text").asText())
                .contains("Store is outside the authorized Agent store subset");

        JsonNode deniedOrders = callTool(agentToken, "search_sales_orders", """
                {"storeId":1102}
                """);
        assertThat(deniedOrders.path("isError").asBoolean()).isTrue();

        mockMvc.perform(post("/api/agent/tools/search_vehicle_inventory")
                        .header("Authorization", "Bearer " + agentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"storeId":1102}
                                """))
                .andExpect(status().isForbidden());

        JsonNode crossTenantStore = callTool(agentToken, "search_vehicle_inventory", """
                {"storeId":1201}
                """);
        assertThat(crossTenantStore.path("isError").asBoolean()).isTrue();

        JsonNode crossTenantVin = callTool(agentToken, "trace_vehicle_by_vin", """
                {"vin":"VIN-LYNKCO-08-001"}
                """);
        assertThat(crossTenantVin.path("isError").asBoolean()).isTrue();
        assertThat(crossTenantVin.path("content").get(0).path("text").asText())
                .contains("VIN-LYNKCO-08-001");
        assertThat(crossTenantVin.path("result").isMissingNode()).isTrue();
    }

    @Test
    void ac3CostFieldPruningAndHardPiiMaskingAcrossRoles() throws Exception {
        String salesToken = issueAgentToken(1001, "sales-a1", List.of(1101L));
        String financeToken = issueAgentToken(1001, "gfinance-a", List.of(1101L));

        JsonNode salesTrace = callTool(salesToken, "trace_vehicle_by_vin", """
                {"vin":"VIN-LYNKCO-03-001"}
                """);
        assertThat(salesTrace.path("isError").asBoolean()).isFalse();
        JsonNode salesTraceData = toolPayload(salesTrace).path("data");
        assertThat(salesTraceData.path("vehicle").isObject()).isTrue();
        assertThat(salesTraceData.path("vehicle").has("purchasePriceCents")).isFalse();
        assertThat(salesTraceData.has("costAndMargin")).isFalse();
        assertThat(salesTraceData.toString()).doesNotContain("purchasePriceCents",
                "costAndMargin", "snapshotCostCents", "dynamicCostCents",
                "snapshotGrossMarginCents", "dynamicGrossMarginCents");

        JsonNode financeTrace = callTool(financeToken, "trace_vehicle_by_vin", """
                {"vin":"VIN-LYNKCO-03-001"}
                """);
        assertThat(financeTrace.path("isError").asBoolean()).isFalse();
        JsonNode financeTraceData = toolPayload(financeTrace).path("data");
        assertThat(financeTraceData.path("vehicle").path("purchasePriceCents").asLong())
                .isEqualTo(14500000L);
        assertThat(financeTraceData.path("costAndMargin").path("purchasePriceCents").asLong())
                .isEqualTo(14500000L);

        JsonNode salesInventory = callTool(salesToken, "search_vehicle_inventory", """
                {"storeId":1101}
                """);
        assertThat(salesInventory.path("isError").asBoolean()).isFalse();
        JsonNode salesInventoryData = toolPayload(salesInventory).path("data");
        assertThat(salesInventoryData.path("items").size()).isGreaterThan(0);
        assertThat(salesInventoryData.toString()).doesNotContain("purchasePriceCents");

        JsonNode financeInventory = callTool(financeToken, "search_vehicle_inventory", """
                {"storeId":1101}
                """);
        assertThat(financeInventory.path("isError").asBoolean()).isFalse();
        assertThat(toolPayload(financeInventory).path("data").toString())
                .contains("purchasePriceCents");

        for (String token : List.of(salesToken, financeToken)) {
            JsonNode orders = callTool(token, "search_sales_orders", """
                    {"storeId":1101,"size":50}
                    """);
            assertThat(orders.path("isError").asBoolean()).isFalse();
            String ordersText = orders.path("content").get(0).path("text").asText();
            JsonNode ordersItems = toolPayload(orders).path("data").path("items");
            assertThat(ordersItems.size()).isGreaterThan(0);
            assertHardMasked(ordersText, ordersItems, "customerMobile", "customerIdCardNo");

            JsonNode leads = callTool(token, "search_crm_leads_and_care", """
                    {"type":"LEADS","storeId":1101,"size":50}
                    """);
            assertThat(leads.path("isError").asBoolean()).isFalse();
            String leadsText = leads.path("content").get(0).path("text").asText();
            JsonNode leadItems = toolPayload(leads).path("data").path("items");
            assertThat(leadItems.size()).isGreaterThan(0);
            assertHardMasked(leadsText, leadItems, "mobile", "idCardNo");
        }

        JsonNode toolsList = rpcJson(salesToken, """
                {"jsonrpc":"2.0","id":9,"method":"tools/list"}
                """);
        List<String> names = toolsList.path("result").path("tools").findValuesAsText("name");
        assertThat(names).noneMatch(name -> {
            String lower = name.toLowerCase();
            return lower.contains("pii") || lower.contains("decrypt") || lower.contains("plain");
        });
    }

    @Test
    void ac6AgentAuditTrailAndIndependentRateLimitReturn429() throws Exception {
        String agentToken = issueAgentToken(1001, "sa-a1", List.of(1101L));
        long grantId = latestGrantId(1001, 3011);
        jdbcTemplate.update("""
                UPDATE agt_oauth_grant SET last_used_at = TIMESTAMP '2020-01-01 00:00:00'
                WHERE id = ?
                """, grantId);

        JsonNode first = callTool(agentToken, "search_erp_help_docs", """
                {"query":"交车","limit":2}
                """);
        assertThat(first.path("isError").asBoolean()).isFalse();

        List<Map<String, Object>> audits = jdbcTemplate.queryForList("""
                SELECT actor_type, delegated_by_user_id, action, summary, result
                FROM sys_audit_log
                WHERE tenant_id = 1001 AND actor_type = 'AGENT'
                  AND delegated_by_user_id = 3011
                  AND action = 'AGENT_TOOL_SEARCH_ERP_HELP_DOCS'
                ORDER BY created_at DESC, id DESC
                LIMIT 5
                """);
        assertThat(audits).isNotEmpty();
        Map<String, Object> audit = audits.getFirst();
        assertThat(audit.get("actor_type")).isEqualTo("AGENT");
        assertThat(((Number) audit.get("delegated_by_user_id")).longValue()).isEqualTo(3011L);
        assertThat(audit.get("action")).isEqualTo("AGENT_TOOL_SEARCH_ERP_HELP_DOCS");
        assertThat(String.valueOf(audit.get("result"))).isEqualTo("SUCCESS");
        assertThat(String.valueOf(audit.get("summary")))
                .contains("clientId=" + CLIENT_ID).contains("args=");

        java.sql.Timestamp lastUsedAt = jdbcTemplate.queryForObject(
                "SELECT last_used_at FROM agt_oauth_grant WHERE id = ?", java.sql.Timestamp.class, grantId);
        assertThat(lastUsedAt).isAfter(java.sql.Timestamp.valueOf("2020-01-01 00:00:00"));

        int successCalls = 1;
        boolean rateLimited = false;
        MvcResult limitedResult = null;
        for (int i = 0; i < 40; i++) {
            MvcResult result = mockMvc.perform(mcpRequest(agentToken, """
                            {"jsonrpc":"2.0","id":%d,"method":"tools/call",
                             "params":{"name":"search_erp_help_docs","arguments":{"query":"交车"}}}
                            """.formatted(100 + i)))
                    .andReturn();
            int status = result.getResponse().getStatus();
            if (status == 429) {
                rateLimited = true;
                limitedResult = result;
                break;
            }
            assertThat(status).isEqualTo(200);
            successCalls++;
        }
        assertThat(rateLimited).isTrue();
        assertThat(successCalls).isEqualTo(30);
        assertThat(limitedResult.getResponse().getHeader("Retry-After")).isNotBlank();
        assertThat(Long.parseLong(limitedResult.getResponse().getHeader("Retry-After")))
                .isGreaterThan(0L);

        Integer failedAudits = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log
                WHERE tenant_id = 1001 AND actor_type = 'AGENT'
                  AND delegated_by_user_id = 3011
                  AND action = 'AGENT_TOOL_SEARCH_ERP_HELP_DOCS' AND result = 'FAIL'
                """, Integer.class);
        assertThat(failedAudits).isNotNull().isGreaterThanOrEqualTo(1);

        String adminToken = login(1001, "admin-a");
        MvcResult auditResult = mockMvc.perform(get("/api/audit-logs")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("actorType", "AGENT")
                        .param("page", "1")
                        .param("size", "100"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode auditPage = objectMapper.readTree(auditResult.getResponse().getContentAsString())
                .path("data");
        assertThat(auditPage.path("total").asLong()).isGreaterThan(0L);
        boolean matched = false;
        for (JsonNode item : auditPage.path("items")) {
            assertThat(item.path("actorType").asText()).isEqualTo("AGENT");
            assertThat(item.path("delegatedByUserId").asLong()).isEqualTo(3011L);
            assertThat(item.path("action").asText()).isEqualTo("AGENT_TOOL_SEARCH_ERP_HELP_DOCS");
            matched = true;
        }
        assertThat(matched).isTrue();
    }

    private void assertHardMasked(String responseText, JsonNode items, String mobileKey, String idCardKey) {
        assertThat(PLAIN_MOBILE.matcher(responseText).find())
                .as("response must not contain an 11-digit plaintext mobile: %s", responseText)
                .isFalse();
        assertThat(PLAIN_ID_CARD.matcher(responseText).find())
                .as("response must not contain an 18-digit plaintext id card: %s", responseText)
                .isFalse();
        assertThat(responseText).doesNotContain("13800001001", "13800001002", "13800001003",
                "330102199001011234", "330102199202022345", "330102198803033456");
        if (mobileKey != null) {
            for (JsonNode item : items) {
                if (item.hasNonNull(mobileKey)) {
                    assertThat(item.path(mobileKey).asText()).contains("****");
                }
            }
        }
        if (idCardKey != null) {
            for (JsonNode item : items) {
                if (item.hasNonNull(idCardKey)) {
                    assertThat(item.path(idCardKey).asText()).contains("**********");
                }
            }
        }
    }

    private String issueAgentToken(long tenantId, String username, List<Long> allowedStoreIds) throws Exception {
        String humanToken = login(tenantId, username);
        String codeVerifier = "it-pkce-verifier-" + System.nanoTime() + "-abcdefghijklmnopqrstuvwxyz";
        String codeChallenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256")
                        .digest(codeVerifier.getBytes(StandardCharsets.US_ASCII)));

        String decisionJson = objectMapper.writeValueAsString(Map.of(
                "clientId", CLIENT_ID,
                "redirectUri", REDIRECT_URI,
                "scope", SCOPE,
                "state", "it-state",
                "codeChallenge", codeChallenge,
                "codeChallengeMethod", "S256",
                "approved", true,
                "resourceScopes", Map.of("store",
                        allowedStoreIds.stream().map(String::valueOf).toList())));
        JsonNode decision = body(post("/oauth/authorize/decision")
                .header("Authorization", "Bearer " + humanToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(decisionJson));
        assertThat(decision.path("approved").asBoolean()).isTrue();
        String code = decision.path("code").asText();

        MvcResult tokenResult = mockMvc.perform(post("/oauth/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "authorization_code")
                        .param("code", code)
                        .param("redirect_uri", REDIRECT_URI)
                        .param("client_id", CLIENT_ID)
                        .param("code_verifier", codeVerifier))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode token = objectMapper.readTree(tokenResult.getResponse().getContentAsString());
        String accessToken = token.path("access_token").asText();
        assertThat(accessToken).isNotBlank();
        return accessToken;
    }

    private long latestGrantId(long tenantId, long userId) {
        Long grantId = jdbcTemplate.queryForObject("""
                SELECT id FROM agt_oauth_grant
                WHERE tenant_id = ? AND user_id = ? AND client_id = ? AND status = 'ACTIVE'
                ORDER BY id DESC LIMIT 1
                """, Long.class, tenantId, userId, CLIENT_ID);
        assertThat(grantId).isNotNull();
        return grantId;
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

    private MockHttpServletRequestBuilder mcpRequest(String agentToken, String body) {
        return post("/mcp")
                .header("Authorization", "Bearer " + agentToken)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private JsonNode rpcJson(String agentToken, String body) throws Exception {
        MvcResult result = mockMvc.perform(mcpRequest(agentToken, body))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private JsonNode callTool(String agentToken, String toolName, String argumentsJson) throws Exception {
        String request = """
                {"jsonrpc":"2.0","id":%d,"method":"tools/call",
                 "params":{"name":"%s","arguments":%s}}
                """.formatted(System.nanoTime() & 0x7fffffff, toolName, argumentsJson);
        JsonNode response = rpcJson(agentToken, request);
        assertThat(response.path("error").isMissingNode())
                .as("unexpected JSON-RPC error: %s", response)
                .isTrue();
        return response.path("result");
    }

    private JsonNode toolPayload(JsonNode toolResult) throws Exception {
        assertThat(toolResult.path("isError").asBoolean()).isFalse();
        String text = toolResult.path("content").get(0).path("text").asText();
        return objectMapper.readTree(text);
    }
}
