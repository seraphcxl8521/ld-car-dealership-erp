package com.ld.cardealer.agent.gateway;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.agent.config.AgentProperties;
import com.ld.cardealer.agent.domain.AgtOauthGrant;
import com.ld.cardealer.agent.infrastructure.AgtOauthGrantMapper;
import com.ld.cardealer.agent.oauth.AgentAuthContext;
import com.ld.cardealer.agent.tool.AgentPiiSanitizer;
import com.ld.cardealer.agent.tool.AgentTool;
import com.ld.cardealer.agent.tool.AgentToolContext;
import com.ld.cardealer.agent.tool.AgentToolRegistry;
import com.ld.cardealer.agent.tool.AgentToolResult;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.security.RateLimiter;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class AgentToolExecutionService {

    private static final String DEFAULT_CLIENT_ID = "internal";
    private static final int MAX_ARGS_SUMMARY_LENGTH = 300;

    private final AgentProperties properties;
    private final AgentToolRegistry toolRegistry;
    private final AgentPiiSanitizer piiSanitizer;
    private final RateLimiter rateLimiter;
    private final AuditService auditService;
    private final AgtOauthGrantMapper grantMapper;
    private final ObjectMapper objectMapper;

    public AgentToolExecutionService(AgentProperties properties,
                                     AgentToolRegistry toolRegistry,
                                     AgentPiiSanitizer piiSanitizer,
                                     RateLimiter rateLimiter,
                                     AuditService auditService,
                                     AgtOauthGrantMapper grantMapper,
                                     ObjectMapper objectMapper) {
        this.properties = properties;
        this.toolRegistry = toolRegistry;
        this.piiSanitizer = piiSanitizer;
        this.rateLimiter = rateLimiter;
        this.auditService = auditService;
        this.grantMapper = grantMapper;
        this.objectMapper = objectMapper;
    }

    public List<AgentTool> listVisibleTools() {
        TenantContext.CurrentUser currentUser = TenantContext.require();
        return toolRegistry.visibleTools(currentUser);
    }

    public AgentToolResult invoke(String toolName, Map<String, Object> arguments) {
        long startedAt = System.nanoTime();
        if (!properties.isEnabled()) {
            throw BizException.forbidden("Agent gateway is disabled");
        }
        TenantContext.CurrentUser currentUser = TenantContext.require();
        AgentAuthContext authContext = AgentAuthContext.peek();
        String clientId = resolveClientId(authContext);
        Long grantId = authContext == null ? null : authContext.grantId();
        List<Long> allowedStoreIds = authContext == null ? List.of() : authContext.allowedStoreIds();
        Map<String, Object> safeArguments = arguments == null ? Map.of() : arguments;

        RateLimiter.Decision minute = rateLimiter.tryAcquire(
                "agent:min:" + currentUser.tenantId() + ":" + currentUser.userId() + ":" + clientId,
                properties.getRateLimit().getPerMinute(), 60);
        if (!minute.allowed()) {
            recordAudit(toolName, clientId, safeArguments, "FAIL", elapsedMs(startedAt));
            throw new AgentRateLimitException(minute.retryAfterSeconds(),
                    "Agent tool per-minute rate limit exceeded; retry after "
                            + minute.retryAfterSeconds() + " seconds");
        }
        RateLimiter.Decision day = rateLimiter.tryAcquire(
                "agent:day:" + currentUser.tenantId() + ":" + currentUser.userId() + ":" + clientId,
                properties.getRateLimit().getPerDay(), 86400);
        if (!day.allowed()) {
            recordAudit(toolName, clientId, safeArguments, "FAIL", elapsedMs(startedAt));
            throw new AgentRateLimitException(day.retryAfterSeconds(),
                    "Agent tool daily rate limit exceeded; retry after "
                            + day.retryAfterSeconds() + " seconds");
        }

        AgentTool tool = toolRegistry.find(toolName).orElse(null);
        if (tool == null) {
            recordAudit(toolName, clientId, safeArguments, "FAIL", elapsedMs(startedAt));
            throw BizException.notFound("Agent tool not found: " + toolName);
        }
        if (!tool.isVisibleTo(currentUser)) {
            recordAudit(toolName, clientId, safeArguments, "FAIL", elapsedMs(startedAt));
            throw BizException.forbidden("Agent tool is not permitted: " + toolName);
        }

        AgentToolContext context = new AgentToolContext(currentUser, clientId, grantId, allowedStoreIds);
        AgentToolResult result;
        try {
            result = tool.execute(context, safeArguments);
        } catch (RuntimeException ex) {
            recordAudit(toolName, clientId, safeArguments, "FAIL", elapsedMs(startedAt));
            touchGrant(grantId);
            throw ex;
        }
        if (result == null) {
            recordAudit(toolName, clientId, safeArguments, "FAIL", elapsedMs(startedAt));
            touchGrant(grantId);
            return AgentToolResult.failure("Agent tool returned no result");
        }
        AgentToolResult sanitized = new AgentToolResult(
                result.success(), result.message(), piiSanitizer.sanitizeMap(result.data()));
        recordAudit(toolName, clientId, safeArguments, sanitized.success() ? "SUCCESS" : "FAIL",
                elapsedMs(startedAt));
        touchGrant(grantId);
        return sanitized;
    }

    private void touchGrant(Long grantId) {
        if (grantId == null) {
            return;
        }
        AgtOauthGrant update = new AgtOauthGrant();
        update.setId(grantId);
        update.setLastUsedAt(LocalDateTime.now());
        grantMapper.updateById(update);
    }

    private void recordAudit(String toolName, String clientId, Map<String, Object> arguments,
                             String result, long latencyMs) {
        String action = "AGENT_TOOL_" + (toolName == null || toolName.isBlank()
                ? "UNKNOWN" : toolName.trim().toUpperCase(Locale.ROOT));
        Map<String, Object> sanitizedArguments = piiSanitizer.sanitizeMap(arguments);
        String argumentsJson = toJson(sanitizedArguments);
        if (argumentsJson.length() > MAX_ARGS_SUMMARY_LENGTH) {
            argumentsJson = argumentsJson.substring(0, MAX_ARGS_SUMMARY_LENGTH) + "...";
        }
        String summary = "clientId=" + clientId
                + " result=" + result
                + " latencyMs=" + latencyMs
                + " args=" + argumentsJson;
        auditService.record("SENSITIVE_READ", action, "AGENT_TOOL", null, null, null, summary, result);
    }

    private String toJson(Map<String, Object> value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            return String.valueOf(value);
        }
    }

    private String resolveClientId(AgentAuthContext authContext) {
        if (authContext == null || authContext.clientId() == null || authContext.clientId().isBlank()) {
            return DEFAULT_CLIENT_ID;
        }
        return authContext.clientId();
    }

    private long elapsedMs(long startedAt) {
        return (System.nanoTime() - startedAt) / 1_000_000L;
    }
}
