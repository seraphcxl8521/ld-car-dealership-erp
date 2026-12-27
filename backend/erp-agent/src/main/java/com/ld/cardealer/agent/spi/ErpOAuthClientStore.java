package com.ld.cardealer.agent.spi;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cxl.ai.copilot.oauth.model.OAuthClient;
import com.cxl.ai.copilot.oauth.store.OAuthClientStore;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.agent.domain.AgtOauthClient;
import com.ld.cardealer.agent.infrastructure.AgtOauthClientMapper;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 将 kit OAuthClient 模型桥接到既有 agt_oauth_client 表。
 */
@Component
public class ErpOAuthClientStore implements OAuthClientStore {

    private static final String CLIENT_TYPE_DCR = "DCR";
    private static final String CLIENT_TYPE_PRE_REGISTERED = "PRE_REGISTERED";

    private final AgtOauthClientMapper clientMapper;
    private final ObjectMapper objectMapper;

    public ErpOAuthClientStore(AgtOauthClientMapper clientMapper, ObjectMapper objectMapper) {
        this.clientMapper = clientMapper;
        this.objectMapper = objectMapper;
    }

    @Override
    public Optional<OAuthClient> findByClientId(String clientId) {
        if (clientId == null || clientId.isBlank()) {
            return Optional.empty();
        }
        AgtOauthClient entity = clientMapper.selectOne(new LambdaQueryWrapper<AgtOauthClient>()
                .eq(AgtOauthClient::getClientId, clientId.trim())
                .last("LIMIT 1"));
        return Optional.ofNullable(entity).map(this::toRecord);
    }

    @Override
    public void save(OAuthClient client) {
        AgtOauthClient entity = new AgtOauthClient();
        entity.setId(client.id());
        entity.setTenantId(parseNullableLong(client.tenantId()));
        entity.setClientId(client.clientId());
        entity.setClientName(client.clientName());
        entity.setClientType(client.dcrRegistered() ? CLIENT_TYPE_DCR : CLIENT_TYPE_PRE_REGISTERED);
        entity.setRedirectUrisJson(writeJson(client.redirectUris()));
        entity.setAllowedScopes(String.join(" ", client.allowedScopes()));
        entity.setStatus(client.status());
        entity.setCreatedAt(client.createdAt());
        entity.setUpdatedAt(client.updatedAt());
        clientMapper.insert(entity);
    }

    @Override
    public List<OAuthClient> findByClientIds(Collection<String> clientIds) {
        if (clientIds == null || clientIds.isEmpty()) {
            return List.of();
        }
        List<OAuthClient> result = clientIds.stream()
                .map(this::findByClientId)
                .flatMap(Optional::stream)
                .toList();
        return result;
    }

    private OAuthClient toRecord(AgtOauthClient entity) {
        return new OAuthClient(
                entity.getId(),
                entity.getTenantId() == null ? null : String.valueOf(entity.getTenantId()),
                entity.getClientId(),
                entity.getClientName(),
                readStringList(entity.getRedirectUrisJson()),
                splitScopes(entity.getAllowedScopes()),
                CLIENT_TYPE_DCR.equals(entity.getClientType()),
                entity.getStatus(),
                null,
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }

    private List<String> splitScopes(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        return List.of(raw.trim().split("\\s+"));
    }

    private List<String> readStringList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        String normalized = normalizeJsonText(json);
        if (normalized == null || normalized.isBlank()) {
            return List.of();
        }
        try {
            List<String> parsed = objectMapper.readValue(normalized, new TypeReference<List<String>>() { });
            return parsed == null ? List.of() : List.copyOf(parsed);
        } catch (Exception ex) {
            return List.of();
        }
    }

    private String writeJson(List<String> values) {
        try {
            return objectMapper.writeValueAsString(values == null ? List.of() : values);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize OAuth client redirect uris", ex);
        }
    }

    private Long parseNullableLong(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return Long.valueOf(value.trim());
    }

    static String normalizeJsonText(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            return trimmed;
        }
        if (trimmed.startsWith("\"")) {
            try {
                String unquoted = new ObjectMapper().readValue(trimmed, String.class);
                if (unquoted != null) {
                    return unquoted.trim();
                }
            } catch (Exception ignored) {
                // Fall through to raw text.
            }
        }
        byte[] bytes = trimmed.getBytes(StandardCharsets.ISO_8859_1);
        if (bytes.length > 0 && (bytes[0] == '[' || bytes[0] == '{')) {
            return new String(bytes, StandardCharsets.UTF_8);
        }
        return trimmed;
    }
}
