package com.ld.cardealer.agent.oauth;

import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.oauth.autoconfigure.AgentOAuthProperties;
import com.cxl.ai.copilot.oauth.security.AgentJwtTokenCodec;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.infra.port.HrIamLookup;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 扩展 kit 的 AgentJwtTokenCodec：在签发 Agent Access Token 时附带 sys_user.token_version（tv），
 * 配合 ErpAgentTokenAuthenticator 实现员工改密/离职秒级熔断。
 */
@Component
public class ErpAgentJwtTokenCodec extends AgentJwtTokenCodec {

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final Base64.Encoder BASE64_URL = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder BASE64_URL_DECODER = Base64.getUrlDecoder();
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final byte[] secretBytes;
    private final HrIamLookup hrIamLookup;

    @Autowired
    public ErpAgentJwtTokenCodec(AgentOAuthProperties properties,
                                 HrIamLookup hrIamLookup,
                                 @Value("${erp.jwt.secret:}") String erpJwtSecret) {
        this(resolveSecret(properties, erpJwtSecret), hrIamLookup);
    }

    private ErpAgentJwtTokenCodec(String effectiveSecret, HrIamLookup hrIamLookup) {
        super(effectiveSecret);
        this.secretBytes = effectiveSecret.getBytes(StandardCharsets.UTF_8);
        this.hrIamLookup = hrIamLookup;
    }

    private static String resolveSecret(AgentOAuthProperties properties, String erpJwtSecret) {
        String configured = properties == null ? null : properties.getJwtSecret();
        if (configured != null && !configured.isBlank()) {
            return configured;
        }
        return erpJwtSecret;
    }

    @Override
    public String issueAccessToken(String tenantId, String userId, String audience, String clientId,
                                   long grantId, List<String> scopes, Map<String, List<String>> resourceScopes,
                                   long ttlSeconds) {
        long tokenVersion = lookupTokenVersion(tenantId, userId);
        long now = Instant.now().getEpochSecond();
        Map<String, Object> header = new LinkedHashMap<>();
        header.put("alg", "HS256");
        header.put("typ", "JWT");
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("jti", UUID.randomUUID().toString());
        payload.put("tid", tenantId);
        payload.put("sub", userId);
        payload.put("aud", audience == null || audience.isBlank()
                ? PrincipalContext.DEFAULT_AUDIENCE : audience);
        payload.put("act", ACTOR_AGENT);
        payload.put("cid", clientId);
        payload.put("gid", grantId);
        payload.put("tv", tokenVersion);
        payload.put("scopes", scopes == null ? List.of() : List.copyOf(scopes));
        payload.put("resourceScopes", resourceScopes == null ? Map.of() : resourceScopes);
        payload.put("iat", now);
        payload.put("exp", now + Math.max(1, ttlSeconds));
        try {
            String headerPart = BASE64_URL.encodeToString(MAPPER.writeValueAsBytes(header));
            String payloadPart = BASE64_URL.encodeToString(MAPPER.writeValueAsBytes(payload));
            String signingInput = headerPart + "." + payloadPart;
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(secretBytes, HMAC_ALGORITHM));
            String signature = BASE64_URL.encodeToString(
                    mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8)));
            return signingInput + "." + signature;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to sign ERP Agent JWT", ex);
        }
    }

    public Long extractTokenVersion(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String[] parts = token.trim().split("\\.");
        if (parts.length != 3) {
            return null;
        }
        try {
            JsonNode payload = MAPPER.readTree(BASE64_URL_DECODER.decode(parts[1]));
            if (payload.has("tv") && payload.get("tv").isNumber()) {
                return payload.get("tv").asLong();
            }
            return null;
        } catch (Exception ex) {
            throw AiException.unauthorized("Invalid token payload");
        }
    }

    private long lookupTokenVersion(String tenantId, String userId) {
        long tid;
        long uid;
        try {
            tid = Long.parseLong(tenantId);
            uid = Long.parseLong(userId);
        } catch (RuntimeException ex) {
            return 1L;
        }
        TenantContext.CurrentUser previous = TenantContext.peek();
        boolean switched = previous == null || previous.tenantId() != tid;
        if (switched) {
            TenantContext.set(new TenantContext.CurrentUser(tid, 0L, "SYSTEM", 0L,
                    List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
        }
        try {
            HrIamLookup.UserInfo user = hrIamLookup.user(tid, uid);
            return user == null ? 1L : user.tokenVersion();
        } catch (RuntimeException ex) {
            return 1L;
        } finally {
            if (switched) {
                if (previous == null) {
                    TenantContext.clear();
                } else {
                    TenantContext.set(previous);
                }
            }
        }
    }
}
