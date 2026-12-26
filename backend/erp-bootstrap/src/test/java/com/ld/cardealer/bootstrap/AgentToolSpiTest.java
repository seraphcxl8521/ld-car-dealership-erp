package com.ld.cardealer.bootstrap;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.agent.oauth.AgentAuthContext;
import com.ld.cardealer.agent.tool.AgentPaginationGuard;
import com.ld.cardealer.agent.tool.AgentPiiSanitizer;
import com.ld.cardealer.agent.tool.AgentRiskLevel;
import com.ld.cardealer.agent.tool.AgentTool;
import com.ld.cardealer.agent.tool.AgentToolContext;
import com.ld.cardealer.agent.tool.AgentToolRegistry;
import com.ld.cardealer.agent.tool.AgentToolResult;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AgentToolSpiTest {

    private final AgentPiiSanitizer sanitizer = new AgentPiiSanitizer(new ObjectMapper());

    @Test
    void registryFiltersToolsByCurrentUserPermissions() {
        AgentTool publicTool = stubTool("public.tool", List.of());
        AgentTool managerTool = stubTool("manager.tool", List.of("role:STORE_GM"));
        AgentToolRegistry registry = new AgentToolRegistry(List.of(publicTool, managerTool));

        TenantContext.CurrentUser consultant = new TenantContext.CurrentUser(
                1001L, 3002L, "sales-a1", 1101L, List.of("SALES_CONSULTANT"));
        TenantContext.CurrentUser manager = new TenantContext.CurrentUser(
                1001L, 3005L, "gm-a1", 1101L, List.of("STORE_GM"));

        assertThat(registry.visibleTools(consultant)).extracting(AgentTool::name)
                .containsExactly("public.tool");
        assertThat(registry.visibleTools(manager)).extracting(AgentTool::name)
                .containsExactly("public.tool", "manager.tool");
        assertThat(registry.findVisible("manager.tool", consultant)).isEmpty();
        assertThat(registry.findVisible("manager.tool", manager)).isPresent();
        assertThat(registry.find("manager.tool")).isPresent();
    }

    @Test
    void sanitizerMasksMobileAndIdCardRecursively() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("mobile", "13812345678");
        row.put("contactPhone", "13900001111");
        row.put("idCardNo", "310101199001011234");
        row.put("remark", "客户手机 13700002222，身份证 320101198001019876");
        row.put("nested", List.of(Map.of("customerMobile", "13600003333")));
        row.put("amountCents", 123456L);

        Map<String, Object> sanitized = sanitizer.sanitizeMap(row);

        assertThat(sanitized.get("mobile")).isEqualTo("138****5678");
        assertThat(sanitized.get("contactPhone")).isEqualTo("139****1111");
        assertThat(sanitized.get("idCardNo")).isEqualTo("3101**********1234");
        assertThat(String.valueOf(sanitized.get("remark")))
                .contains("137****2222").contains("3201**********9876")
                .doesNotContain("13700002222", "320101198001019876");
        assertThat(String.valueOf(sanitized.get("nested")))
                .contains("136****3333").doesNotContain("13600003333");
        assertThat(sanitized.get("amountCents")).isEqualTo(123456L);
        assertThat(String.valueOf(sanitizer.sanitize("13812345678"))).isEqualTo("138****5678");
    }

    @Test
    void paginationGuardAppliesDefaultAndRejectsOversize() {
        AgentPaginationGuard.Page defaults = AgentPaginationGuard.resolve(Map.of());
        assertThat(defaults.page()).isEqualTo(1);
        assertThat(defaults.size()).isEqualTo(20);

        AgentPaginationGuard.Page explicit = AgentPaginationGuard.resolve(Map.of("page", 2, "size", 50));
        assertThat(explicit.page()).isEqualTo(2);
        assertThat(explicit.size()).isEqualTo(50);
        assertThat(explicit.offset()).isEqualTo(50);

        assertThat(AgentPaginationGuard.clamp(Map.of("page", 1, "size", 200)).size())
                .isEqualTo(AgentPaginationGuard.MAX_SIZE);
        assertThatThrownBy(() -> AgentPaginationGuard.resolve(Map.of("size", 200)))
                .hasMessageContaining("50");
    }

    @Test
    void agentAuthContextBindsDelegatedActorAndRejectsUnauthorizedStore() {
        TenantContext.CurrentUser base = new TenantContext.CurrentUser(
                1001L, 3005L, "gm-a1", 1101L, List.of("STORE_GM"), "STORE", "HUMAN", null,
                List.of(1101L, 1102L), false);
        AgentAuthContext context = new AgentAuthContext(
                "demo-mcp-client", 9001L, List.of(1101L), List.of("erp:l1:read"));

        TenantContext.CurrentUser effective = context.applyTo(base);
        assertThat(effective.actorType()).isEqualTo("AGENT");
        assertThat(effective.delegatedByUserId()).isEqualTo(3005L);
        assertThat(effective.permittedStoreIds()).containsExactly(1101L);
        assertThat(effective.currentStoreId()).isEqualTo(1101L);
        assertThat(effective.hasAllTenantScope()).isFalse();
        assertThat(context.hasScope("erp:l1:read")).isTrue();
        context.requireStore(1101L);
        assertThatThrownBy(() -> context.requireStore(1102L))
                .hasMessageContaining("authorized Agent store subset");

        TenantContext.CurrentUser moved = new TenantContext.CurrentUser(
                1001L, 3005L, "gm-a1", 1102L, List.of("STORE_GM"), "STORE", "HUMAN", null,
                List.of(1101L, 1102L), false);
        assertThat(context.applyTo(moved).currentStoreId()).isEqualTo(1101L);
    }

    private AgentTool stubTool(String name, List<String> permissions) {
        return new AgentTool() {
            @Override
            public String name() { return name; }
            @Override
            public String title() { return name; }
            @Override
            public String description() { return name; }
            @Override
            public AgentRiskLevel riskLevel() { return AgentRiskLevel.L1_READ; }
            @Override
            public String inputSchemaJson() { return "{\"type\":\"object\"}"; }
            @Override
            public List<String> requiredPermissions() { return permissions; }
            @Override
            public AgentToolResult execute(AgentToolContext context, Map<String, Object> arguments) {
                return AgentToolResult.ok(Map.of());
            }
        };
    }
}
