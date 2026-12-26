package com.ld.cardealer.agent.tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.agent.tool.AgentPiiSanitizer;
import com.ld.cardealer.agent.tool.AgentRiskLevel;
import com.ld.cardealer.agent.tool.AgentToolContext;
import com.ld.cardealer.agent.tool.AgentToolResult;
import com.ld.cardealer.analytics.application.AnalyticsQueryService;
import com.ld.cardealer.analytics.application.AnalyticsQueryService.AnalyticsQueryResult;
import com.ld.cardealer.analytics.application.AnalyticsQueryService.AnalyticsQuerySpec;
import com.ld.cardealer.assistant.config.AssistantProperties;
import com.ld.cardealer.assistant.knowledge.KnowledgeBundleLoader;
import com.ld.cardealer.assistant.knowledge.KnowledgeBundleLoader.KnowledgeBundle;
import com.ld.cardealer.assistant.knowledge.KnowledgeModels;
import com.ld.cardealer.assistant.knowledge.KnowledgeSearchService;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AnalyticsAndHelpToolsTest {

    private final AgentPiiSanitizer sanitizer = new AgentPiiSanitizer(new ObjectMapper());

    @Test
    void queryAnalyticsMetricsRejectsUnauthorizedStoreId() {
        AnalyticsQueryService service = mock(AnalyticsQueryService.class);
        QueryAnalyticsMetricsTool tool = new QueryAnalyticsMetricsTool(service, sanitizer);
        AgentToolContext context = new AgentToolContext(currentUser(List.of("STORE_GM")), "demo-client", 9001L,
                List.of(1101L));
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("domain", "OPERATING");
        arguments.put("metricCodes", List.of("DELIVERY_COUNT"));
        arguments.put("filters", Map.of("storeId", 1102, "period", "2026-12"));

        assertThatThrownBy(() -> tool.execute(context, arguments))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("authorized Agent store subset")
                .extracting(ex -> ((BizException) ex).getCode()).isEqualTo(403);
        verifyNoInteractions(service);
    }

    @Test
    void queryAnalyticsMetricsPassesSpecAndSanitizesResult() {
        AnalyticsQueryService service = mock(AnalyticsQueryService.class);
        when(service.query(any())).thenReturn(new AnalyticsQueryResult(
                "OPERATING", "DELIVERY", "SNAPSHOT", List.of("DELIVERY_COUNT"),
                List.of(Map.of("code", "DELIVERY_COUNT", "label", "交车量", "count", 12L)),
                List.of(Map.of("customerName", "张三", "mobile", "13812345678")),
                List.of("customerName", "mobile")));
        QueryAnalyticsMetricsTool tool = new QueryAnalyticsMetricsTool(service, sanitizer);
        assertThat(tool.name()).isEqualTo("query_analytics_metrics");
        assertThat(tool.riskLevel()).isEqualTo(AgentRiskLevel.L1_READ);
        AgentToolContext context = new AgentToolContext(currentUser(List.of("STORE_GM")), "demo-client", 9001L,
                List.of(1101L));
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("domain", "operating");
        arguments.put("metricCodes", List.of("DELIVERY_COUNT"));
        arguments.put("timeCaliber", "delivery");
        arguments.put("marginCaliber", "snapshot");
        arguments.put("groupBy", "STORE");
        arguments.put("consolidated", true);
        arguments.put("filters", new LinkedHashMap<>(Map.of("period", "2026-12")));

        AgentToolResult result = tool.execute(context, arguments);

        assertThat(result.success()).isTrue();
        assertThat(result.data()).containsEntry("domain", "OPERATING")
                .containsEntry("timeCaliber", "DELIVERY")
                .containsEntry("marginCaliber", "SNAPSHOT");
        assertThat(String.valueOf(result.data().get("rows")))
                .contains("138****5678").doesNotContain("13812345678");
        ArgumentCaptor<AnalyticsQuerySpec> captor = ArgumentCaptor.forClass(AnalyticsQuerySpec.class);
        verify(service).query(captor.capture());
        AnalyticsQuerySpec spec = captor.getValue();
        assertThat(spec.domain()).isEqualTo("OPERATING");
        assertThat(spec.metricCodes()).containsExactly("DELIVERY_COUNT");
        assertThat(spec.timeCaliber()).isEqualTo("delivery");
        assertThat(spec.marginCaliber()).isEqualTo("snapshot");
        assertThat(spec.groupBy()).isEqualTo("STORE");
        assertThat(spec.consolidated()).isTrue();
        assertThat(spec.filters()).containsEntry("period", "2026-12").containsEntry("storeId", 1101L);
    }

    @Test
    void queryAnalyticsMetricsRejectsMissingDomain() {
        AnalyticsQueryService service = mock(AnalyticsQueryService.class);
        QueryAnalyticsMetricsTool tool = new QueryAnalyticsMetricsTool(service, sanitizer);
        AgentToolContext context = new AgentToolContext(currentUser(List.of("STORE_GM")), "demo-client", 9001L,
                List.of(1101L));

        assertThatThrownBy(() -> tool.execute(context, Map.of("metricCodes", List.of("DELIVERY_COUNT"))))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("domain");
        verifyNoInteractions(service);
    }

    @Test
    void searchHelpDocsReturnsHitsAndOnlyPermittedRoutes() {
        KnowledgeSearchService service = knowledgeSearchService();
        SearchErpHelpDocsTool tool = new SearchErpHelpDocsTool(service, sanitizer);
        assertThat(tool.name()).isEqualTo("search_erp_help_docs");
        assertThat(tool.riskLevel()).isEqualTo(AgentRiskLevel.L1_READ);
        AgentToolContext context = new AgentToolContext(currentUser(List.of("SALES_CONSULTANT")), "demo-client",
                9001L, List.of(1101L));

        AgentToolResult result = tool.execute(context, Map.of("query", "客户主档", "module", "master"));

        assertThat(result.success()).isTrue();
        assertThat(result.data()).containsEntry("searchMode", "BM25");
        List<?> hits = (List<?>) result.data().get("hits");
        assertThat(hits).hasSize(1);
        assertThat(String.valueOf(hits.getFirst())).contains("客户主档").contains("138****5678")
                .doesNotContain("13812345678");
        List<?> routes = (List<?>) result.data().get("routes");
        assertThat(routes).hasSize(1);
        assertThat(String.valueOf(routes.getFirst())).contains("/master/customers")
                .doesNotContain("/finance/periods");
    }

    @Test
    void searchHelpDocsValidatesQueryAndLimit() {
        KnowledgeSearchService service = mock(KnowledgeSearchService.class);
        when(service.search(any(), any(), any(Integer.class), any())).thenReturn(
                new KnowledgeModels.SearchResult(List.of(), "BM25"));
        when(service.lookupPermittedRoutes(any(), any(), any(Integer.class))).thenReturn(List.of());
        SearchErpHelpDocsTool tool = new SearchErpHelpDocsTool(service, sanitizer);
        AgentToolContext context = new AgentToolContext(currentUser(List.of("STORE_GM")), "demo-client", 9001L,
                List.of(1101L));

        assertThatThrownBy(() -> tool.execute(context, Map.of()))
                .isInstanceOf(BizException.class).hasMessageContaining("query");
        assertThatThrownBy(() -> tool.execute(context, Map.of("query", "  ")))
                .isInstanceOf(BizException.class).hasMessageContaining("query");
        assertThatThrownBy(() -> tool.execute(context, Map.of("query", "交车", "limit", 11)))
                .isInstanceOf(BizException.class).hasMessageContaining("10");
        assertThatThrownBy(() -> tool.execute(context, Map.of("query", "交车", "limit", 0)))
                .isInstanceOf(BizException.class).hasMessageContaining("1");
        verifyNoInteractions(service);

        AgentToolResult result = tool.execute(context, Map.of("query", "交车"));
        assertThat(result.success()).isTrue();
        verify(service).search("交车", null, 5, List.of());
    }

    private KnowledgeSearchService knowledgeSearchService() {
        KnowledgeModels.Chunk chunk = new KnowledgeModels.Chunk(
                "master-customers-1", "master-customers", "客户主档操作", "section-1", "客户主档",
                "master", "help", 3, "进入客户主档，可维护客户手机号 13812345678。");
        List<KnowledgeModels.Route> routes = List.of(
                new KnowledgeModels.Route("/master/customers", "客户主档", "master",
                        List.of("SALES_CONSULTANT", "STORE_GM"), false),
                new KnowledgeModels.Route("/finance/periods", "账期管理", "finance",
                        List.of("STORE_FINANCE", "GROUP_FINANCE"), false));
        KnowledgeBundleLoader loader = new KnowledgeBundleLoader(new ObjectMapper(), new AssistantProperties()) {
            @Override
            public KnowledgeBundle bundle() {
                return new KnowledgeBundle(null, List.of(chunk), routes, List.of(), List.of(), List.of(), "", false);
            }
        };
        return new KnowledgeSearchService(loader);
    }

    private TenantContext.CurrentUser currentUser(List<String> roles) {
        return new TenantContext.CurrentUser(1001L, 3002L, "sales-a1", 1101L, roles,
                "STORE", "AGENT", 3002L, List.of(1101L), false);
    }
}
