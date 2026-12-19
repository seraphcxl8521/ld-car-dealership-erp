package com.ld.cardealer.approval.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.common.BizException;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class ApprovalConditionEvaluator {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> FIELDS = Set.of(
            "amount_cents", "discount_ratio_bps", "store_id", "store_ids", "exception_types",
            "purchase_scope", "settlement_owner");
    private static final Set<String> OPS = Set.of("eq", "gte", "lte", "gt", "lt", "in");
    private static final Set<String> NUMERIC_FIELDS = Set.of(
            "amount_cents", "discount_ratio_bps", "store_id");
    private static final Set<String> STRING_FIELDS = Set.of(
            "purchase_scope", "settlement_owner");

    public boolean matches(String conditionJson, Map<String, Object> facts) {
        if (conditionJson == null || conditionJson.isBlank()) {
            return true;
        }
        JsonNode root = parseObject(conditionJson);
        Iterator<Map.Entry<String, JsonNode>> fields = root.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            String field = entry.getKey();
            if (!FIELDS.contains(field)) {
                throw BizException.conflict("Unsupported approval condition field: " + field);
            }
            if (!matchesField(field, entry.getValue(), facts)) {
                return false;
            }
        }
        return true;
    }

    public void validate(String conditionJson) {
        if (conditionJson == null || conditionJson.isBlank()) {
            return;
        }
        JsonNode root;
        try {
            root = JSON.readTree(unwrapJson(conditionJson));
        } catch (Exception ex) {
            throw BizException.badRequest("condition_json must be valid JSON");
        }
        if (root == null || !root.isObject()) {
            throw BizException.badRequest("condition_json must be a JSON object");
        }
        Iterator<Map.Entry<String, JsonNode>> fields = root.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            String field = entry.getKey();
            if (!FIELDS.contains(field)) {
                throw BizException.badRequest("Unsupported approval condition field: " + field);
            }
            validateField(field, entry.getValue());
        }
    }

    private boolean matchesField(String field, JsonNode condition, Map<String, Object> facts) {
        if ("store_ids".equals(field)) {
            Object fact = facts.get("store_id");
            if (fact == null) {
                return false;
            }
            long storeId = toBigDecimal(fact).longValueExact();
            for (JsonNode item : conditionArray(field, condition)) {
                if (item.isNumber() && item.asLong() == storeId) {
                    return true;
                }
            }
            return false;
        }
        if ("exception_types".equals(field)) {
            Collection<String> factValues = toStringCollection(facts.get("exception_types"));
            if (factValues.isEmpty()) {
                return false;
            }
            if (condition.isArray()) {
                for (JsonNode item : condition) {
                    if (item.isTextual() && factValues.contains(item.asText())) {
                        return true;
                    }
                }
                return false;
            }
            if (condition.isObject()) {
                Iterator<Map.Entry<String, JsonNode>> ops = condition.fields();
                while (ops.hasNext()) {
                    Map.Entry<String, JsonNode> op = ops.next();
                    if ("eq".equals(op.getKey())) {
                        return op.getValue().isTextual() && factValues.contains(op.getValue().asText());
                    }
                    if ("in".equals(op.getKey())) {
                        if (!op.getValue().isArray()) {
                            return false;
                        }
                        for (JsonNode item : op.getValue()) {
                            if (item.isTextual() && factValues.contains(item.asText())) {
                                return true;
                            }
                        }
                        return false;
                    }
                    return false;
                }
            }
            return condition.isTextual() && factValues.contains(condition.asText());
        }
        if (STRING_FIELDS.contains(field)) {
            Object fact = facts.get(field);
            if (fact == null) {
                return false;
            }
            String value = fact.toString();
            if (condition.isTextual()) {
                return value.equals(condition.asText());
            }
            if (!condition.isObject()) {
                return false;
            }
            Iterator<Map.Entry<String, JsonNode>> ops = condition.fields();
            while (ops.hasNext()) {
                Map.Entry<String, JsonNode> op = ops.next();
                if ("eq".equals(op.getKey())) {
                    return op.getValue().isTextual() && value.equals(op.getValue().asText());
                }
                if ("in".equals(op.getKey()) && op.getValue().isArray()) {
                    for (JsonNode item : op.getValue()) {
                        if (item.isTextual() && value.equals(item.asText())) {
                            return true;
                        }
                    }
                    return false;
                }
                return false;
            }
            return false;
        }
        Object fact = facts.get(field);
        if (fact == null) {
            return false;
        }
        BigDecimal factValue = toBigDecimal(fact);
        if (condition.isNumber() || condition.isTextual()) {
            return compare("eq", factValue, toBigDecimal(condition));
        }
        if (!condition.isObject()) {
            return false;
        }
        Iterator<Map.Entry<String, JsonNode>> ops = condition.fields();
        while (ops.hasNext()) {
            Map.Entry<String, JsonNode> op = ops.next();
            String operator = op.getKey();
            JsonNode value = op.getValue();
            if (!OPS.contains(operator)) {
                return false;
            }
            if ("in".equals(operator)) {
                if (!value.isArray()) {
                    return false;
                }
                boolean matched = false;
                for (JsonNode item : value) {
                    if (compare("eq", factValue, toBigDecimal(item))) {
                        matched = true;
                        break;
                    }
                }
                if (!matched) {
                    return false;
                }
            } else if (!compare(operator, factValue, toBigDecimal(value))) {
                return false;
            }
        }
        return true;
    }

    private void validateField(String field, JsonNode condition) {
        if ("store_ids".equals(field)) {
            for (JsonNode item : conditionArray(field, condition)) {
                if (!item.isNumber()) {
                    throw BizException.badRequest("store_ids must be an array of numbers");
                }
            }
            return;
        }
        if ("exception_types".equals(field)) {
            if (condition.isArray()) {
                for (JsonNode item : condition) {
                    if (!item.isTextual()) {
                        throw BizException.badRequest("exception_types must contain strings");
                    }
                }
                return;
            }
            if (condition.isTextual()) {
                return;
            }
            if (!condition.isObject()) {
                throw BizException.badRequest("exception_types must be a string, array or operator object");
            }
            Iterator<Map.Entry<String, JsonNode>> ops = condition.fields();
            while (ops.hasNext()) {
                Map.Entry<String, JsonNode> op = ops.next();
                if (!Set.of("eq", "in").contains(op.getKey())) {
                    throw BizException.badRequest("Unsupported exception_types operator: " + op.getKey());
                }
                if ("eq".equals(op.getKey()) && !op.getValue().isTextual()) {
                    throw BizException.badRequest("exception_types eq requires a string");
                }
                if ("in".equals(op.getKey())) {
                    if (!op.getValue().isArray()) {
                        throw BizException.badRequest("exception_types in requires an array");
                    }
                    for (JsonNode item : op.getValue()) {
                        if (!item.isTextual()) {
                            throw BizException.badRequest("exception_types in requires strings");
                        }
                    }
                }
            }
            return;
        }
        if (STRING_FIELDS.contains(field)) {
            if (condition.isTextual()) {
                return;
            }
            if (!condition.isObject()) {
                throw BizException.badRequest(field + " condition must be a string or operator object");
            }
            Iterator<Map.Entry<String, JsonNode>> ops = condition.fields();
            while (ops.hasNext()) {
                Map.Entry<String, JsonNode> op = ops.next();
                if ("eq".equals(op.getKey())) {
                    if (!op.getValue().isTextual()) {
                        throw BizException.badRequest(field + " eq requires a string");
                    }
                } else if ("in".equals(op.getKey())) {
                    if (!op.getValue().isArray()) {
                        throw BizException.badRequest(field + " in requires an array");
                    }
                    for (JsonNode item : op.getValue()) {
                        if (!item.isTextual()) {
                            throw BizException.badRequest(field + " in requires strings");
                        }
                    }
                } else {
                    throw BizException.badRequest("Unsupported " + field + " operator: " + op.getKey());
                }
            }
            return;
        }
        if (condition.isNumber() || condition.isTextual()) {
            toBigDecimal(condition);
            return;
        }
        if (!condition.isObject()) {
            throw BizException.badRequest(field + " condition must be a scalar or operator object");
        }
        Iterator<Map.Entry<String, JsonNode>> ops = condition.fields();
        while (ops.hasNext()) {
            Map.Entry<String, JsonNode> op = ops.next();
            if (!OPS.contains(op.getKey())) {
                throw BizException.badRequest("Unsupported operator: " + op.getKey());
            }
            if ("in".equals(op.getKey())) {
                if (!op.getValue().isArray()) {
                    throw BizException.badRequest(field + " in requires an array");
                }
                for (JsonNode item : op.getValue()) {
                    toBigDecimal(item);
                }
            } else {
                toBigDecimal(op.getValue());
            }
        }
    }

    private JsonNode parseObject(String conditionJson) {
        try {
            JsonNode root = JSON.readTree(unwrapJson(conditionJson));
            if (root == null || !root.isObject()) {
                throw BizException.conflict("Approval condition_json must be a JSON object");
            }
            return root;
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            throw BizException.conflict("Approval condition_json is invalid");
        }
    }

    private List<JsonNode> conditionArray(String field, JsonNode condition) {
        if (condition.isArray()) {
            List<JsonNode> items = new ArrayList<>();
            condition.forEach(items::add);
            return items;
        }
        if (condition.isObject() && condition.has("in") && condition.get("in").isArray()) {
            List<JsonNode> items = new ArrayList<>();
            condition.get("in").forEach(items::add);
            return items;
        }
        throw BizException.conflict(field + " condition must be an array or in operator");
    }

    private Collection<String> toStringCollection(Object value) {
        if (value == null) {
            return List.of();
        }
        if (value instanceof Collection<?> collection) {
            List<String> result = new ArrayList<>();
            for (Object item : collection) {
                if (item != null) {
                    result.add(String.valueOf(item));
                }
            }
            return result;
        }
        return List.of(String.valueOf(value));
    }

    private BigDecimal toBigDecimal(Object value) {
        if (value instanceof JsonNode node) {
            if (!node.isNumber() && !node.isTextual()) {
                throw BizException.conflict("Approval condition value must be numeric");
            }
            value = node.isNumber() ? node.decimalValue() : node.asText();
        }
        try {
            return new BigDecimal(String.valueOf(value));
        } catch (NumberFormatException ex) {
            throw BizException.conflict("Approval condition value must be numeric: " + value);
        }
    }

    private boolean compare(String operator, BigDecimal left, BigDecimal right) {
        int cmp = left.compareTo(right);
        return switch (operator) {
            case "eq" -> cmp == 0;
            case "gte" -> cmp >= 0;
            case "lte" -> cmp <= 0;
            case "gt" -> cmp > 0;
            case "lt" -> cmp < 0;
            default -> false;
        };
    }

    private String unwrapJson(String raw) {
        String text = raw == null ? null : raw.trim();
        if (text == null) {
            return null;
        }
        if (text.startsWith("\"") && text.endsWith("\"")) {
            try {
                return JSON.readValue(text, String.class);
            } catch (Exception ignored) {
                return text;
            }
        }
        return text;
    }
}
