package com.ld.cardealer.agent.gateway;

import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.AiAuditSink;
import com.cxl.ai.copilot.core.security.AiRateLimiter;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiTool;
import com.cxl.ai.copilot.core.tool.AiToolRegistry;
import com.cxl.ai.copilot.mcp.autoconfigure.AgentMcpProperties;
import com.cxl.ai.copilot.mcp.gateway.AgentToolExecutionService;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.cxl.ai.copilot.mcp.security.AgentGrantActivityRecorder;
import com.cxl.ai.copilot.mcp.security.AgentTokenAuthenticator;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.assistant.spi.ErpPrincipalResolver;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 覆写 kit 的 AgentToolExecutionService，在 MCP 与 REST 工具执行及可见列表查询前后，
 * 统一将 PrincipalContext 桥接注入 ERP 的 TenantContext（actorType=AGENT, delegatedByUserId=userId），
 * 并在 finally 中恢复或清理，确保 8 个业务只读工具与 MyBatis-Plus 租户/门店拦截器无缝生效。
 */
@Component
public class ErpAgentToolExecutionService extends AgentToolExecutionService {

    public ErpAgentToolExecutionService(AgentMcpProperties properties,
                                        AiToolRegistry toolRegistry,
                                        PiiSanitizer piiSanitizer,
                                        AiRateLimiter rateLimiter,
                                        AiAuditSink auditSink,
                                        ObjectMapper objectMapper,
                                        AgentGrantActivityRecorder grantActivityRecorder) {
        super(properties, toolRegistry, piiSanitizer, rateLimiter, auditSink, objectMapper, grantActivityRecorder);
    }

    @Override
    public List<AiTool> listVisibleTools(AgentTokenAuthenticator.AuthenticatedAgent agent) {
        return withAgentTenantContext(agent, () -> super.listVisibleTools(agent));
    }

    @Override
    public ToolExecutionResult invoke(AgentTokenAuthenticator.AuthenticatedAgent agent,
                                      String toolName, Map<String, Object> arguments) {
        return withAgentTenantContext(agent, () -> {
            try {
                return super.invoke(agent, toolName, arguments);
            } catch (BizException ex) {
                throw new AiException(ex.getCode(), ex.getMessage());
            }
        });
    }

    private <T> T withAgentTenantContext(AgentTokenAuthenticator.AuthenticatedAgent agent, Supplier<T> action) {
        if (agent == null || agent.principal() == null) {
            return action.get();
        }
        TenantContext.CurrentUser previous = TenantContext.peek();
        TenantContext.CurrentUser bridged = toAgentCurrentUser(agent.principal());
        if (bridged == null) {
            return action.get();
        }
        TenantContext.set(bridged);
        try {
            return action.get();
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }

    public static TenantContext.CurrentUser toAgentCurrentUser(PrincipalContext principal) {
        if (principal == null) {
            return null;
        }
        long tenantId;
        long userId;
        try {
            tenantId = Long.parseLong(principal.tenantId());
            userId = Long.parseLong(principal.userId());
        } catch (RuntimeException ex) {
            return null;
        }
        List<Long> effectiveStoreIds = principal.scopeValues(ErpPrincipalResolver.SCOPE_STORE).stream()
                .map(value -> {
                    try {
                        return Long.parseLong(value);
                    } catch (NumberFormatException ex) {
                        return null;
                    }
                })
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        long currentStoreId = effectiveStoreIds.isEmpty() ? 0L : effectiveStoreIds.get(0);
        String dataScope = principal.superScope() ? "ALL_TENANT" : "REGION";
        List<String> roleCodes = principal.authorities().stream()
                .filter(auth -> auth != null && !auth.contains(":"))
                .toList();
        return new TenantContext.CurrentUser(
                tenantId,
                userId,
                "agent-delegated-" + userId,
                currentStoreId,
                roleCodes,
                dataScope,
                "AGENT",
                userId,
                effectiveStoreIds,
                false
        );
    }
}
