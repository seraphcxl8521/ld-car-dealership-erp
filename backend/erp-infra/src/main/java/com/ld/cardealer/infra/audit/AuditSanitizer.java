package com.ld.cardealer.infra.audit;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public final class AuditSanitizer {

    private static final Pattern FULL_MOBILE = Pattern.compile("(?<!\\d)(1[3-9]\\d)\\d{4}(\\d{4})(?!\\d)");
    private static final Pattern SECRET_ASSIGNMENT = Pattern.compile(
            "(?i)((?:password|passwd|secret|token|idNo|id_card_no|bankAccount|bank_account)\\s*[=:]\\s*)([^,;\\s\"}]+)");
    private static final Pattern ID_CARD = Pattern.compile("(?<!\\d)(\\d{4})\\d{10}([\\dXx]{4})(?!\\d)");
    private static final List<String> SECRET_FIELDS = List.of(
            "password", "passwd", "secret", "token", "idno", "idcardno", "id_card_no",
            "bankaccount", "bank_account", "appsecret", "app_secret", "accesstoken", "access_token",
            "refreshtoken", "refresh_token", "passwordhash", "password_hash");

    private AuditSanitizer() {
    }

    public static String sanitizeSummary(String summary) {
        if (summary == null || summary.isBlank()) {
            return summary;
        }
        return maskMobile(maskSecretsInText(summary));
    }

    public static String sanitizeValue(String value) {
        if (value == null) {
            return null;
        }
        return maskMobile(maskSecretsInText(value));
    }

    public static boolean isSecretField(String field) {
        if (field == null) {
            return false;
        }
        String normalized = field.replace("-", "").replace("_", "").toLowerCase(Locale.ROOT);
        for (String secret : SECRET_FIELDS) {
            if (normalized.contains(secret.replace("_", ""))) {
                return true;
            }
        }
        return false;
    }

    public static String maskMobile(String value) {
        if (value == null || value.isBlank()) {
            return value;
        }
        return FULL_MOBILE.matcher(value).replaceAll("$1****$2");
    }

    private static String maskSecretsInText(String text) {
        String masked = SECRET_ASSIGNMENT.matcher(text).replaceAll("$1******");
        return ID_CARD.matcher(masked).replaceAll("$1**********$2");
    }

    public static String sanitizeChangedFields(ObjectMapper objectMapper, List<AuditFieldDiff> diffs) {
        if (diffs == null || diffs.isEmpty() || objectMapper == null) {
            return null;
        }
        ArrayNode array = objectMapper.createArrayNode();
        for (AuditFieldDiff diff : diffs) {
            if (diff == null) {
                continue;
            }
            ObjectNode node = objectMapper.createObjectNode();
            node.put("field", diff.field());
            node.put("label", diff.label());
            if (isSecretField(diff.field())) {
                node.put("before", diff.before() == null ? null : "******");
                node.put("after", diff.after() == null ? null : "******");
            } else {
                node.put("before", sanitizeValue(diff.before()));
                node.put("after", sanitizeValue(diff.after()));
            }
            array.add(node);
        }
        return array.toString();
    }
}
