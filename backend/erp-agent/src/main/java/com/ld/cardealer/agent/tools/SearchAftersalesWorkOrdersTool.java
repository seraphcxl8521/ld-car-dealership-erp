package com.ld.cardealer.agent.tools;

import com.ld.cardealer.aftersales.application.AftersalesDocumentQuery;
import com.ld.cardealer.aftersales.application.AftersalesService;
import com.ld.cardealer.aftersales.domain.AftWorkOrder;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiTool;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.core.tool.PaginationGuard;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.PageRequest;
import com.ld.cardealer.common.PageResult;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

@Component
public class SearchAftersalesWorkOrdersTool implements AiTool {

    private final AftersalesService aftersalesService;
    private final PiiSanitizer piiSanitizer;

    public SearchAftersalesWorkOrdersTool(AftersalesService aftersalesService,
                                          PiiSanitizer piiSanitizer) {
        this.aftersalesService = aftersalesService;
        this.piiSanitizer = piiSanitizer;
    }

    @Override
    public String name() {
        return "search_aftersales_work_orders";
    }

    @Override
    public String title() {
        return "检索售后维保工单";
    }

    @Override
    public String description() {
        return "按门店、工单号、VIN 与状态只读检索售后维保工单摘要，返回分页结果，金额单位为分。";
    }

    @Override
    public AiToolRiskLevel riskLevel() {
        return AiToolRiskLevel.L1_READ;
    }

    @Override
    public String inputSchemaJson() {
        return """
                {
                  "type": "object",
                  "properties": {
                    "storeId": {"type": "integer", "description": "门店ID，必须在授权门店子集内"},
                    "workOrderNo": {"type": "string", "description": "工单号"},
                    "vin": {"type": "string", "description": "车架号VIN"},
                    "status": {"type": "string", "description": "工单状态，支持逗号分隔多个状态"},
                    "page": {"type": "integer", "minimum": 1, "default": 1},
                    "size": {"type": "integer", "minimum": 1, "maximum": 50, "default": 20}
                  }
                }
                """;
    }

    @Override
    public List<String> requiredAuthorities() {
        return List.of();
    }

    @Override
    public ToolExecutionResult execute(AiToolContext context, Map<String, Object> arguments) {
        Map<String, Object> args = arguments == null ? Map.of() : arguments;
        Long storeId = parseLong(args.get("storeId"), "storeId");
        AgentToolSupport.requireStore(context, storeId);
        PaginationGuard.Page page = PaginationGuard.resolve(args);
        String workOrderNo = text(args.get("workOrderNo"));
        String vin = text(args.get("vin"));
        String status = text(args.get("status"));
        String keyword = workOrderNo != null ? workOrderNo : vin;

        PageResult<AftWorkOrder> result = withStore(storeId, () -> aftersalesService.listWorkOrders(
                AftersalesDocumentQuery.of(page.page(), page.size(), status, keyword,
                        null, null, null),
                null, null));

        List<Map<String, Object>> items = new ArrayList<>();
        if (result != null && result.items() != null) {
            for (AftWorkOrder order : result.items()) {
                items.add(toSummary(order));
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", items);
        data.put("total", result == null ? 0L : result.total());
        data.put("page", result == null ? page.page() : result.page());
        data.put("size", result == null ? page.size() : result.size());
        if (result != null && result.summary() != null) {
            data.put("summary", result.summary());
        }
        return ToolExecutionResult.ok(piiSanitizer.sanitizeMap(data));
    }

    private Map<String, Object> toSummary(AftWorkOrder order) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("woNo", order.getWoNo());
        item.put("status", order.getStatus());
        item.put("plateNo", order.getPlateNo());
        item.put("vin", order.getVin());
        item.put("storeId", order.getStoreId());
        item.put("customerName", order.getCustomerName());
        item.put("customerMobile", order.getCustomerMobileMasked());
        item.put("serviceAdvisorId", order.getServiceAdvisorId());
        item.put("repairType", order.getRepairType());
        item.put("laborTotalCents", order.getLaborTotalCents());
        item.put("partTotalCents", order.getPartTotalCents());
        item.put("discountCents", order.getDiscountCents());
        item.put("receivableTotalCents", order.getReceivableTotalCents());
        item.put("paidTotalCents", order.getPaidTotalCents());
        item.put("createdAt", order.getCreatedAt());
        item.put("promisedFinishAt", order.getPromisedFinishAt());
        item.put("settledAt", order.getSettledAt());
        item.put("closedAt", order.getClosedAt());
        return item;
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
