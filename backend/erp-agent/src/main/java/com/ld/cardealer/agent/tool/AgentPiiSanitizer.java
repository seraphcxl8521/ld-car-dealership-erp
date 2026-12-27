package com.ld.cardealer.agent.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.fasterxml.jackson.core.type.TypeReference;
import com.ld.cardealer.infra.privacy.PiiMasking;
import org.springframework.stereotype.Component;

import java.lang.reflect.Array;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class AgentPiiSanitizer {

    private static final Pattern MOBILE = Pattern.compile("(?<!\\d)(1[3-9]\\d)\\d{4}(\\d{4})(?!\\d)");
    private static final Pattern ID_CARD = Pattern.compile(
            "(?<![0-9A-Za-z])([1-9]\\d{3})\\d{10}(\\d{3}[0-9Xx])(?![0-9A-Za-z])");
    private static final Set<String> MOBILE_KEYS = Set.of(
            "mobile", "phone", "contactmobile", "mobilephone", "customermobile", "ownerphone", "telephone");
    private static final Set<String> ID_CARD_KEYS = Set.of(
            "idcard", "idcardno", "idno", "idnumber", "identitycard", "identityno", "certno");

    private final ObjectMapper objectMapper;

    public AgentPiiSanitizer(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public Object sanitize(Object value) {
        return sanitizeValue(value);
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> sanitizeMap(Map<String, Object> value) {
        if (value == null) {
            return Map.of();
        }
        return (Map<String, Object>) sanitizeValue(value);
    }

    public String sanitizeText(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String maskedMobile = MOBILE.matcher(text).replaceAll("$1****$2");
        return ID_CARD.matcher(maskedMobile).replaceAll("$1**********$2");
    }

    private Object sanitizeValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof String text) {
            return sanitizeText(text);
        }
        if (value instanceof Number || value instanceof Boolean || value instanceof Character) {
            return value;
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String key = String.valueOf(entry.getKey());
                result.put(key, sanitizeByKey(key, entry.getValue()));
            }
            return result;
        }
        if (value instanceof Iterable<?> iterable) {
            List<Object> result = new ArrayList<>();
            for (Object item : iterable) {
                result.add(sanitizeValue(item));
            }
            return result;
        }
        if (value.getClass().isArray()) {
            int length = Array.getLength(value);
            List<Object> result = new ArrayList<>(length);
            for (int i = 0; i < length; i++) {
                result.add(sanitizeValue(Array.get(value, i)));
            }
            return result;
        }
        if (value instanceof JsonNode node) {
            return sanitizeJson(node);
        }
        if (value instanceof Record record) {
            Map<String, Object> result = new LinkedHashMap<>();
            for (RecordComponent component : record.getClass().getRecordComponents()) {
                try {
                    Object fieldValue = component.getAccessor().invoke(record);
                    result.put(component.getName(), sanitizeByKey(component.getName(), fieldValue));
                } catch (ReflectiveOperationException ex) {
                    throw new IllegalStateException("Failed to sanitize record field: " + component.getName(), ex);
                }
            }
            return result;
        }
        if (isDtoLike(value.getClass())) {
            Map<String, Object> converted = objectMapper.convertValue(value,
                    new TypeReference<Map<String, Object>>() { });
            return sanitizeValue(converted);
        }
        return value;
    }

    private Object sanitizeByKey(String key, Object value) {
        String normalized = key == null ? "" : key.replace("_", "").toLowerCase(Locale.ROOT);
        if (value instanceof String text) {
            if (MOBILE_KEYS.contains(normalized)) {
                return PiiMasking.maskMobile(text);
            }
            if (ID_CARD_KEYS.contains(normalized)) {
                return PiiMasking.maskIdCard(text);
            }
        }
        return sanitizeValue(value);
    }

    private JsonNode sanitizeJson(JsonNode node) {
        if (node == null || node.isNull()) {
            return node;
        }
        if (node.isTextual()) {
            return TextNode.valueOf(sanitizeText(node.asText()));
        }
        if (node.isObject()) {
            ObjectNode result = objectMapper.createObjectNode();
            node.fields().forEachRemaining(entry -> {
                Object sanitized = sanitizeByKey(entry.getKey(), entry.getValue());
                result.set(entry.getKey(), objectMapper.valueToTree(sanitized));
            });
            return result;
        }
        if (node.isArray()) {
            ArrayNode result = objectMapper.createArrayNode();
            for (JsonNode item : node) {
                result.add(objectMapper.valueToTree(sanitizeValue(item)));
            }
            return result;
        }
        return node;
    }

    private boolean isDtoLike(Class<?> type) {
        if (type.isPrimitive() || type.isEnum() || type.isInterface()) {
            return false;
        }
        Package pkg = type.getPackage();
        return pkg != null && pkg.getName().startsWith("com.ld.cardealer.");
    }
}
