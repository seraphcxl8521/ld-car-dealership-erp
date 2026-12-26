package com.ld.cardealer.agent.tools;

import com.ld.cardealer.agent.tool.AgentPiiSanitizer;
import com.ld.cardealer.agent.tool.AgentRiskLevel;
import com.ld.cardealer.agent.tool.AgentTool;
import com.ld.cardealer.agent.tool.AgentToolContext;
import com.ld.cardealer.agent.tool.AgentToolResult;
import com.ld.cardealer.analytics.application.AnalyticsQueryService;
import com.ld.cardealer.analytics.application.AnalyticsQueryService.AnalyticsQuerySpec;
import com.ld.cardealer.common.BizException;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Component
public class QueryAnalyticsMetricsTool implements AgentTool {

    private static final Set<String> DOMAINS = Set.of("OPERATING", "FINANCE", "AFTERSALES", "CRM");

    private static final String INPUT_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "domain": {
                  "type": "string",
                  "enum": ["OPERATING", "FINANCE", "AFTERSALES", "CRM"],
                  "description": "分析域"
                },
                "metricCodes": {
                  "type": "array",
                  "items": {"type": "string"},
                  "description": "白名单指标编码列表"
                },
                "timeCaliber": {
                  "type": "string",
                  "description": "时间口径：经营/财务为 DELIVERY 或 ORDER，售后/CRM 为 SETTLEMENT 或 DELIVERY"
                },
                "marginCaliber": {
                  "type": "string",
                  "enum": ["SNAPSHOT", "DYNAMIC"],
                  "description": "毛利口径"
                },
                "groupBy": {
                  "type": "string",
                  "enum": ["NONE", "STORE", "BRAND", "SPU", "SKU", "MONTH"],
                  "description": "分组维度"
                },
                "filters": {
                  "type": "object",
                  "description": "过滤条件：period、startDate、endDate、storeId、brandId、spuId、skuId、salesConsultantId",
                  "additionalProperties": true
                },
                "consolidated": {
                  "type": "boolean",
                  "description": "是否合并集团口径"
                }
              },
              "required": ["domain"]
            }
            """;

    private final AnalyticsQueryService analyticsQueryService;
    private final AgentPiiSanitizer sanitizer;

    public QueryAnalyticsMetricsTool(AnalyticsQueryService analyticsQueryService,
                                     AgentPiiSanitizer sanitizer) {
        this.analyticsQueryService = analyticsQueryService;
        this.sanitizer = sanitizer;
    }

    @Override
    public String name() {
        return "query_analytics_metrics";
    }

    @Override
    public String title() {
        return "查询经营财务分析指标";
    }

    @Override
    public String description() {
        return "按经营、财务、售后、CRM 白名单口径查询脱敏后的分析指标与分组明细";
    }

    @Override
    public AgentRiskLevel riskLevel() {
        return AgentRiskLevel.L1_READ;
    }

    @Override
    public String inputSchemaJson() {
        return INPUT_SCHEMA;
    }

    @Override
    public List<String> requiredPermissions() {
        return List.of();
    }

    @Override
    public AgentToolResult execute(AgentToolContext context, Map<String, Object> arguments) {
        String domain = requireDomain(arguments);
        List<String> metricCodes = metricCodes(arguments.get("metricCodes"));
        Map<String, Object> filters = filters(arguments.get("filters"));
        Long requestedStoreId = storeId(filters);
        if (requestedStoreId != null) {
            requireStore(context, requestedStoreId);
        } else if (context != null && context.allowedStoreIds().size() == 1) {
            filters.put("storeId", context.allowedStoreIds().getFirst());
        }
        AnalyticsQuerySpec spec = new AnalyticsQuerySpec(
                domain,
                metricCodes,
                optionalString(arguments.get("timeCaliber")),
                optionalString(arguments.get("marginCaliber")),
                optionalString(arguments.get("groupBy")),
                filters,
                optionalBoolean(arguments.get("consolidated"))
        );
        Object result = analyticsQueryService.query(spec);
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) sanitizer.sanitize(result);
        return AgentToolResult.ok(data);
    }

    private void requireStore(AgentToolContext context, long storeId) {
        if (context == null || !context.allowedStoreIds().contains(storeId)) {
            throw BizException.forbidden("Store is outside the authorized Agent store subset");
        }
    }

    private String requireDomain(Map<String, Object> arguments) {
        String raw = optionalString(arguments == null ? null : arguments.get("domain"));
        if (raw == null) {
            throw BizException.badRequest("domain is required");
        }
        String domain = raw.toUpperCase(Locale.ROOT);
        if (!DOMAINS.contains(domain)) {
            throw BizException.badRequest("Unsupported analytics domain: " + raw);
        }
        return domain;
    }

    private List<String> metricCodes(Object raw) {
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof List<?> list)) {
            throw BizException.badRequest("metricCodes must be an array of strings");
        }
        List<String> codes = new ArrayList<>();
        for (Object item : list) {
            if (item == null || String.valueOf(item).isBlank()) {
                throw BizException.badRequest("metricCodes must not contain blank values");
            }
            codes.add(String.valueOf(item).trim());
        }
        return codes;
    }

    private Map<String, Object> filters(Object raw) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (raw == null) {
            return result;
        }
        if (!(raw instanceof Map<?, ?> map)) {
            throw BizException.badRequest("filters must be an object");
        }
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            result.put(String.valueOf(entry.getKey()), entry.getValue());
        }
        return result;
    }

    private Long storeId(Map<String, Object> filters) {
        Object raw = filters.get("storeId");
        if (raw == null || (raw instanceof String text && text.isBlank())) {
            filters.remove("storeId");
            return null;
        }
        if (raw instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(raw).trim());
        } catch (NumberFormatException ex) {
            throw BizException.badRequest("storeId must be numeric");
        }
    }

    private String optionalString(Object raw) {
        if (raw == null) {
            return null;
        }
        String text = String.valueOf(raw).trim();
        return text.isEmpty() ? null : text;
    }

    private Boolean optionalBoolean(Object raw) {
        if (raw == null || (raw instanceof String text && text.isBlank())) {
            return null;
        }
        if (raw instanceof Boolean value) {
            return value;
        }
        if (raw instanceof String text) {
            if ("true".equalsIgnoreCase(text.trim())) {
                return true;
            }
            if ("false".equalsIgnoreCase(text.trim())) {
                return false;
            }
        }
        throw BizException.badRequest("consolidated must be boolean");
    }
}
