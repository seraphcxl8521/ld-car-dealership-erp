package com.ld.cardealer.infra.security;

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
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Component
public class JwtTokenProvider {

    public static final String ACCESS = "ACCESS";
    public static final String REFRESH = "REFRESH";

    public record Claims(String jti, long userId, long tenantId, String sid,
                         long tokenVersion, String act, long issuedAtEpochSeconds,
                         long expiresAtEpochSeconds) {
        public long remainingSeconds() {
            return Math.max(0, expiresAtEpochSeconds - Instant.now().getEpochSecond());
        }

        public boolean isExpired() {
            return expiresAtEpochSeconds <= Instant.now().getEpochSecond();
        }
    }

    private static final Base64.Encoder BASE64_URL = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder BASE64_URL_DECODER = Base64.getUrlDecoder();
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final byte[] secret;
    private final long accessTtlSeconds;
    private final long refreshTtlSeconds;

    public JwtTokenProvider(@Value("${erp.jwt.secret}") String secret,
                            @Value("${erp.jwt.access-ttl-seconds:7200}") long accessTtlSeconds,
                            @Value("${erp.jwt.refresh-ttl-seconds:604800}") long refreshTtlSeconds) {
        if (secret == null || secret.isBlank() || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("erp.jwt.secret must be at least 32 bytes");
        }
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.accessTtlSeconds = accessTtlSeconds;
        this.refreshTtlSeconds = refreshTtlSeconds;
    }

    public String issueAccessToken(long userId, long tenantId, String sid, long tokenVersion) {
        return issue(userId, tenantId, sid, tokenVersion, ACCESS, accessTtlSeconds);
    }

    public String issueRefreshToken(long userId, long tenantId, String sid, long tokenVersion) {
        return issue(userId, tenantId, sid, tokenVersion, REFRESH, refreshTtlSeconds);
    }

    public long accessTtlSeconds() {
        return accessTtlSeconds;
    }

    public long refreshTtlSeconds() {
        return refreshTtlSeconds;
    }

    public Claims parseAndVerify(String token) {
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
            Claims claims = new Claims(
                    payload.path("jti").asText(),
                    payload.path("sub").asLong(),
                    payload.path("tid").asLong(),
                    payload.path("sid").asText(),
                    payload.path("tv").asLong(),
                    payload.path("act").asText(),
                    payload.path("iat").asLong(),
                    payload.path("exp").asLong());
            if (claims.jti().isBlank() || claims.userId() <= 0 || claims.tenantId() <= 0) {
                throw BizException.unauthorized("Invalid token claims");
            }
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

    private String issue(long userId, long tenantId, String sid, long tokenVersion,
                         String act, long ttlSeconds) {
        long now = Instant.now().getEpochSecond();
        Map<String, Object> header = new LinkedHashMap<>();
        header.put("alg", "HS256");
        header.put("typ", "JWT");
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("jti", UUID.randomUUID().toString());
        payload.put("sub", userId);
        payload.put("tid", tenantId);
        payload.put("sid", sid);
        payload.put("tv", tokenVersion);
        payload.put("act", act);
        payload.put("iat", now);
        payload.put("exp", now + ttlSeconds);
        try {
            String headerPart = BASE64_URL.encodeToString(MAPPER.writeValueAsBytes(header));
            String payloadPart = BASE64_URL.encodeToString(MAPPER.writeValueAsBytes(payload));
            String signingInput = headerPart + "." + payloadPart;
            String signature = BASE64_URL.encodeToString(
                    hmacSha256(signingInput.getBytes(StandardCharsets.UTF_8)));
            return signingInput + "." + signature;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to sign JWT", ex);
        }
    }

    private byte[] hmacSha256(byte[] data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret, "HmacSHA256"));
        return mac.doFinal(data);
    }
}
