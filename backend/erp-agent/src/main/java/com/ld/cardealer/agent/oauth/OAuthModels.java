package com.ld.cardealer.agent.oauth;

import java.util.List;

public final class OAuthModels {

    private OAuthModels() {
    }

    public record AuthorizeRequest(
            String responseType,
            String clientId,
            String redirectUri,
            String scope,
            String state,
            String codeChallenge,
            String codeChallengeMethod
    ) {
    }

    public record AuthorizeDecisionRequest(
            String clientId,
            String redirectUri,
            String scope,
            String state,
            String codeChallenge,
            String codeChallengeMethod,
            boolean approved,
            List<Long> allowedStoreIds
    ) {
    }

    public record AuthorizeDecisionResponse(
            boolean approved,
            String redirectUrl,
            String code,
            String state,
            String error,
            String errorDescription
    ) {
    }

    public record GrantView(
            long id,
            String clientId,
            String clientName,
            List<String> scopes,
            List<Long> allowedStoreIds,
            String status,
            String createdAt,
            String lastUsedAt,
            String revokedAt,
            String expiresAt
    ) {
    }

    public record ConsentContext(
            String clientId,
            String clientName,
            String tenantName,
            List<String> scopes,
            List<StoreOption> availableStores,
            List<Long> defaultStoreIds,
            String state,
            String redirectUri
    ) {
    }

    public record StoreOption(long id, String storeCode, String storeName) {
    }

    public record DcrRequest(
            String clientName,
            List<String> redirectUris,
            List<String> grantTypes,
            List<String> responseTypes,
            String tokenEndpointAuthMethod,
            String scope
    ) {
    }

    public record DcrResponse(
            String clientId,
            String clientName,
            List<String> redirectUris,
            List<String> grantTypes,
            List<String> responseTypes,
            String tokenEndpointAuthMethod,
            String scope
    ) {
    }
}
