package com.ld.cardealer.bootstrap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.analytics.infrastructure.cache.AnalyticsCache;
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
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class Phase3B2AftersalesCrmAnalyticsIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private AnalyticsCache analyticsCache;

    @Test
    void aftersalesMetricsPermissionsAndPartCostTrimming() throws Exception {
        String gm = login(1001, "gm-a1");
        String aftersalesManager = login(1001, "aftmgr-a1");
        String serviceAdvisor = login(1001, "sa-a1");
        String sales = login(1001, "sales-a1");

        mockMvc.perform(get("/api/analytics/operating/aftersales")
                        .header("Authorization", "Bearer " + sales)
                        .param("period", "2026-12"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/analytics/operating/aftersales")
                        .header("Authorization", "Bearer " + gm)
                        .param("period", "2026-12"));

        JsonNode full = body(get("/api/analytics/operating/aftersales")
                .header("Authorization", "Bearer " + gm)
                .param("period", "2026-12"));
        assertThat(full.get("costVisible").asBoolean()).isTrue();
        assertThat(full.get("timeCaliber").asText()).isEqualTo("SETTLEMENT");
        assertThat(metricCount(full, "AFTERSALES_VISIT_COUNT")).isGreaterThanOrEqualTo(3L);
        JsonNode repair = findRepairType(full, "REPAIR");
        assertThat(repair).isNotNull();
        long netRevenue = repair.get("netRevenueCents").asLong();
        long laborRevenue = repair.get("laborRevenueCents").asLong();
        long partRevenue = repair.get("partRevenueCents").asLong();
        long fifoCost = repair.get("fifoCostCents").asLong();
        long directMargin = repair.get("directMarginCents").asLong();
        assertThat(netRevenue).isEqualTo(laborRevenue + partRevenue);
        assertThat(directMargin).isEqualTo(netRevenue - fifoCost);
        assertThat(metricCents(full, "AFTERSALES_NET_REVENUE")).isGreaterThanOrEqualTo(netRevenue);
        assertThat(metricCents(full, "AFTERSALES_FIFO_COST")).isGreaterThanOrEqualTo(fifoCost);
        assertThat(metricCents(full, "AFTERSALES_DIRECT_MARGIN")).isGreaterThanOrEqualTo(directMargin);
        assertThat(full.get("partDioDays").asDouble()).isGreaterThan(0);
        assertThat(full.get("partStockCostCents").asLong()).isGreaterThan(0L);
        assertThat(metricCount(full, "AFTERSALES_SLOW_MOVING_SKU_COUNT")).isGreaterThanOrEqualTo(1L);
        assertThat(metricCount(full, "AFTERSALES_LOW_STOCK_COUNT")).isGreaterThanOrEqualTo(1L);
        assertThat(full.get("slowMovingParts").toString()).contains("PART-SLOW-FILTER");
        assertThat(full.get("lowStockParts").toString()).contains("PART-AIR-FILTER");
        assertThat(full.get("repairTypes").toString()).contains("REPAIR", "REWORK");
        assertThat(full.get("metrics").toString()).contains("AFTERSALES_PART_DIO_DAYS");

        JsonNode managerView = body(get("/api/analytics/operating/aftersales")
                .header("Authorization", "Bearer " + aftersalesManager)
                .param("period", "2026-12"));
        assertThat(managerView.get("costVisible").asBoolean()).isTrue();
        assertThat(metricCents(managerView, "AFTERSALES_DIRECT_MARGIN"))
                .isEqualTo(metricCents(full, "AFTERSALES_DIRECT_MARGIN"));

        JsonNode advisorView = body(get("/api/analytics/operating/aftersales")
                .header("Authorization", "Bearer " + serviceAdvisor)
                .param("period", "2026-12"));
        assertThat(advisorView.get("costVisible").asBoolean()).isFalse();
        assertThat(metricCount(advisorView, "AFTERSALES_VISIT_COUNT"))
                .isEqualTo(metricCount(full, "AFTERSALES_VISIT_COUNT"));
        assertThat(advisorView.toString()).doesNotContain("fifoCostCents", "partStockCostCents",
                "slowMovingCostCents", "directMarginCents", "partMarginRate", "AFTERSALES_FIFO_COST",
                "AFTERSALES_DIRECT_MARGIN", "AFTERSALES_PART_STOCK_COST", "stockCostCents");
        JsonNode advisorSlow = body(get("/api/analytics/operating/drilldown")
                .header("Authorization", "Bearer " + serviceAdvisor)
                .param("drillType", "AFTERSALES_SLOW_PARTS")
                .param("period", "2026-12"));
        assertThat(advisorSlow.get("rows").toString()).doesNotContain("stockCostCents");
        mockMvc.perform(get("/api/analytics/export")
                        .header("Authorization", "Bearer " + serviceAdvisor)
                        .param("report", "AFTERSALES")
                        .param("period", "2026-12"))
                .andExpect(status().isForbidden());
    }

    @Test
    void crmFunnelRoiCareRetentionAndSalesSelfIsolation() throws Exception {
        String admin = login(1001, "admin-a");
        String storeGm = login(1001, "gm-a1");
        String sales = login(1001, "sales-a1");

        JsonNode full = body(get("/api/analytics/operating/crm")
                .header("Authorization", "Bearer " + admin)
                .param("period", "2026-12"));
        assertThat(full.get("selfOnly").asBoolean()).isFalse();
        assertThat(metricCount(full, "CRM_LEAD_COUNT")).isGreaterThanOrEqualTo(5L);
        assertThat(metricCount(full, "CRM_ORDERED_COUNT")).isGreaterThanOrEqualTo(1L);
        assertThat(metricCount(full, "CRM_LOST_COUNT")).isGreaterThanOrEqualTo(1L);
        assertThat(metricCents(full, "CRM_AD_SPEND_CENTS")).isGreaterThanOrEqualTo(1200000L);
        assertThat(full.get("channelRanking").toString()).contains("懂车帝", "抖音");
        assertThat(full.get("metrics").toString()).contains("CRM_DEAL_REVENUE_CENTS");
        assertThat(full.get("channelRanking").toString()).contains("roi", "revenueRoi", "dealGrossMarginCents");
        assertThat(full.get("careStats").toString()).contains("fulfillmentRate", "overdueRate",
                "appointmentArrivalRate");
        assertThat(full.get("metrics").toString()).contains("CRM_CARE_FULFILLMENT_RATE",
                "CRM_CARE_OVERDUE_RATE", "CRM_CARE_APPT_ARRIVAL_RATE");
        assertThat(full.get("retention").toString()).contains("SELF_RETAINED", "CROSS_STORE", "DORMANT");
        assertThat(full.get("leads").toString()).contains("LEAD-DEMO-OTHER-OWNER");

        JsonNode storeView = body(get("/api/analytics/operating/crm")
                .header("Authorization", "Bearer " + storeGm)
                .param("period", "2026-12"));
        assertThat(storeView.get("leads").toString()).doesNotContain("LEAD-DEMO-STORE2");
        assertThat(storeView.get("retention").toString()).contains("CROSS_STORE", "DORMANT");

        JsonNode salesView = body(get("/api/analytics/operating/crm")
                .header("Authorization", "Bearer " + sales)
                .param("period", "2026-12")
                .param("storeId", "1102"));
        assertThat(salesView.get("selfOnly").asBoolean()).isTrue();
        assertThat(salesView.get("channelRanking")).isEmpty();
        assertThat(salesView.get("careStats")).isEmpty();
        assertThat(salesView.get("retention")).isEmpty();
        assertThat(salesView.toString()).doesNotContain("adSpendCents", "dealGrossMarginCents",
                "CRM_AD_SPEND_CENTS", "CRM_CHANNEL_ROI", "LEAD-DEMO-OTHER-OWNER");
        for (JsonNode lead : salesView.get("leads")) {
            assertThat(lead.get("ownerUserId").asLong()).isEqualTo(3002L);
        }

        mockMvc.perform(get("/api/analytics/operating/drilldown")
                        .header("Authorization", "Bearer " + sales)
                        .param("drillType", "CRM_DORMANT_VEHICLES")
                        .param("period", "2026-12"))
                .andExpect(status().isForbidden());
        assertThat(metricCount(salesView, "CRM_LEAD_COUNT")).isLessThan(metricCount(full, "CRM_LEAD_COUNT"));
    }

    @Test
    void aftersalesAndCrmDrilldownsCsvAuditWhitelistAndRecalcIdempotency() throws Exception {
        String admin = login(1001, "admin-a");
        String gfinance = login(1001, "gfinance-a");
        String sales = login(1001, "sales-a1");

        for (String drillType : List.of("AFTERSALES_WORK_ORDERS", "AFTERSALES_REWORK",
                "AFTERSALES_SLOW_PARTS", "AFTERSALES_LOW_STOCK")) {
            JsonNode drill = body(get("/api/analytics/operating/drilldown")
                    .header("Authorization", "Bearer " + gfinance)
                    .param("drillType", drillType)
                    .param("period", "2026-12"));
            assertThat(drill.get("total").asLong()).isGreaterThan(0L);
        }
        for (String drillType : List.of("CRM_LEADS", "CRM_OVERDUE_CARE",
                "CRM_CROSS_STORE_RETENTION", "CRM_DORMANT_VEHICLES")) {
            JsonNode drill = body(get("/api/analytics/operating/drilldown")
                    .header("Authorization", "Bearer " + gfinance)
                    .param("drillType", drillType)
                    .param("period", "2026-12"));
            assertThat(drill.get("total").asLong()).isGreaterThan(0L);
        }

        long exportAuditBefore = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log
                WHERE tenant_id = 1001 AND category = 'SENSITIVE_READ' AND action = 'ANALYTICS_EXPORTED'
                """, Long.class);
        MvcResult aftersalesCsv = mockMvc.perform(get("/api/analytics/export")
                        .header("Authorization", "Bearer " + gfinance)
                        .param("report", "AFTERSALES")
                        .param("drillType", "AFTERSALES_WORK_ORDERS")
                        .param("period", "2026-12"))
                .andExpect(status().isOk()).andReturn();
        byte[] aftersalesBytes = aftersalesCsv.getResponse().getContentAsByteArray();
        assertThat((aftersalesBytes[0] & 0xFF)).isEqualTo(0xEF);
        assertThat((aftersalesBytes[1] & 0xFF)).isEqualTo(0xBB);
        assertThat((aftersalesBytes[2] & 0xFF)).isEqualTo(0xBF);
        String aftersalesText = new String(aftersalesBytes, StandardCharsets.UTF_8);
        assertThat(aftersalesText).contains("workOrderId,workOrderNo", "WO-DEMO-REWORK-001");
        assertThat(aftersalesText).contains("400.00");

        MvcResult crmCsv = mockMvc.perform(get("/api/analytics/export")
                        .header("Authorization", "Bearer " + gfinance)
                        .param("report", "CRM")
                        .param("drillType", "CRM_LEADS")
                        .param("period", "2026-12"))
                .andExpect(status().isOk()).andReturn();
        assertThat(new String(crmCsv.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8))
                .contains("leadId,storeId,leadNo", "LEAD-8301");
        long exportAuditAfter = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_audit_log
                WHERE tenant_id = 1001 AND category = 'SENSITIVE_READ' AND action = 'ANALYTICS_EXPORTED'
                """, Long.class);
        assertThat(exportAuditAfter).isEqualTo(exportAuditBefore + 2);
        mockMvc.perform(get("/api/analytics/export")
                        .header("Authorization", "Bearer " + sales)
                        .param("report", "CRM")
                        .param("period", "2026-12"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/analytics/query")
                        .header("Authorization", "Bearer " + gfinance)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"domain":"AFTERSALES","metricCodes":["AFTERSALES_VISIT_COUNT",
                                 "AFTERSALES_DIRECT_MARGIN"],"timeCaliber":"SETTLEMENT",
                                 "groupBy":"NONE","filters":{"period":"2026-12"}}
                                """))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/analytics/query")
                        .header("Authorization", "Bearer " + gfinance)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"domain":"CRM","metricCodes":["CRM_LEAD_COUNT","CRM_CHANNEL_ROI"],
                                 "timeCaliber":"SETTLEMENT","groupBy":"NONE","filters":{"period":"2026-12"}}
                                """))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/analytics/query")
                        .header("Authorization", "Bearer " + sales)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"domain":"AFTERSALES","metricCodes":["AFTERSALES_VISIT_COUNT"],
                                 "filters":{"period":"2026-12"}}
                                """))
                .andExpect(status().isForbidden());

        LocalDate statDate = LocalDate.parse("2026-12-15");
        jdbcTemplate.update("""
                DELETE FROM ana_daily_aftersales_summary
                WHERE tenant_id = 1001 AND store_id = 1101 AND stat_date = ?
                """, statDate);
        jdbcTemplate.update("""
                DELETE FROM ana_daily_crm_funnel_summary
                WHERE tenant_id = 1001 AND store_id = 1101 AND stat_date = ?
                """, statDate);
        jdbcTemplate.update("""
                INSERT INTO ana_daily_aftersales_summary
                (id, tenant_id, store_id, stat_date, repair_type, visit_count, net_revenue_cents,
                 labor_revenue_cents, part_revenue_cents, fifo_cost_cents, direct_margin_cents,
                 rework_count, reversal_count, reversal_refund_cents, reversal_supplement_cents,
                 part_outbound_cost_cents, created_at, updated_at)
                VALUES (999101, 1001, 1101, ?, 'MAINTENANCE', 99, 9900, 0, 0, 0, 9900, 0, 0, 0, 0, 0,
                        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, statDate);
        jdbcTemplate.update("""
                INSERT INTO ana_daily_crm_funnel_summary
                (id, tenant_id, store_id, stat_date, channel_id, campaign_id, new_lead_count,
                 following_lead_count, visited_lead_count, ordered_lead_count, lost_lead_count,
                 ad_spend_cents, deal_revenue_cents, deal_gross_margin_cents, care_due_count,
                 care_completed_count, care_overdue_count, care_appointed_count,
                 care_appointed_arrived_count, created_at, updated_at)
                VALUES (999102, 1001, 1101, ?, 8103, 8201, 99, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, statDate);
        String recalcBody = "{\"accountingPeriod\":\"2026-12\",\"storeId\":1101,\"statDate\":\"2026-12-15\"}";
        body(post("/api/analytics/recalc")
                .header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(recalcBody));
        long aftersalesVisitsAfterFirst = jdbcTemplate.queryForObject("""
                SELECT COALESCE(SUM(visit_count), 0) FROM ana_daily_aftersales_summary
                WHERE tenant_id = 1001 AND store_id = 1101 AND stat_date = ?
                """, Long.class, statDate);
        long crmLeadsAfterFirst = jdbcTemplate.queryForObject("""
                SELECT COALESCE(SUM(new_lead_count), 0) FROM ana_daily_crm_funnel_summary
                WHERE tenant_id = 1001 AND store_id = 1101 AND stat_date = ?
                """, Long.class, statDate);
        assertThat(aftersalesVisitsAfterFirst).isGreaterThanOrEqualTo(2L);
        assertThat(crmLeadsAfterFirst).isEqualTo(0L);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM ana_daily_aftersales_summary
                WHERE tenant_id = 1001 AND store_id = 1101 AND stat_date = ? AND id = 999101
                """, Integer.class, statDate)).isZero();

        body(post("/api/analytics/recalc")
                .header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(recalcBody));
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COALESCE(SUM(visit_count), 0) FROM ana_daily_aftersales_summary
                WHERE tenant_id = 1001 AND store_id = 1101 AND stat_date = ?
                """, Long.class, statDate)).isEqualTo(aftersalesVisitsAfterFirst);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COALESCE(SUM(new_lead_count), 0) FROM ana_daily_crm_funnel_summary
                WHERE tenant_id = 1001 AND store_id = 1101 AND stat_date = ?
                """, Long.class, statDate)).isEqualTo(crmLeadsAfterFirst);
    }

    @Test
    void architectureReadOnlyGuardsRemainEnforced() throws Exception {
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
                for (String table : List.of("SAL_", "FIN_", "VEH_", "MST_", "SYS_", "APR_", "CRM_", "AFT_")) {
                    for (String verb : List.of("INSERT INTO ", "UPDATE ", "DELETE FROM ")) {
                        assertThat(upper).doesNotContain(verb + table);
                    }
                }
            } else {
                assertThat(upper).doesNotContain("INSERT INTO", "UPDATE ", "DELETE FROM");
            }
            assertThat(upper).doesNotContain("INTERCEPTORIGNORE");
        }
        String schema = Files.readString(findRepoFile(
                "backend/erp-bootstrap/src/main/resources/db/init/common/V1__init_schema.sql"));
        assertThat(schema).contains("CREATE TABLE ana_daily_aftersales_summary",
                "CREATE TABLE ana_daily_crm_funnel_summary");
    }

    @Test
    void crmCampaignRankingKeepsTenantWideCampaignButIsolatesOtherTenants() throws Exception {
        String storeGm = login(1001, "gm-a1");
        jdbcTemplate.update("""
                INSERT INTO crm_campaign
                (id, tenant_id, store_id, campaign_code, campaign_name, channel_id, start_at, end_at,
                 budget_cents, actual_cost_cents, status, created_at, updated_at)
                VALUES (999201, 1001, 0, 'CAMP-TENANT-WIDE-TEST', '集团十二月投放', 8103,
                        TIMESTAMP '2026-12-01 00:00:00', TIMESTAMP '2026-12-31 23:59:59',
                        100000, 100000, 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """);
        jdbcTemplate.update("""
                INSERT INTO crm_campaign
                (id, tenant_id, store_id, campaign_code, campaign_name, channel_id, start_at, end_at,
                 budget_cents, actual_cost_cents, status, created_at, updated_at)
                VALUES (999202, 1002, 0, 'CAMP-OTHER-TENANT-TEST', '其他租户投放', 8103,
                        TIMESTAMP '2026-12-01 00:00:00', TIMESTAMP '2026-12-31 23:59:59',
                        100000, 100000, 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """);
        jdbcTemplate.update("""
                INSERT INTO crm_campaign
                (id, tenant_id, store_id, campaign_code, campaign_name, channel_id, start_at, end_at,
                 budget_cents, actual_cost_cents, status, created_at, updated_at)
                VALUES (999203, 1001, 1102, 'CAMP-OTHER-STORE-TEST', '其他门店投放', 8103,
                        TIMESTAMP '2026-12-01 00:00:00', TIMESTAMP '2026-12-31 23:59:59',
                        100000, 100000, 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """);
        analyticsCache.evictTenant(1001);
        try {
            JsonNode storeView = body(get("/api/analytics/operating/crm")
                    .header("Authorization", "Bearer " + storeGm)
                    .param("period", "2026-12")
                    .header("X-Store-Id", "1101"));
            assertThat(storeView.get("channelRanking").toString())
                    .contains("集团十二月投放")
                    .doesNotContain("其他租户投放", "其他门店投放");
        } finally {
            jdbcTemplate.update("DELETE FROM crm_campaign WHERE id IN (999201, 999202, 999203)");
            analyticsCache.evictTenant(1001);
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

    private JsonNode findRepairType(JsonNode response, String repairType) {
        for (JsonNode row : response.get("repairTypes")) {
            if (repairType.equals(row.get("repairType").asText())) {
                return row;
            }
        }
        return null;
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
