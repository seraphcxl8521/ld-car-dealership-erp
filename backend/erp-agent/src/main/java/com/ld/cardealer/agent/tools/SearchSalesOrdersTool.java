package com.ld.cardealer.agent.tools;

import com.ld.cardealer.agent.tool.AgentPaginationGuard;
import com.ld.cardealer.agent.tool.AgentPiiSanitizer;
import com.ld.cardealer.agent.tool.AgentRiskLevel;
import com.ld.cardealer.agent.tool.AgentTool;
import com.ld.cardealer.agent.tool.AgentToolContext;
import com.ld.cardealer.agent.tool.AgentToolResult;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.PageResult;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.master.api.CustomerFacade;
import com.ld.cardealer.master.domain.Customer;
import com.ld.cardealer.sales.application.SalesDocumentQuery;
import com.ld.cardealer.sales.application.SalesOrderService;
import com.ld.cardealer.sales.domain.SalesOrder;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class SearchSalesOrdersTool implements AgentTool {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final SalesOrderService salesOrderService;
    private final CustomerFacade customerFacade;
    private final AgentPiiSanitizer piiSanitizer;

    public SearchSalesOrdersTool(SalesOrderService salesOrderService, CustomerFacade customerFacade,
                                 AgentPiiSanitizer piiSanitizer) {
        this.salesOrderService = salesOrderService;
        this.customerFacade = customerFacade;
        this.piiSanitizer = piiSanitizer;
    }

    @Override
    public String name() {
        return "search_sales_orders";
    }

    @Override
    public String title() {
        return "销售订单只读检索";
    }

    @Override
    public String description() {
        return "按门店、订单号、状态或关键词分页检索销售订单脱敏摘要（默认 20 条，最多 50 条）。";
    }

    @Override
    public AgentRiskLevel riskLevel() {
        return AgentRiskLevel.L1_READ;
    }

    @Override
    public String inputSchemaJson() {
        return """
                {"type":"object","properties":{
                  "storeId":{"type":"integer"},
                  "orderNo":{"type":"string"},
                  "status":{"type":"string"},
                  "keyword":{"type":"string"},
                  "page":{"type":"integer","minimum":1},
                  "size":{"type":"integer","minimum":1,"maximum":50}
                }}
                """;
    }

    @Override
    public List<String> requiredPermissions() {
        return List.of();
    }

    @Override
    public AgentToolResult execute(AgentToolContext context, Map<String, Object> arguments) {
        TenantContext.CurrentUser current = context.currentUser();
        if (current == null) {
            throw BizException.unauthorized("Agent context is missing current user");
        }
        AgentPaginationGuard.Page page = AgentPaginationGuard.resolve(arguments);
        Long requestedStoreId = optionalLong(arguments, "storeId");
        long storeId;
        if (requestedStoreId != null) {
            requireStore(context, requestedStoreId);
            storeId = requestedStoreId;
        } else {
            storeId = current.currentStoreId();
        }
        String orderNo = stringArg(arguments, "orderNo");
        String keyword = stringArg(arguments, "keyword");
        String status = stringArg(arguments, "status");
        String queryKeyword = orderNo != null ? orderNo : keyword;
        SalesDocumentQuery query = SalesDocumentQuery.of(page.page(), page.size(), status,
                queryKeyword, null, null, null, null, null, null);

        TenantContext.CurrentUser previous = TenantContext.peek();
        TenantContext.set(withStore(current, storeId));
        try {
            PageResult<SalesOrder> result = salesOrderService.listCurrentStore(query);
            List<Map<String, Object>> items = new ArrayList<>();
            if (result != null && result.items() != null) {
                for (SalesOrder order : result.items()) {
                    items.add(toSummary(order));
                }
            }
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("items", items);
            data.put("total", result == null ? 0L : result.total());
            data.put("page", result == null ? page.page() : result.page());
            data.put("size", result == null ? page.size() : result.size());
            data.put("summary", result == null || result.summary() == null
                    ? Map.of() : result.summary());
            return AgentToolResult.ok(piiSanitizer.sanitizeMap(data));
        } finally {
            restore(previous);
        }
    }

    private Map<String, Object> toSummary(SalesOrder order) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", order.getId());
        row.put("orderNo", order.getOrderNo());
        row.put("storeId", order.getStoreId());
        row.put("customerId", order.getCustomerId());
        if (order.getCustomerId() != null) {
            try {
                Customer customer = customerFacade.decryptPii(
                        customerFacade.requireCustomer(order.getCustomerId()));
                if (customer != null) {
                    row.put("customerName", customer.getCustomerName());
                    row.put("customerMobile", customer.getMobile());
                    row.put("customerIdCardNo", customer.getIdCardNo());
                }
            } catch (RuntimeException ignored) {
                // Customer enrichment is best-effort; order summary remains usable without it.
            }
        }
        row.put("salesConsultantId", order.getSalesConsultantId());
        row.put("vin", order.getVin());
        row.put("orderMode", order.getOrderMode());
        row.put("paymentMethod", order.getPaymentMethod());
        row.put("status", order.getStatus());
        row.put("vehicleSalePriceCents", order.getVehicleSalePriceCents());
        row.put("paidAmountCents", order.getPaidAmountCents());
        row.put("createdAt", formatDateTime(order.getCreatedAt()));
        row.put("signedAt", formatDateTime(order.getSignedAt()));
        row.put("deliveredAt", formatDateTime(order.getDeliveredAt()));
        row.put("expectedDeliveryDate", formatDate(order.getExpectedDeliveryDate()));
        return row;
    }

    private void requireStore(AgentToolContext context, long storeId) {
        if (context.allowedStoreIds() == null || !context.allowedStoreIds().contains(storeId)) {
            throw BizException.forbidden("Store is outside the authorized Agent store subset");
        }
    }

    private TenantContext.CurrentUser withStore(TenantContext.CurrentUser user, long storeId) {
        return new TenantContext.CurrentUser(user.tenantId(), user.userId(), user.userName(), storeId,
                user.roleCodes(), user.dataScope(), user.actorType(), user.delegatedByUserId(),
                user.permittedStoreIds(), user.allStores());
    }

    private void restore(TenantContext.CurrentUser previous) {
        if (previous == null) {
            TenantContext.clear();
        } else {
            TenantContext.set(previous);
        }
    }

    private Long optionalLong(Map<String, Object> arguments, String key) {
        Object value = arguments == null ? null : arguments.get(key);
        if (value == null || (value instanceof String text && text.isBlank())) {
            return null;
        }
        long parsed;
        if (value instanceof Number number) {
            parsed = number.longValue();
        } else {
            try {
                parsed = Long.parseLong(String.valueOf(value).trim());
            } catch (NumberFormatException ex) {
                throw BizException.badRequest(key + " must be numeric");
            }
        }
        if (parsed <= 0) {
            throw BizException.badRequest(key + " must be positive");
        }
        return parsed;
    }

    private String stringArg(Map<String, Object> arguments, String key) {
        Object value = arguments == null ? null : arguments.get(key);
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : text;
    }

    private String formatDateTime(LocalDateTime value) {
        return value == null ? null : DATE_TIME.format(value);
    }

    private String formatDate(LocalDate value) {
        return value == null ? null : value.toString();
    }
}
