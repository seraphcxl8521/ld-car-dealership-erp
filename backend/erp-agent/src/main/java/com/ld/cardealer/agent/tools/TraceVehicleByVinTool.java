package com.ld.cardealer.agent.tools;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ld.cardealer.agent.tool.AgentPiiSanitizer;
import com.ld.cardealer.agent.tool.AgentRiskLevel;
import com.ld.cardealer.agent.tool.AgentTool;
import com.ld.cardealer.agent.tool.AgentToolContext;
import com.ld.cardealer.agent.tool.AgentToolResult;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.finance.domain.VehicleCostItem;
import com.ld.cardealer.finance.infrastructure.VehicleCostItemMapper;
import com.ld.cardealer.infra.audit.AuditLogQueryService;
import com.ld.cardealer.infra.audit.AuditLogQueryService.AuditLogView;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.sales.domain.SalesOrder;
import com.ld.cardealer.sales.infrastructure.SalesDocumentQueryMapper;
import com.ld.cardealer.sales.infrastructure.SalesOrderMapper;
import com.ld.cardealer.vehicle.domain.VehicleUnit;
import com.ld.cardealer.vehicle.infrastructure.VehicleMapper;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class TraceVehicleByVinTool implements AgentTool {

    private static final int AUDIT_TRAIL_LIMIT = 20;

    private static final String INPUT_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "vin": {
                  "type": "string",
                  "description": "车架号 VIN"
                }
              },
              "required": ["vin"]
            }
            """;

    private final VehicleMapper vehicleMapper;
    private final SalesOrderMapper salesOrderMapper;
    private final SalesDocumentQueryMapper salesDocumentQueryMapper;
    private final VehicleCostItemMapper vehicleCostItemMapper;
    private final AuditLogQueryService auditLogQueryService;
    private final AgentPiiSanitizer sanitizer;

    public TraceVehicleByVinTool(VehicleMapper vehicleMapper, SalesOrderMapper salesOrderMapper,
                                 SalesDocumentQueryMapper salesDocumentQueryMapper,
                                 VehicleCostItemMapper vehicleCostItemMapper,
                                 AuditLogQueryService auditLogQueryService,
                                 AgentPiiSanitizer sanitizer) {
        this.vehicleMapper = vehicleMapper;
        this.salesOrderMapper = salesOrderMapper;
        this.salesDocumentQueryMapper = salesDocumentQueryMapper;
        this.vehicleCostItemMapper = vehicleCostItemMapper;
        this.auditLogQueryService = auditLogQueryService;
        this.sanitizer = sanitizer;
    }

    @Override
    public String name() {
        return "trace_vehicle_by_vin";
    }

    @Override
    public String title() {
        return "按 VIN 追溯整车全生命周期";
    }

    @Override
    public String description() {
        return "按 VIN 只读追溯车辆在库状态、库龄、PDI、合格证、销售单、交车记录、成本毛利与最近审计轨迹";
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
        TenantContext.CurrentUser current = currentUser(context);
        String vin = requireVin(arguments);
        VehicleUnit unit = vehicleMapper.selectOne(new LambdaQueryWrapper<VehicleUnit>()
                .eq(VehicleUnit::getTenantId, current.tenantId())
                .eq(VehicleUnit::getVin, vin)
                .last("LIMIT 1"));
        if (unit == null) {
            throw BizException.notFound("Vehicle not found for VIN: " + vin);
        }
        requireStore(context, unit.getStoreId());

        boolean costVisible = current.canViewVehicleCost();
        List<SalesOrder> orders = ordersForVin(current, vin);
        List<Map<String, Object>> deliveryRows = deliveriesForVin(current, unit, vin);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("vin", unit.getVin());
        data.put("vehicle", vehicleView(unit, costVisible));
        data.put("salesOrders", orderViews(orders));
        data.put("deliveries", deliveryViews(deliveryRows));
        if (costVisible) {
            data.put("costAndMargin", costAndMargin(current, unit, orders, deliveryRows));
        }
        data.put("auditTrail", auditTrail(vin));
        return AgentToolResult.ok(sanitizer.sanitizeMap(data));
    }

    private TenantContext.CurrentUser currentUser(AgentToolContext context) {
        if (context != null && context.currentUser() != null) {
            return context.currentUser();
        }
        return TenantContext.require();
    }

    private String requireVin(Map<String, Object> arguments) {
        Object raw = arguments == null ? null : arguments.get("vin");
        if (raw == null || String.valueOf(raw).isBlank()) {
            throw BizException.badRequest("vin is required");
        }
        return String.valueOf(raw).trim();
    }

    private void requireStore(AgentToolContext context, long storeId) {
        if (context == null || !context.allowedStoreIds().contains(storeId)) {
            throw BizException.forbidden("Store is outside the authorized Agent store subset");
        }
    }

    private List<SalesOrder> ordersForVin(TenantContext.CurrentUser current, String vin) {
        List<SalesOrder> orders = salesOrderMapper.selectList(new LambdaQueryWrapper<SalesOrder>()
                .eq(SalesOrder::getTenantId, current.tenantId())
                .eq(SalesOrder::getVin, vin)
                .orderByDesc(SalesOrder::getCreatedAt)
                .orderByDesc(SalesOrder::getId));
        return orders == null ? List.of() : orders;
    }

    private List<Map<String, Object>> deliveriesForVin(TenantContext.CurrentUser current,
                                                       VehicleUnit unit, String vin) {
        List<Map<String, Object>> rows = salesDocumentQueryMapper.listDeliveries(
                current.tenantId(), unit.getStoreId(), null, "%" + vin + "%", null,
                null, null, null, null, AUDIT_TRAIL_LIMIT, 0L);
        if (rows == null) {
            return List.of();
        }
        List<Map<String, Object>> matched = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            if (vin.equals(field(row, "vin", "vin"))) {
                matched.add(row);
            }
        }
        return matched;
    }

    private Map<String, Object> vehicleView(VehicleUnit unit, boolean costVisible) {
        LocalDateTime inboundAt = unit.getInboundAt();
        long ageDays = inboundAt == null ? 0L : Math.max(0L,
                ChronoUnit.DAYS.between(inboundAt.toLocalDate(), LocalDate.now()));
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", unit.getId());
        view.put("storeId", unit.getStoreId());
        view.put("vin", unit.getVin());
        view.put("vehicleSkuId", unit.getVehicleSkuId());
        view.put("status", unit.getStatus());
        view.put("damageStatus", unit.getDamageStatus());
        view.put("pdiStatus", unit.getPdiStatus());
        view.put("certStatus", unit.getCertStatus());
        view.put("lockedBizType", unit.getLockedBizType());
        view.put("lockedBizId", unit.getLockedBizId());
        view.put("lockExpireAt", unit.getLockExpireAt());
        view.put("inboundAt", inboundAt);
        view.put("deliveredAt", unit.getDeliveredAt());
        view.put("ageDays", ageDays);
        view.put("ageWarning", ageDays > 90 ? "DANGER" : ageDays > 60 ? "WARNING" : "NORMAL");
        if (costVisible) {
            view.put("purchasePriceCents", unit.getPurchasePriceCents());
        }
        return view;
    }

    private List<Map<String, Object>> orderViews(List<SalesOrder> orders) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (SalesOrder order : orders) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", order.getId());
            row.put("orderNo", order.getOrderNo());
            row.put("storeId", order.getStoreId());
            row.put("status", order.getStatus());
            row.put("orderMode", order.getOrderMode());
            row.put("paymentMethod", order.getPaymentMethod());
            row.put("vin", order.getVin());
            row.put("vehicleSalePriceCents", order.getVehicleSalePriceCents());
            row.put("paidAmountCents", order.getPaidAmountCents());
            row.put("customerId", order.getCustomerId());
            row.put("salesConsultantId", order.getSalesConsultantId());
            row.put("createdAt", order.getCreatedAt());
            row.put("signedAt", order.getSignedAt());
            row.put("deliveredAt", order.getDeliveredAt());
            row.put("expectedDeliveryDate", order.getExpectedDeliveryDate());
            row.put("cancelledAt", order.getCancelledAt());
            result.add(row);
        }
        return result;
    }

    private List<Map<String, Object>> deliveryViews(List<Map<String, Object>> deliveries) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> source : deliveries) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", field(source, "id", "id"));
            row.put("orderId", field(source, "order_id", "orderId"));
            row.put("storeId", field(source, "store_id", "storeId"));
            row.put("vin", field(source, "vin", "vin"));
            row.put("orderNo", field(source, "order_no", "orderNo"));
            row.put("deliveredBy", field(source, "delivered_by", "deliveredBy"));
            row.put("deliveredAt", field(source, "delivered_at", "deliveredAt"));
            row.put("deliveryApprovalId", field(source, "delivery_approval_id", "deliveryApprovalId"));
            row.put("certificateHandedOver", field(source, "certificate_handed_over", "certificateHandedOver"));
            row.put("accountingPeriod", field(source, "accounting_period", "accountingPeriod"));
            row.put("vehicleSalePriceCents", field(source, "vehicle_sale_price_cents", "vehicleSalePriceCents"));
            result.add(row);
        }
        return result;
    }

    private Map<String, Object> costAndMargin(TenantContext.CurrentUser current, VehicleUnit unit,
                                              List<SalesOrder> orders, List<Map<String, Object>> deliveries) {
        SalesOrder deliveredOrder = orders.stream()
                .filter(order -> "DELIVERED".equals(order.getStatus()))
                .findFirst()
                .orElse(orders.isEmpty() ? null : orders.getFirst());
        long revenueCents = deliveredOrder == null || deliveredOrder.getVehicleSalePriceCents() == null
                ? 0L : deliveredOrder.getVehicleSalePriceCents();
        String deliveryPeriod = null;
        for (Map<String, Object> delivery : deliveries) {
            Object value = field(delivery, "accounting_period", "accountingPeriod");
            if (value != null && !String.valueOf(value).isBlank()) {
                deliveryPeriod = String.valueOf(value);
                break;
            }
        }
        if (deliveryPeriod == null) {
            LocalDateTime deliveredAt = deliveredOrder == null ? unit.getDeliveredAt()
                    : deliveredOrder.getDeliveredAt();
            deliveryPeriod = YearMonth.from(deliveredAt == null ? LocalDateTime.now() : deliveredAt).toString();
        }
        List<VehicleCostItem> items = vehicleCostItemMapper.selectList(new LambdaQueryWrapper<VehicleCostItem>()
                .eq(VehicleCostItem::getTenantId, current.tenantId())
                .eq(VehicleCostItem::getVehicleUnitId, unit.getId()));
        if (items == null) {
            items = List.of();
        }
        long snapshotCostCents = 0L;
        long dynamicCostCents = 0L;
        for (VehicleCostItem item : items) {
            long amount = item.getAmountCents() == null ? 0L : item.getAmountCents();
            long cost = "DEDUCT".equals(item.getDirection()) ? -amount : amount;
            dynamicCostCents += cost;
            if (item.getAccountingPeriod() != null && item.getAccountingPeriod().compareTo(deliveryPeriod) <= 0) {
                snapshotCostCents += cost;
            }
        }
        Map<String, Object> margin = new LinkedHashMap<>();
        margin.put("purchasePriceCents", unit.getPurchasePriceCents());
        margin.put("deliveryPeriod", deliveryPeriod);
        margin.put("revenueCents", revenueCents);
        margin.put("costItemCount", items.size());
        margin.put("snapshotCostCents", snapshotCostCents);
        margin.put("dynamicCostCents", dynamicCostCents);
        margin.put("snapshotGrossMarginCents", revenueCents - snapshotCostCents);
        margin.put("dynamicGrossMarginCents", revenueCents - dynamicCostCents);
        return margin;
    }

    private List<Map<String, Object>> auditTrail(String vin) {
        List<AuditLogView> rows;
        try {
            rows = auditLogQueryService.vinTimeline(vin);
        } catch (BizException ex) {
            if (ex.getCode() == 403) {
                return List.of();
            }
            throw ex;
        }
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (AuditLogView row : rows.stream().limit(AUDIT_TRAIL_LIMIT).toList()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", row.id());
            item.put("storeId", row.storeId());
            item.put("category", row.category());
            item.put("riskLevel", row.riskLevel());
            item.put("operatorId", row.operatorId());
            item.put("operatorName", row.operatorName());
            item.put("action", row.action());
            item.put("targetType", row.targetType());
            item.put("targetId", row.targetId());
            item.put("bizNo", row.bizNo());
            item.put("vin", row.vin());
            item.put("summary", row.summary());
            item.put("result", row.result());
            item.put("actorType", row.actorType());
            item.put("delegatedByUserId", row.delegatedByUserId());
            item.put("createdAt", row.createdAt());
            result.add(item);
        }
        return result;
    }

    private Object field(Map<String, Object> row, String snake, String camel) {
        Object value = row.get(snake);
        return value != null ? value : row.get(camel);
    }
}
