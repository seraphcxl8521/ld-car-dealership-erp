package com.ld.cardealer.agent.tools;

import com.ld.cardealer.agent.tool.AgentPaginationGuard;
import com.ld.cardealer.agent.tool.AgentPiiSanitizer;
import com.ld.cardealer.agent.tool.AgentRiskLevel;
import com.ld.cardealer.agent.tool.AgentTool;
import com.ld.cardealer.agent.tool.AgentToolContext;
import com.ld.cardealer.agent.tool.AgentToolResult;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.PageRequest;
import com.ld.cardealer.common.PageResult;
import com.ld.cardealer.crm.application.CrmAcquisitionService;
import com.ld.cardealer.crm.application.CrmCareService;
import com.ld.cardealer.crm.domain.CrmCareTask;
import com.ld.cardealer.crm.domain.CrmLead;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

@Component
public class SearchCrmLeadsAndCareTool implements AgentTool {

    private final CrmAcquisitionService acquisitionService;
    private final CrmCareService careService;
    private final AgentPiiSanitizer piiSanitizer;

    public SearchCrmLeadsAndCareTool(CrmAcquisitionService acquisitionService,
                                     CrmCareService careService,
                                     AgentPiiSanitizer piiSanitizer) {
        this.acquisitionService = acquisitionService;
        this.careService = careService;
        this.piiSanitizer = piiSanitizer;
    }

    @Override
    public String name() {
        return "search_crm_leads_and_care";
    }

    @Override
    public String title() {
        return "检索 CRM 线索与关怀任务";
    }

    @Override
    public String description() {
        return "按类型只读检索 CRM 线索列表或客户关怀任务列表摘要，客户手机号等敏感信息强制脱敏。";
    }

    @Override
    public AgentRiskLevel riskLevel() {
        return AgentRiskLevel.L1_READ;
    }

    @Override
    public String inputSchemaJson() {
        return """
                {
                  "type": "object",
                  "required": ["type"],
                  "properties": {
                    "type": {"type": "string", "enum": ["LEADS", "CARE_TASKS"], "description": "查询类型：线索或关怀任务"},
                    "storeId": {"type": "integer", "description": "门店ID，必须在授权门店子集内"},
                    "status": {"type": "string", "description": "状态，支持逗号分隔多个状态"},
                    "keyword": {"type": "string", "description": "关键词"},
                    "page": {"type": "integer", "minimum": 1, "default": 1},
                    "size": {"type": "integer", "minimum": 1, "maximum": 50, "default": 20}
                  }
                }
                """;
    }

    @Override
    public List<String> requiredPermissions() {
        return List.of();
    }

    @Override
    public AgentToolResult execute(AgentToolContext context, Map<String, Object> arguments) {
        Map<String, Object> args = arguments == null ? Map.of() : arguments;
        String type = parseType(args.get("type"));
        Long storeId = parseLong(args.get("storeId"), "storeId");
        requireStore(context, storeId);
        AgentPaginationGuard.Page page = AgentPaginationGuard.resolve(args);
        String status = text(args.get("status"));
        String keyword = text(args.get("keyword"));

        Map<String, Object> data = withStore(storeId, () -> "LEADS".equals(type)
                ? searchLeads(page, storeId, status, keyword)
                : searchCareTasks(page, storeId, status, keyword));
        return AgentToolResult.ok(piiSanitizer.sanitizeMap(data));
    }

