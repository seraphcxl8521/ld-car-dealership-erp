package com.ld.cardealer.agent.tools;

import com.cxl.ai.copilot.assistant.knowledge.KnowledgeModels;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeSearchService;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiTool;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.ld.cardealer.assistant.spi.ErpPrincipalResolver;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class SearchErpHelpDocsTool implements AiTool {

    private static final int DEFAULT_LIMIT = 5;
    private static final int MAX_LIMIT = 10;
    private static final int MAX_CONTENT_CHARS = 900;

    private static final String INPUT_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "query": {
                  "type": "string",
                  "description": "帮助问题或关键词"
                },
                "module": {
                  "type": "string",
                  "description": "可选模块：sales、vehicle、finance、aftersales、iam、master、crm、analytics、hr、approval、audit、platform、assistant"
                },
                "limit": {
                  "type": "integer",
                  "minimum": 1,
                  "maximum": 10,
                  "default": 5,
                  "description": "返回条数，默认 5，最大 10"
                }
              },
              "required": ["query"]
            }
            """;

    private final KnowledgeSearchService knowledgeSearchService;
    private final PiiSanitizer sanitizer;

    public SearchErpHelpDocsTool(KnowledgeSearchService knowledgeSearchService,
                                 PiiSanitizer sanitizer) {
        this.knowledgeSearchService = knowledgeSearchService;
        this.sanitizer = sanitizer;
    }

    @Override
    public String name() {
        return "search_erp_help_docs";
    }

    @Override
    public String title() {
        return "检索 ERP 帮助文档";
    }

    @Override
    public String description() {
        return "检索 ERP 帮助知识包中的操作步骤与业务规则，并返回当前用户有权限的站内路由";
    }

    @Override
    public AiToolRiskLevel riskLevel() {
        return AiToolRiskLevel.L1_READ;
    }

    @Override
    public String inputSchemaJson() {
        return INPUT_SCHEMA;
    }

    @Override
    public List<String> requiredAuthorities() {
        return List.of();
    }

    @Override
    public ToolExecutionResult execute(AiToolContext context, Map<String, Object> arguments) {
        String query = requireQuery(arguments);
        String module = optionalString(arguments.get("module"));
        int limit = limit(arguments.get("limit"));
        PrincipalContext principal = resolvePrincipal(context);
        KnowledgeModels.SearchResult searchResult =
                knowledgeSearchService.search(principal, query, module, limit, List.of());
        List<Map<String, Object>> hits = new ArrayList<>();
        if (searchResult != null && searchResult.hits() != null) {
            for (KnowledgeModels.SearchHit hit : searchResult.hits()) {
                KnowledgeModels.Chunk chunk = hit.chunk();
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", chunk.id());
                row.put("referenceId", chunk.referenceId());
                row.put("docId", chunk.docId());
                row.put("docTitle", chunk.docTitle());
                row.put("sectionId", chunk.sectionId());
                row.put("sectionTitle", chunk.sectionTitle());
                row.put("module", chunk.module());
                row.put("content", truncate(chunk.content(), MAX_CONTENT_CHARS));
                row.put("score", hit.score());
                hits.add(row);
            }
        }
        List<Map<String, Object>> routes = new ArrayList<>();
        for (KnowledgeModels.Route route : knowledgeSearchService.lookupPermittedRoutes(principal, query, limit)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("path", route.path());
            row.put("title", route.title());
            row.put("module", route.module());
            routes.add(row);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("query", query);
        data.put("module", module);
        data.put("searchMode", searchResult == null ? "EMPTY" : searchResult.mode());
        data.put("hits", hits);
        data.put("routes", routes);
        return ToolExecutionResult.ok(sanitizer.sanitizeMap(data));
    }

    private PrincipalContext resolvePrincipal(AiToolContext context) {
        if (context != null && context.principal() != null) {
            return context.principal();
        }
        TenantContext.CurrentUser current = TenantContext.peek();
        return current == null ? null : ErpPrincipalResolver.toPrincipal(current);
    }

    private String requireQuery(Map<String, Object> arguments) {
        String query = optionalString(arguments == null ? null : arguments.get("query"));
        if (query == null) {
            throw BizException.badRequest("query is required");
        }
        return query;
    }

    private String optionalString(Object raw) {
        if (raw == null) {
            return null;
        }
        String text = String.valueOf(raw).trim();
        return text.isEmpty() ? null : text;
    }

    private int limit(Object raw) {
        int value;
        if (raw == null || (raw instanceof String text && text.isBlank())) {
            value = DEFAULT_LIMIT;
        } else if (raw instanceof Number number) {
            value = number.intValue();
        } else {
            try {
                value = Integer.parseInt(String.valueOf(raw).trim());
            } catch (NumberFormatException ex) {
                throw BizException.badRequest("limit must be an integer");
            }
        }
        if (value < 1 || value > MAX_LIMIT) {
            throw BizException.badRequest("limit must be between 1 and " + MAX_LIMIT);
        }
        return value;
    }

    private String truncate(String text, int maxChars) {
        if (text == null || text.length() <= maxChars) {
            return text;
        }
        return text.substring(0, maxChars);
    }
}
