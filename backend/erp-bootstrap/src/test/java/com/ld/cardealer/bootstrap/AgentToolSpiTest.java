package com.ld.cardealer.bootstrap;

import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiTool;
import com.cxl.ai.copilot.core.tool.AiToolChannel;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRegistry;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.core.tool.PaginationGuard;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.agent.gateway.ErpAgentToolExecutionService;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AgentToolSpiTest {

    private final PiiSanitizer sanitizer = new PiiSanitizer(new ObjectMapper());

    @Test
    void registryFiltersToolsByCurrentUserAuthorities() {
        AiTool publicTool = stubTool("public.tool", List.of());
        AiTool managerTool = stubTool("manager.tool", List.of("STORE_GM"));
        AiToolRegistry registry = new AiToolRegistry(List.of(publicTool, managerTool));

        PrincipalContext consultant = new PrincipalContext(
                "1001", "3002", PrincipalContext.DEFAULT_AUDIENCE,
                Set.of("SALES_CONSULTANT"), Map.of("store", Set.of("1101")), false, PrincipalContext.ActorType.AGENT);
        PrincipalContext manager = new PrincipalContext(
                "1001", "3005", PrincipalContext.DEFAULT_AUDIENCE,
                Set.of("STORE_GM"), Map.of("store", Set.of("1101")), false, PrincipalContext.ActorType.AGENT);

        assertThat(registry.visibleTools(consultant, AiToolChannel.MCP)).extracting(AiTool::name)
                .containsExactly("public.tool");
        assertThat(registry.visibleTools(manager, AiToolChannel.MCP)).extracting(AiTool::name)
                .containsExactly("public.tool", "manager.tool");
        assertThat(registry.findVisible("manager.tool", consultant, AiToolChannel.MCP)).isEmpty();
        assertThat(registry.findVisible("manager.tool", manager, AiToolChannel.MCP)).isPresent();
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
        PaginationGuard.Page defaults = PaginationGuard.resolve(Map.of());
        assertThat(defaults.page()).isEqualTo(1);
        assertThat(defaults.size()).isEqualTo(20);

        PaginationGuard.Page explicit = PaginationGuard.resolve(Map.of("page", 2, "size", 50));
        assertThat(explicit.page()).isEqualTo(2);
        assertThat(explicit.size()).isEqualTo(50);
        assertThat(explicit.offset()).isEqualTo(50);

        assertThat(PaginationGuard.clamp(Map.of("page", 1, "size", 200)).size())
                .isEqualTo(PaginationGuard.MAX_SIZE);
        assertThatThrownBy(() -> PaginationGuard.resolve(Map.of("size", 200)))
                .hasMessageContaining("50");
    }

    @Test
    void erpAgentBridgeMapsPrincipalToDelegatedTenantContext() {
        PrincipalContext principal = new PrincipalContext(
                "1001", "3005", PrincipalContext.DEFAULT_AUDIENCE,
                Set.of("STORE_GM", "erp:l1:read"), Map.of("store", Set.of("1101")), false,
                PrincipalContext.ActorType.AGENT);

        TenantContext.CurrentUser effective = ErpAgentToolExecutionService.toAgentCurrentUser(principal);
        assertThat(effective).isNotNull();
        assertThat(effective.tenantId()).isEqualTo(1001L);
        assertThat(effective.userId()).isEqualTo(3005L);
        assertThat(effective.actorType()).isEqualTo("AGENT");
        assertThat(effective.delegatedByUserId()).isEqualTo(3005L);
        assertThat(effective.permittedStoreIds()).containsExactly(1101L);
        assertThat(effective.currentStoreId()).isEqualTo(1101L);
        assertThat(effective.roleCodes()).containsExactly("STORE_GM");
        assertThat(effective.hasAllTenantScope()).isFalse();
    }

    private AiTool stubTool(String name, List<String> authorities) {
        return new AiTool() {
            @Override
            public String name() { return name; }
            @Override
            public String title() { return name; }
            @Override
            public String description() { return name; }
            @Override
            public AiToolRiskLevel riskLevel() { return AiToolRiskLevel.L1_READ; }
            @Override
            public String inputSchemaJson() { return "{\"type\":\"object\"}"; }
            @Override
            public List<String> requiredAuthorities() { return authorities; }
            @Override
            public ToolExecutionResult execute(AiToolContext context, Map<String, Object> arguments) {
                return ToolExecutionResult.ok(Map.of());
            }
        };
    }
}