    private Map<String, Object> searchLeads(AgentPaginationGuard.Page page, Long storeId,
                                            String status, String keyword) {
        PageResult<CrmAcquisitionService.LeadView> result = acquisitionService.listLeads(
                PageRequest.of(page.page(), page.size()),
                new CrmAcquisitionService.LeadQuery(status, null, null, null,
                        keyword, null, null, null));
        List<Map<String, Object>> items = new ArrayList<>();
        if (result != null && result.items() != null) {
            for (CrmAcquisitionService.LeadView view : result.items()) {
                items.add(toLeadSummary(view));
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("type", "LEADS");
        data.put("items", items);
        data.put("total", result == null ? 0L : result.total());
        data.put("page", result == null ? page.page() : result.page());
        data.put("size", result == null ? page.size() : result.size());
        return data;
    }

    private Map<String, Object> searchCareTasks(AgentPaginationGuard.Page page, Long storeId,
                                                String status, String keyword) {
        PageResult<CrmCareTask> result = careService.listTasks(
                PageRequest.of(page.page(), page.size()),
                new CrmCareService.TaskQuery(status, storeId, null, keyword, null, null, null));
        List<Map<String, Object>> items = new ArrayList<>();
        if (result != null && result.items() != null) {
            for (CrmCareTask task : result.items()) {
                items.add(toCareTaskSummary(task));
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("type", "CARE_TASKS");
        data.put("items", items);
        data.put("total", result == null ? 0L : result.total());
        data.put("page", result == null ? page.page() : result.page());
        data.put("size", result == null ? page.size() : result.size());
        return data;
    }

    private Map<String, Object> toLeadSummary(CrmAcquisitionService.LeadView view) {
        CrmLead lead = view.lead();
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", lead.getId());
        item.put("leadNo", lead.getLeadNo());
        item.put("customerId", lead.getCustomerId());
        item.put("customerName", lead.getCustomerName());
        item.put("mobile", view.maskedMobile());
        item.put("storeId", lead.getStoreId());
        item.put("channelId", lead.getChannelId());
        item.put("campaignId", lead.getCampaignId());
        item.put("intentionVehicleSkuId", lead.getIntentionVehicleSkuId());
        item.put("intentionLevel", lead.getIntentionLevel());
        item.put("ownerUserId", lead.getOwnerUserId());
        item.put("status", lead.getStatus());
        item.put("isGroupDuplicate", lead.getIsGroupDuplicate());
        item.put("nextFollowAt", lead.getNextFollowAt());
        item.put("lastFollowedAt", lead.getLastFollowedAt());
        item.put("convertedAt", lead.getConvertedAt());
        item.put("createdAt", lead.getCreatedAt());
        return item;
    }

    private Map<String, Object> toCareTaskSummary(CrmCareTask task) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", task.getId());
        item.put("taskNo", task.getTaskNo());
        item.put("careType", task.getCareType());
        item.put("cycleKey", task.getCycleKey());
        item.put("customerId", task.getCustomerId());
        item.put("customerVehicleId", task.getCustomerVehicleId());
        item.put("vin", task.getVin());
        item.put("storeId", task.getStoreId());
        item.put("dueDate", task.getDueDate());
        item.put("assigneeUserId", task.getAssigneeUserId());
        item.put("status", task.getStatus());
        item.put("followResult", task.getFollowResult());
        item.put("completedAt", task.getCompletedAt());
        item.put("closedAt", task.getClosedAt());
        item.put("createdAt", task.getCreatedAt());
        return item;
    }

    private String parseType(Object value) {
        String type = text(value);
        if (type == null) {
            throw BizException.badRequest("type is required and must be LEADS or CARE_TASKS");
        }
        String normalized = type.toUpperCase(Locale.ROOT);
        if (!"LEADS".equals(normalized) && !"CARE_TASKS".equals(normalized)) {
            throw BizException.badRequest("type must be LEADS or CARE_TASKS");
        }
        return normalized;
    }

    private void requireStore(AgentToolContext context, Long storeId) {
        if (storeId != null && (context == null || !context.allowedStoreIds().contains(storeId))) {
            throw BizException.forbidden("Store is outside the authorized Agent store subset");
        }
    }

    private <T> T withStore(Long storeId, Supplier<T> action) {
        if (storeId == null) {
            return action.get();
        }
        TenantContext.CurrentUser original = TenantContext.require();
        TenantContext.set(new TenantContext.CurrentUser(
                original.tenantId(), original.userId(), original.userName(), storeId,
                original.roleCodes(), "STORE", original.actorType(), original.delegatedByUserId(),
                original.permittedStoreIds(), false));
        try {
            return action.get();
        } finally {
            TenantContext.set(original);
        }
    }

    private String text(Object value) {
        if (value == null) {
            return null;
        }
        String trimmed = String.valueOf(value).trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private Long parseLong(Object value, String field) {
        if (value == null || (value instanceof String text && text.isBlank())) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException ex) {
            throw BizException.badRequest(field + " must be numeric");
        }
    }
}
