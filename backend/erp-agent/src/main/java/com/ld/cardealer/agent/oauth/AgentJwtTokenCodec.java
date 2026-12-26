package com.ld.cardealer.agent.oauth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.common.BizException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class AgentJwtTokenCodec {

    public static final String ACTOR_AGENT = "AGENT";
    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final Base64.Encoder BASE64_URL = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder BASE64_URL_DECODER = Base64.getUrlDecoder();
    private static final ObjectMapper MAPPER = new ObjectMapper();

    public record AgentTokenClaims(
            String jti,
            long tenantId,
            long userId,
            String act,
            String clientId,
            long grantId,
            long tokenVersion,
            List<String> scopes,
            List<Long> allowedStoreIds,
            long issuedAtEpochSeconds,
            long expiresAtEpochSeconds
    ) {
        public boolean isExpired() {
            return expiresAtEpochSeconds <= Instant.now().getEpochSecond();
        }
    }

    private final byte[] secret;

    public AgentJwtTokenCodec(@Value("${erp.jwt.secret}") String secret) {
        if (secret == null || secret.isBlank() || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("erp.jwt.secret must be at least 32 bytes");
        }
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    public String issueAccessToken(long tenantId, long userId, String clientId, long grantId,
                                   long tokenVersion, List<String> scopes,
                                   List<Long> allowedStoreIds, long ttlSeconds) {
        long now = Instant.now().getEpochSecond();
        Map<String, Object> header = new LinkedHashMap<>();
        header.put("alg", "HS256");
        header.put("typ", "JWT");
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("jti", UUID.randomUUID().toString());
        payload.put("tid", tenantId);
        payload.put("sub", userId);
        payload.put("act", ACTOR_AGENT);
        payload.put("cid", clientId);
        payload.put("gid", grantId);
        payload.put("tv", tokenVersion);
        payload.put("scopes", scopes == null ? List.of() : List.copyOf(scopes));
        payload.put("allowed_store_ids", allowedStoreIds == null ? List.of() : List.copyOf(allowedStoreIds));
        payload.put("iat", now);
        payload.put("exp", now + Math.max(1, ttlSeconds));
        try {
            String headerPart = BASE64_URL.encodeToString(MAPPER.writeValueAsBytes(header));
            String payloadPart = BASE64_URL.encodeToString(MAPPER.writeValueAsBytes(payload));
            String signingInput = headerPart + "." + payloadPart;
            String signature = BASE64_URL.encodeToString(
                    hmacSha256(signingInput.getBytes(StandardCharsets.UTF_8)));
            return signingInput + "." + signature;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to sign Agent JWT", ex);
        }
    }

    public AgentTokenClaims parseAndVerify(String token) {
        if (token == null || token.isBlank()) {
            throw BizException.unauthorized("Invalid token");
        }
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            throw BizException.unauthorized("Invalid token");
        }
        try {
            String signingInput = parts[0] + "." + parts[1];
            byte[] expected = hmacSha256(signingInput.getBytes(StandardCharsets.UTF_8));
            byte[] actual = BASE64_URL_DECODER.decode(parts[2]);
            if (!MessageDigest.isEqual(expected, actual)) {
                throw BizException.unauthorized("Invalid token signature");
            }
            JsonNode header = MAPPER.readTree(BASE64_URL_DECODER.decode(parts[0]));
            if (!"HS256".equals(header.path("alg").asText())) {
                throw BizException.unauthorized("Unsupported token algorithm");
            }
            JsonNode payload = MAPPER.readTree(BASE64_URL_DECODER.decode(parts[1]));
            String jti = payload.path("jti").asText();
            long tenantId = payload.path("tid").asLong();
            long userId = payload.path("sub").asLong();
            String act = payload.path("act").asText();
            String clientId = payload.path("cid").asText();
            long grantId = payload.path("gid").asLong();
            long tokenVersion = payload.path("tv").asLong();
            List<String> scopes = readStringList(payload.path("scopes"));
            List<Long> allowedStoreIds = readLongList(payload.path("allowed_store_ids"));
            long issuedAt = payload.path("iat").asLong();
            long expiresAt = payload.path("exp").asLong();
            if (jti.isBlank() || tenantId <= 0 || userId <= 0 || !ACTOR_AGENT.equals(act)
                    || clientId.isBlank() || grantId <= 0 || expiresAt <= 0) {
                throw BizException.unauthorized("Invalid token claims");
            }
            AgentTokenClaims claims = new AgentTokenClaims(jti, tenantId, userId, act, clientId,
                    grantId, tokenVersion, scopes, allowedStoreIds, issuedAt, expiresAt);
            if (claims.isExpired()) {
                throw BizException.unauthorized("Token expired");
            }
            return claims;
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            throw BizException.unauthorized("Invalid token");
        }
    }

    private List<String> readStringList(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        for (JsonNode item : node) {
            values.add(item.asText());
        }
        return List.copyOf(values);
    }

    private List<Long> readLongList(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<Long> values = new ArrayList<>();
        for (JsonNode item : node) {
            values.add(item.asLong());
        }
        return List.copyOf(values);
    }

    private byte[] hmacSha256(byte[] data) throws Exception {
        Mac mac = Mac.getInstance(HMAC_ALGORITHM);
        mac.init(new SecretKeySpec(secret, HMAC_ALGORITHM));
        return mac.doFinal(data);
    }
}
