package com.ld.cardealer.assistant.prompt;

import com.cxl.ai.copilot.assistant.autoconfigure.AiAssistantProperties;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeModels;
import com.cxl.ai.copilot.assistant.prompt.PromptTemplateProvider;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ErpPromptAndSuggestionTest {

    @Test
    void systemPromptKeeps4sBusinessRulesAndRoutes() {
        ErpPromptTemplateProvider provider = new ErpPromptTemplateProvider(new AiAssistantProperties());
        PrincipalContext principal = new PrincipalContext("1001", "3002", "DEFAULT",
                Set.of("SALES_CONSULTANT"), Map.of("store", Set.of("1101")), false,
                PrincipalContext.ActorType.HUMAN);
        KnowledgeModels.Route route = new KnowledgeModels.Route("/sales-orders", "销售订单", "sales",
                List.of("SALES_CONSULTANT"), List.of(), List.of("新车订单满足什么条件才能交车？"), false);
        KnowledgeModels.Chunk chunk = new KnowledgeModels.Chunk("sales-1", "sales", "销售手册",
                "section-1", "交车条件", "sales", "help", 3, "PDI 通过后才能交车。", List.of());

        String prompt = provider.buildSystemPrompt(new PromptTemplateProvider.PromptContext(
                "4S 店车行集团 ERP", "/sales-orders", principal, null, null,
                List.of(route), List.of(chunk)));

        assertThat(prompt).contains("4S 店", "Grounded-only", "SALES_CONSULTANT", "销售订单 /sales-orders", "PDI 通过后才能交车");
        assertThat(provider.notCoveredMessage()).contains("跨店调拨");
        assertThat(provider.offlineSuffix()).contains("离线检索");
        assertThat(provider.streamErrorMessage()).isEqualTo("帮助助手暂时无法回答，请稍后重试。");
    }

    @Test
    void suggestionsFollowCurrentRoute() {
        ErpSuggestionProvider provider = new ErpSuggestionProvider();
        List<String> finance = provider.suggestedQuestions(null, "/finance/periods", List.of());
        List<String> defaultQuestions = provider.suggestedQuestions(null, "/dashboard", List.of());

        assertThat(finance).first().isEqualTo("日终对账差异怎么处理？");
        assertThat(finance).hasSizeBetween(3, 5);
        assertThat(defaultQuestions).contains("系统支持给员工算工资和个税吗？");
        assertThat(defaultQuestions).hasSize(5);
    }
}
