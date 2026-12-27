package com.ld.cardealer.agent.gateway;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.agent.config.AgentProperties;
import com.ld.cardealer.agent.domain.AgtOauthGrant;
import com.ld.cardealer.agent.infrastructure.AgtOauthGrantMapper;
import com.ld.cardealer.agent.oauth.AgentAuthContext;
import com.ld.cardealer.agent.tool.AgentPiiSanitizer;
import com.ld.cardealer.agent.tool.AgentRiskLevel;
import com.ld.cardealer.agent.tool.AgentTool;
import com.ld.cardealer.agent.tool.AgentToolContext;
import com.ld.cardealer.agent.tool.AgentToolRegistry;
import com.ld.cardealer.agent.tool.AgentToolResult;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.security.InMemoryRateLimiter;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class AgentToolExecutionServiceTest {

    private static final TenantContext.CurrentUser SALES_USER = new TenantContext.CurrentUser(
            1L, 100L, "销售顾问", 10L, List.of("SALES_CONSULTANT"), "STORE", "AGENT", 100L);
    private static final TenantContext.CurrentUser GM_USER = new TenantContext.CurrentUser(
            1L, 200L, "门店总经理", 10L, List.of("STORE_GM"), "STORE", "AGENT", 200L);

    private AgentProperties properties;
    private CapturingAuditService auditService;
    private AgtOauthGrantMapper grantMapper;
    private AgentPiiSanitizer sanitizer;

    @BeforeEach
    void setUp() {
        properties = new AgentProperties();
        auditService = new CapturingAuditService();
        grantMapper = mock(AgtOauthGrantMapper.class);
        sanitizer = new AgentPiiSanitizer(new ObjectMapper());
        TenantContext.set(SALES_USER);
        AgentAuthContext.set(new AgentAuthContext("client-a", null, List.of(10L), List.of("erp:l1:read")));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        AgentAuthContext.clear();
    }

    @Test
    void listVisibleToolsFiltersByCurrentUserPermissions() {
        AgentToolExecutionService service = serviceWith(List.of(
                tool("public_tool", List.of(), (ctx, args) -> AgentToolResult.ok(Map.of())),
                tool("gm_tool", List.of("role:STORE_GM"), (ctx, args) -> AgentToolResult.ok(Map.of()))));

        assertThat(service.listVisibleTools())
                .extracting(AgentTool::name)
                .containsExactly("public_tool");

        TenantContext.set(GM_USER);
        assertThat(service.listVisibleTools())
                .extracting(AgentTool::name)
                .containsExactly("public_tool", "gm_tool");
    }

    @Test
    void perMinuteRateLimitThrows429ExceptionAndAuditsFailure() {
        properties.getRateLimit().setPerMinute(1);
        properties.getRateLimit().setPerDay(100);
        AgentToolExecutionService service = serviceWith(List.of(
                tool("ping", List.of(), (ctx, args) -> AgentToolResult.ok(Map.of("ok", true)))));

        service.invoke("ping", Map.of());
        assertThatThrownBy(() -> service.invoke("ping", Map.of()))
                .isInstanceOf(AgentRateLimitException.class)
                .satisfies(ex -> {
                    AgentRateLimitException rateLimit = (AgentRateLimitException) ex;
                    assertThat(rateLimit.getRetryAfterSeconds()).isGreaterThanOrEqualTo(1);
                    assertThat(rateLimit.getMessage()).contains("per-minute");
                });

        assertThat(auditService.records).hasSize(2);
        AuditRecord last = auditService.records.get(1);
        assertThat(last.action).isEqualTo("AGENT_TOOL_PING");
        assertThat(last.result).isEqualTo("FAIL");
        assertThat(last.summary).contains("clientId=client-a", "result=FAIL", "latencyMs=");
    }

    @Test
    void perDayRateLimitThrows429ExceptionAndAuditsFailure() {
        properties.getRateLimit().setPerMinute(100);
        properties.getRateLimit().setPerDay(1);
        AgentToolExecutionService service = serviceWith(List.of(
                tool("ping", List.of(), (ctx, args) -> AgentToolResult.ok(Map.of("ok", true)))));

        service.invoke("ping", Map.of());
        assertThatThrownBy(() -> service.invoke("ping", Map.of()))
                .isInstanceOf(AgentRateLimitException.class)
                .satisfies(ex -> assertThat(((AgentRateLimitException) ex).getMessage())
                        .contains("daily"));

        assertThat(auditService.records).hasSize(2);
        assertThat(auditService.records.get(1).result).isEqualTo("FAIL");
    }

    @Test
    void successfulInvocationSanitizesArgumentsAndResultAndAudits() {
        properties.getRateLimit().setPerMinute(100);
        properties.getRateLimit().setPerDay(100);
        AgentToolExecutionService service = serviceWith(List.of(
                tool("customer_scan", List.of(), (ctx, args) -> AgentToolResult.ok(Map.of(
                        "customerMobile", "13812341234",
                        "idCardNo", "110101199001011234",
                        "summary", "联系客户 13912345678")))));

        AgentToolResult result = service.invoke("customer_scan",
                Map.of("mobile", "13812341234", "keyword", "王"));

        assertThat(result.success()).isTrue();
        assertThat(result.data().get("customerMobile")).isEqualTo("138****1234");
        assertThat(result.data().get("idCardNo")).isEqualTo("1101**********1234");
        assertThat(String.valueOf(result.data().get("summary"))).contains("139****5678");
        assertThat(String.valueOf(result.data())).doesNotContain("13812341234", "110101199001011234");

        assertThat(auditService.records).hasSize(1);
        AuditRecord record = auditService.records.get(0);
        assertThat(record.category).isEqualTo("SENSITIVE_READ");
        assertThat(record.action).isEqualTo("AGENT_TOOL_CUSTOMER_SCAN");
        assertThat(record.result).isEqualTo("SUCCESS");
        assertThat(record.summary)
                .contains("clientId=client-a", "result=SUCCESS", "latencyMs=", "138****1234", "王")
                .doesNotContain("13812341234");
    }

    @Test
    void failedInvocationWritesFailureAudit() {
        properties.getRateLimit().setPerMinute(100);
        properties.getRateLimit().setPerDay(100);
        AgentToolExecutionService service = serviceWith(List.of(
                tool("boom", List.of(), (ctx, args) -> {
                    throw new IllegalStateException("tool exploded");
                })));

        assertThatThrownBy(() -> service.invoke("boom", Map.of("keyword", "x")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("tool exploded");

        assertThat(auditService.records).hasSize(1);
        assertThat(auditService.records.get(0).action).isEqualTo("AGENT_TOOL_BOOM");
        assertThat(auditService.records.get(0).result).isEqualTo("FAIL");
        assertThat(auditService.records.get(0).summary).contains("result=FAIL", "latencyMs=");
    }

    @Test
    void missingOrForbiddenToolIsRejectedAndAudited() {
        properties.getRateLimit().setPerMinute(100);
        properties.getRateLimit().setPerDay(100);
        AgentToolExecutionService service = serviceWith(List.of(
                tool("gm_only", List.of("role:STORE_GM"), (ctx, args) -> AgentToolResult.ok(Map.of()))));

        assertThatThrownBy(() -> service.invoke("absent", Map.of()))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(404));
        assertThatThrownBy(() -> service.invoke("gm_only", Map.of()))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(403));

        assertThat(auditService.records).hasSize(2);
        assertThat(auditService.records).allSatisfy(record -> assertThat(record.result).isEqualTo("FAIL"));
        assertThat(auditService.records.get(0).action).isEqualTo("AGENT_TOOL_ABSENT");
        assertThat(auditService.records.get(1).action).isEqualTo("AGENT_TOOL_GM_ONLY");
    }

    @Test
    @SuppressWarnings("unchecked")
    void updatesGrantLastUsedAtWhenGrantIdPresent() {
        properties.getRateLimit().setPerMinute(100);
        properties.getRateLimit().setPerDay(100);
        AgentAuthContext.set(new AgentAuthContext("client-a", 55L, List.of(10L), List.of("erp:l1:read")));
        AgentToolExecutionService service = serviceWith(List.of(
                tool("ping", List.of(), (ctx, args) -> AgentToolResult.ok(Map.of("ok", true)))));

        service.invoke("ping", Map.of());

        ArgumentCaptor<AgtOauthGrant> captor = ArgumentCaptor.forClass(AgtOauthGrant.class);
        verify(grantMapper).updateById(captor.capture());
        assertThat(captor.getValue().getId()).isEqualTo(55L);
        assertThat(captor.getValue().getLastUsedAt()).isNotNull();
    }

    private AgentToolExecutionService serviceWith(List<AgentTool> tools) {
        return new AgentToolExecutionService(
                properties,
                new AgentToolRegistry(tools),
                sanitizer,
                new InMemoryRateLimiter(),
                auditService,
                grantMapper,
                new ObjectMapper());
    }

    private AgentTool tool(String name, List<String> permissions,
                           BiFunction<AgentToolContext, Map<String, Object>, AgentToolResult> executor) {
        return new AgentTool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String title() {
                return name;
            }

            @Override
            public String description() {
                return name;
            }

            @Override
            public AgentRiskLevel riskLevel() {
                return AgentRiskLevel.L1_READ;
            }

            @Override
            public String inputSchemaJson() {
                return "{\"type\":\"object\"}";
            }

            @Override
            public List<String> requiredPermissions() {
                return permissions;
            }

            @Override
            public AgentToolResult execute(AgentToolContext context, Map<String, Object> arguments) {
                return executor.apply(context, arguments);
            }
        };
    }

    private record AuditRecord(String category, String action, String targetType, Long targetId,
                               String bizNo, String vin, String summary, String result) {
    }

    private static class CapturingAuditService extends AuditService {
        private final List<AuditRecord> records = new ArrayList<>();

        CapturingAuditService() {
            super((JdbcTemplate) null);
        }

        @Override
        public void record(String category, String action, String targetType, Long targetId,
                           String bizNo, String vin, String summary, String result) {
            records.add(new AuditRecord(category, action, targetType, targetId, bizNo, vin, summary, result));
        }
    }
}
