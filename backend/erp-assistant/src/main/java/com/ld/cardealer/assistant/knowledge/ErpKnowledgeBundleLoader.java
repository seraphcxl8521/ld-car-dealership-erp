package com.ld.cardealer.assistant.knowledge;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeBundleLoader;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeModels;

import java.util.ArrayList;
import java.util.List;

/**
 * 兼容 ERP 知识包现有产物格式：路由权限字段为 {@code roles}（kit 读取 {@code authorities}）。
 * shortcut: 依赖 payloadText 二次映射；待知识包构建脚本直接输出 kit 字段后可删除此类。
 */
public class ErpKnowledgeBundleLoader extends KnowledgeBundleLoader {

    private final ObjectMapper objectMapper;
    private volatile KnowledgeBundle normalized;
    private volatile KnowledgeBundle normalizedFrom;

    public ErpKnowledgeBundleLoader(ObjectMapper objectMapper,
                                    com.cxl.ai.copilot.assistant.autoconfigure.AiAssistantProperties properties) {
        super(objectMapper.copy().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES), properties);
        this.objectMapper = objectMapper;
    }

    @Override
    public KnowledgeBundle bundle() {
        KnowledgeBundle raw = super.bundle();
        KnowledgeBundle current = normalized;
        if (current != null && normalizedFrom == raw) {
            return current;
        }
        KnowledgeBundle result = normalizeRoutes(raw);
        normalized = result;
        normalizedFrom = raw;
        return result;
    }

    private KnowledgeBundle normalizeRoutes(KnowledgeBundle raw) {
        if (raw.payloadText() == null || raw.payloadText().isBlank()) {
            return raw;
        }
        try {
            JsonNode root = objectMapper.readTree(raw.payloadText());
            JsonNode routesNode = root.get("routes");
            if (routesNode == null || !routesNode.isArray()) {
                return raw;
            }
            List<KnowledgeModels.Route> routes = new ArrayList<>();
            boolean changed = false;
            for (JsonNode node : routesNode) {
                List<String> authorities = readList(node.get("authorities"));
                if (authorities.isEmpty()) {
                    List<String> roles = readList(node.get("roles"));
                    if (!roles.isEmpty()) {
                        authorities = roles;
                        changed = true;
                    }
                }
                routes.add(new KnowledgeModels.Route(
                        node.path("path").asText(""),
                        node.path("title").asText(""),
                        node.path("module").asText(""),
                        authorities,
                        readList(node.get("audience")),
                        readList(node.get("suggestedQuestions")),
                        node.path("dynamic").asBoolean(false)
                ));
            }
            if (!changed) {
                return raw;
            }
            return new KnowledgeBundle(raw.manifest(), raw.chunks(), List.copyOf(routes),
                    raw.glossary(), raw.unsupported(), raw.guards(), raw.payloadText(), raw.external());
        } catch (Exception ex) {
            return raw;
        }
    }

    private static List<String> readList(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        for (JsonNode item : node) {
            if (item != null && !item.isNull() && !item.asText("").isBlank()) {
                values.add(item.asText());
            }
        }
        return List.copyOf(values);
    }
}
