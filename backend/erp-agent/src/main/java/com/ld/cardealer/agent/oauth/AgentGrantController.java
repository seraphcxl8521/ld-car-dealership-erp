package com.ld.cardealer.agent.oauth;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.agent.domain.AgtOauthClient;
import com.ld.cardealer.agent.domain.AgtOauthGrant;
import com.ld.cardealer.agent.infrastructure.AgtOauthClientMapper;
import com.ld.cardealer.agent.infrastructure.AgtOauthGrantMapper;
import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/agent/grants")
public class AgentGrantController {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final AgtOauthGrantMapper grantMapper;
    private final AgtOauthClientMapper clientMapper;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public AgentGrantController(AgtOauthGrantMapper grantMapper, AgtOauthClientMapper clientMapper,
                                AuditService auditService, ObjectMapper objectMapper) {
        this.grantMapper = grantMapper;
        this.clientMapper = clientMapper;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    @GetMapping
    public ApiResponse<List<OAuthModels.GrantView>> list() {
        TenantContext.CurrentUser current = TenantContext.require();
        List<AgtOauthGrant> grants = grantMapper.selectList(new LambdaQueryWrapper<AgtOauthGrant>()
                .eq(AgtOauthGrant::getTenantId, current.tenantId())
                .eq(AgtOauthGrant::getUserId, current.userId())
                .orderByDesc(AgtOauthGrant::getCreatedAt));
        return ApiResponse.ok(toViews(grants));
    }

    @PostMapping("/{grantId}/revoke")
    @Transactional
    public ApiResponse<OAuthModels.GrantView> revoke(@PathVariable long grantId) {
        TenantContext.CurrentUser current = TenantContext.require();
        AgtOauthGrant grant = grantMapper.selectById(grantId);
        if (grant == null || grant.getTenantId() == null
                || grant.getTenantId() != current.tenantId()) {
            throw BizException.notFound("Agent grant not found");
        }
        boolean owner = Objects.equals(grant.getUserId(), current.userId());
        if (!owner && !current.hasRole("GROUP_ADMIN")) {
            throw BizException.forbidden("Only the grant owner or GROUP_ADMIN can revoke this grant");
        }
        String clientName = lookupClientName(grant.getClientId());
        if (!"REVOKED".equals(grant.getStatus())) {
            grant.setStatus("REVOKED");
            grant.setRevokedAt(LocalDateTime.now());
            grantMapper.updateById(grant);
            auditService.record("WRITE", "AGENT_GRANT_REVOKED", "AGT_OAUTH_GRANT", grant.getId(),
                    grant.getClientId(), null,
                    "Revoked agent grant " + grant.getId() + " for client " + grant.getClientId(),
                    "SUCCESS");
        }
        return ApiResponse.ok(toView(grant, clientName));
    }

    private List<OAuthModels.GrantView> toViews(List<AgtOauthGrant> grants) {
        if (grants == null || grants.isEmpty()) {
            return List.of();
        }
        Set<String> clientIds = grants.stream()
                .map(AgtOauthGrant::getClientId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<String, String> names = new HashMap<>();
        if (!clientIds.isEmpty()) {
            List<AgtOauthClient> clients = clientMapper.selectList(
                    new LambdaQueryWrapper<AgtOauthClient>().in(AgtOauthClient::getClientId, clientIds));
            if (clients != null) {
                for (AgtOauthClient client : clients) {
                    names.put(client.getClientId(), client.getClientName());
                }
            }
        }
        List<OAuthModels.GrantView> views = new ArrayList<>();
        for (AgtOauthGrant grant : grants) {
            views.add(toView(grant, names.get(grant.getClientId())));
        }
        return views;
    }

    private String lookupClientName(String clientId) {
        if (clientId == null) {
            return null;
        }
        AgtOauthClient client = clientMapper.selectOne(
                new LambdaQueryWrapper<AgtOauthClient>().eq(AgtOauthClient::getClientId, clientId));
        return client == null ? clientId : client.getClientName();
    }

    private OAuthModels.GrantView toView(AgtOauthGrant grant, String clientName) {
        return new OAuthModels.GrantView(
                grant.getId() == null ? 0L : grant.getId(),
                grant.getClientId(),
                clientName == null ? grant.getClientId() : clientName,
                splitScopes(grant.getScopes()),
                parseStoreIds(grant.getAllowedStoreIdsJson()),
                grant.getStatus(),
                format(grant.getCreatedAt()),
                format(grant.getLastUsedAt()),
                format(grant.getRevokedAt()),
                format(grant.getExpiresAt()));
    }

    private List<String> splitScopes(String scopes) {
        if (scopes == null || scopes.isBlank()) {
            return List.of();
        }
        return Arrays.stream(scopes.trim().split("\\s+"))
                .filter(part -> !part.isBlank())
                .toList();
    }

    private List<Long> parseStoreIds(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            String normalized = OAuthAuthorizationService.normalizeJsonText(json);
            List<Long> ids = objectMapper.readValue(normalized, new TypeReference<List<Long>>() {});
            return ids == null ? List.of() : ids;
        } catch (Exception ex) {
            return List.of();
        }
    }

    private String format(LocalDateTime value) {
        return value == null ? null : TIME_FORMAT.format(value);
    }
}
