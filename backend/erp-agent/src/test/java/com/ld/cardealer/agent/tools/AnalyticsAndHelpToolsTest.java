package com.ld.cardealer.agent.tools;

import com.cxl.ai.copilot.assistant.autoconfigure.AiAssistantProperties;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeBundleLoader;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeBundleLoader.KnowledgeBundle;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeModels;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeSearchService;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiToolChannel;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.analytics.application.AnalyticsQueryService;
import com.ld.cardealer.analytics.application.AnalyticsQueryService.AnalyticsQueryResult;
import com.ld.cardealer.analytics.application.AnalyticsQueryService.AnalyticsQuerySpec;
import com.ld.cardealer.common.BizException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AnalyticsAndHelpToolsTest {

    private final PiiSanitizer sanitizer = new PiiSanitizer(new ObjectMapper());

    @Test
    void queryAnalyticsMetricsRejectsUnauthorizedStoreId() {
        AnalyticsQueryService service = mock(AnalyticsQueryService.class);
        QueryAnalyticsMetricsTool tool = new QueryAnalyticsMetricsTool(service, sanitizer);
        AiToolContext context = toolContext(List.of("STORE_GM"), List.of(1101L));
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
    @SuppressWarnings("unchecked")
    void queryAnalyticsMetricsPassesSpecAndSanitizesResult() {
        AnalyticsQueryService service = mock(AnalyticsQueryService.class);
        when(service.query(any())).thenReturn(new AnalyticsQueryResult(
                "OPERATING", "DELIVERY", "SNAPSHOT", List.of("DELIVERY_COUNT"),
                List.of(Map.of("code", "DELIVERY_COUNT", "label", "交车量", "count", 12L)),
                List.of(Map.of("customerName", "张三", "mobile", "13812345678")),
                List.of("customerName", "mobile")));
        QueryAnalyticsMetricsTool tool = new QueryAnalyticsMetricsTool(service, sanitizer);
        assertThat(tool.name()).isEqualTo("query_analytics_metrics");
        assertThat(tool.riskLevel()).isEqualTo(AiToolRiskLevel.L1_READ);
        AiToolContext context = toolContext(List.of("STORE_GM"), List.of(1101L));
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("domain", "operating");
        arguments.put("metricCodes", List.of("DELIVERY_COUNT"));
        arguments.put("timeCaliber", "delivery");
        arguments.put("marginCaliber", "snapshot");
        arguments.put("groupBy", "STORE");
        arguments.put("consolidated", true);
        arguments.put("filters", new LinkedHashMap<>(Map.of("period", "2026-12")));

        ToolExecutionResult result = tool.execute(context, arguments);
        Map<String, Object> data = (Map<String, Object>) result.data();

        assertThat(result.success()).isTrue();
        assertThat(data).containsEntry("domain", "OPERATING")
                .containsEntry("timeCaliber", "DELIVERY")
                .containsEntry("marginCaliber", "SNAPSHOT");
        assertThat(String.valueOf(data.get("rows")))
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
        AiToolContext context = toolContext(List.of("STORE_GM"), List.of(1101L));

        assertThatThrownBy(() -> tool.execute(context, Map.of("metricCodes", List.of("DELIVERY_COUNT"))))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("domain");
        verifyNoInteractions(service);
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchHelpDocsReturnsHitsAndOnlyPermittedRoutes() {
        KnowledgeSearchService service = knowledgeSearchService();
        SearchErpHelpDocsTool tool = new SearchErpHelpDocsTool(service, sanitizer);
        assertThat(tool.name()).isEqualTo("search_erp_help_docs");
        assertThat(tool.riskLevel()).isEqualTo(AiToolRiskLevel.L1_READ);
        AiToolContext context = toolContext(List.of("SALES_CONSULTANT"), List.of(1101L));

        ToolExecutionResult result = tool.execute(context, Map.of("query", "客户主档", "module", "master"));
        Map<String, Object> data = (Map<String, Object>) result.data();

        assertThat(result.success()).isTrue();
        assertThat(data).containsEntry("searchMode", "BM25");
        List<?> hits = (List<?>) data.get("hits");
        assertThat(hits).hasSize(1);
        assertThat(String.valueOf(hits.getFirst())).contains("客户主档").contains("138****5678")
                .doesNotContain("13812345678");
        List<?> routes = (List<?>) data.get("routes");
        assertThat(routes).hasSize(1);
        assertThat(String.valueOf(routes.getFirst())).contains("/master/customers")
                .doesNotContain("/finance/periods");
    }

    @Test
    void searchHelpDocsValidatesQueryAndLimit() {
        KnowledgeSearchService service = mock(KnowledgeSearchService.class);
        when(service.search(any(), any(), any(), anyInt(), any())).thenReturn(
                new KnowledgeModels.SearchResult(List.of(), "BM25"));
        when(service.lookupPermittedRoutes(any(), any(), anyInt())).thenReturn(List.of());
        SearchErpHelpDocsTool tool = new SearchErpHelpDocsTool(service, sanitizer);
        AiToolContext context = toolContext(List.of("STORE_GM"), List.of(1101L));

        assertThatThrownBy(() -> tool.execute(context, Map.of()))
                .isInstanceOf(BizException.class).hasMessageContaining("query");
        assertThatThrownBy(() -> tool.execute(context, Map.of("query", "  ")))
                .isInstanceOf(BizException.class).hasMessageContaining("query");
        assertThatThrownBy(() -> tool.execute(context, Map.of("query", "交车", "limit", 11)))
                .isInstanceOf(BizException.class).hasMessageContaining("10");
        assertThatThrownBy(() -> tool.execute(context, Map.of("query", "交车", "limit", 0)))
                .isInstanceOf(BizException.class).hasMessageContaining("1");
        verifyNoInteractions(service);

        ToolExecutionResult result = tool.execute(context, Map.of("query", "交车"));
        assertThat(result.success()).isTrue();
        verify(service).search(context.principal(), "交车", null, 5, List.of());
    }

    private KnowledgeSearchService knowledgeSearchService() {
        KnowledgeModels.Chunk chunk = new KnowledgeModels.Chunk(
                "master-customers-1", "master-customers", "客户主档操作", "section-1", "客户主档",
                "master", "help", 3, "进入客户主档，可维护客户手机号 13812345678。", List.of());
        List<KnowledgeModels.Route> routes = List.of(
                new KnowledgeModels.Route("/master/customers", "客户主档", "master",
                        List.of("SALES_CONSULTANT", "STORE_GM"), List.of(), List.of(), false),
                new KnowledgeModels.Route("/finance/periods", "账期管理", "finance",
                        List.of("STORE_FINANCE", "GROUP_FINANCE"), List.of(), List.of(), false));
        KnowledgeBundleLoader loader = new KnowledgeBundleLoader(new ObjectMapper(), new AiAssistantProperties()) {
            @Override
            public KnowledgeBundle bundle() {
                return new KnowledgeBundle(null, List.of(chunk), routes, List.of(), List.of(), List.of(), "", false);
            }
        };
        return new KnowledgeSearchService(loader);
    }

    private AiToolContext toolContext(List<String> roles, List<Long> allowedStores) {
        Set<String> stores = allowedStores.stream().map(String::valueOf)
                .collect(java.util.stream.Collectors.toCollection(java.util.LinkedHashSet::new));
        PrincipalContext principal = new PrincipalContext(
                "1001", "3002", PrincipalContext.DEFAULT_AUDIENCE,
                Set.copyOf(roles), Map.of("store", stores), false, PrincipalContext.ActorType.AGENT);
        return new AiToolContext(principal, AiToolChannel.MCP, "demo-client", "9001");
    }
}
