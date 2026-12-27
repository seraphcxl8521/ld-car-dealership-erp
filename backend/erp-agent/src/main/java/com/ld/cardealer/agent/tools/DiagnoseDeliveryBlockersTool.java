package com.ld.cardealer.agent.tools;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ld.cardealer.agent.tool.AgentPiiSanitizer;
import com.ld.cardealer.agent.tool.AgentRiskLevel;
import com.ld.cardealer.agent.tool.AgentTool;
import com.ld.cardealer.agent.tool.AgentToolContext;
import com.ld.cardealer.agent.tool.AgentToolResult;
import com.ld.cardealer.approval.api.ApprovalFacade;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.finance.api.ReceivableFacade;
import com.ld.cardealer.finance.domain.Receivable;
import com.ld.cardealer.infra.integration.ContractFacade;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.sales.domain.SalesOrder;
import com.ld.cardealer.sales.infrastructure.SalesOrderMapper;
import com.ld.cardealer.vehicle.api.VehicleFacade;
import com.ld.cardealer.vehicle.domain.VehicleUnit;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public class DiagnoseDeliveryBlockersTool implements AgentTool {

    private static final Set<String> READY_STATUSES =
            Set.of("SIGNED", "DEPOSIT_PAID", "FULL_PAID", "DELIVERY_APPROVED");
    private static final Set<String> CERTIFICATE_READY_STATUSES =
            Set.of("IN_STORE", "REDEEMED", "HANDED_OVER");

    private final SalesOrderMapper salesOrderMapper;
    private final VehicleFacade vehicleFacade;
    private final ContractFacade contractFacade;
    private final ReceivableFacade receivableFacade;
    private final ApprovalFacade approvalFacade;
    private final AgentPiiSanitizer piiSanitizer;

    public DiagnoseDeliveryBlockersTool(SalesOrderMapper salesOrderMapper, VehicleFacade vehicleFacade,
                                        ContractFacade contractFacade, ReceivableFacade receivableFacade,
                                        ApprovalFacade approvalFacade, AgentPiiSanitizer piiSanitizer) {
        this.salesOrderMapper = salesOrderMapper;
        this.vehicleFacade = vehicleFacade;
        this.contractFacade = contractFacade;
        this.receivableFacade = receivableFacade;
        this.approvalFacade = approvalFacade;
        this.piiSanitizer = piiSanitizer;
    }

    @Override
    public String name() {
        return "diagnose_delivery_blockers";
    }

    @Override
    public String title() {
        return "交车阻塞原因诊断";
    }

    @Override
    public String description() {
        return "只读诊断销售订单的交车阻塞原因（PDI、合同、收款、按揭批复、合格证与 SPECIAL_DELIVERY 特批），不触发任何写操作。";
    }

    @Override
    public AgentRiskLevel riskLevel() {
        return AgentRiskLevel.L1_READ;
    }

    @Override
    public String inputSchemaJson() {
        return """
                {"type":"object","properties":{
                  "orderId":{"type":"integer"},
                  "orderNo":{"type":"string"}
                },"anyOf":[{"required":["orderId"]},{"required":["orderNo"]}]}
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
        Long orderId = optionalLong(arguments, "orderId");
        String orderNo = stringArg(arguments, "orderNo");
        if ((orderId == null) == (orderNo == null)) {
            throw BizException.badRequest("Provide exactly one of orderId or orderNo");
        }
        SalesOrder order = orderId != null
                ? salesOrderMapper.selectById(orderId)
                : findOrderByNo(current.tenantId(), orderNo);
        if (order == null || !Objects.equals(order.getTenantId(), current.tenantId())) {
            throw BizException.notFound("Sales order not found");
        }
        if (order.getStoreId() == null) {
            throw BizException.notFound("Sales order has no store");
        }
        requireStore(context, order.getStoreId());

        TenantContext.CurrentUser previous = TenantContext.peek();
        TenantContext.set(withStore(current, order.getStoreId()));
        try {
            return AgentToolResult.ok(piiSanitizer.sanitizeMap(diagnose(order)));
        } finally {
            restore(previous);
        }
    }

    private SalesOrder findOrderByNo(long tenantId, String orderNo) {
        return salesOrderMapper.selectOne(new LambdaQueryWrapper<SalesOrder>()
                .eq(SalesOrder::getTenantId, tenantId)
                .eq(SalesOrder::getOrderNo, orderNo));
    }

    private Map<String, Object> diagnose(SalesOrder order) {
        long tenantId = order.getTenantId();
        long storeId = order.getStoreId();
        List<Map<String, Object>> blockers = new ArrayList<>();

        if (!READY_STATUSES.contains(order.getStatus())) {
            addBlocker(blockers, "订单状态", "当前状态=" + safe(order.getStatus()),
                    "订单状态不满足交车条件（需为已签约、已付定金、已全款或已审批交车）", "销售顾问");
        }

        VehicleUnit unit = null;
        if (order.getVehicleUnitId() == null) {
            addBlocker(blockers, "车辆分配", "未分配车辆", "订单尚未绑定车辆，无法交车", "销售顾问");
        } else {
            unit = vehicleFacade.findForStore(tenantId, storeId, order.getVehicleUnitId()).orElse(null);
            if (unit == null) {
                addBlocker(blockers, "车辆信息", "未找到车辆", "订单绑定的车辆不存在或不属于当前门店", "销售顾问/库管");
            } else {
                if (!"PASSED".equals(unit.getPdiStatus())) {
                    addBlocker(blockers, "VIN/PDI 状态", "VIN=" + safe(order.getVin())
                                    + "，PDI=" + safe(unit.getPdiStatus()),
                            "车辆 PDI 未通过，不能交车", "售后 PDI 专员");
                }
                if (!"SALES_LOCKED".equals(unit.getStatus())) {
                    addBlocker(blockers, "车辆状态", "当前状态=" + safe(unit.getStatus()),
                            "车辆未处于销售锁定状态，不能交车", "销售顾问/库管");
                }
                if (!"SALES_ORDER".equals(unit.getLockedBizType())
                        || !Objects.equals(unit.getLockedBizId(), order.getId())) {
                    addBlocker(blockers, "车辆锁定归属",
                            "锁定业务=" + safe(unit.getLockedBizType()) + "#" + safe(unit.getLockedBizId()),
                            "车辆锁定不属于当前销售订单", "销售顾问/库管");
                }
            }
        }

        if (!contractFacade.hasSignedContractWithLatestSupplement(storeId, order.getId())) {
            addBlocker(blockers, "合同/补充协议签章", "主合同或最新补充协议未签署",
                    "主合同与最新补充协议必须全部签署后才能交车", "销售顾问/合同专员");
        }

        boolean financeDeferred = false;
        List<Receivable> receivables = receivableFacade.listForOrder(tenantId, storeId, order.getId());
        if (receivables == null) {
            receivables = List.of();
        }
        if (receivables.isEmpty()) {
            addBlocker(blockers, "应收记录", "无应收记录", "销售订单没有应收记录，无法确认收款", "销售顾问/财务");
        } else if (!"FINANCE".equals(order.getPaymentMethod())) {
            List<Receivable> unpaid = receivables.stream()
                    .filter(ar -> !"PAID".equals(ar.getStatus()))
                    .toList();
            if (!unpaid.isEmpty()) {
                addBlocker(blockers, "应收款/首付", receivableStatus(unpaid),
                        "全款订单仍有未结清应收款项", "销售顾问/收银财务");
            }
        } else {
            List<Receivable> loanBalances = receivables.stream()
                    .filter(ar -> "LOAN_BALANCE".equals(ar.getFeeCategory()))
                    .toList();
            if (loanBalances.size() != 1) {
                addBlocker(blockers, "按揭应收", "LOAN_BALANCE 数量=" + loanBalances.size(),
                        "按揭订单必须有且仅有一条按揭余额应收记录", "销售顾问/财务");
            } else {
                boolean loanDeferred = !"PAID".equals(loanBalances.getFirst().getStatus());
                financeDeferred = loanDeferred;
                if (loanDeferred && order.getFinanceApprovalFileId() == null) {
                    addBlocker(blockers, "按揭批复状态", "按揭余额未结清且未上传批复文件",
                            "按揭余额未结清时必须提供按揭批复文件", "销售顾问/金融专员");
                }
                List<Receivable> otherUnpaid = receivables.stream()
                        .filter(ar -> !("LOAN_BALANCE".equals(ar.getFeeCategory()) && loanDeferred))
                        .filter(ar -> !"PAID".equals(ar.getStatus()))
                        .toList();
                if (!otherUnpaid.isEmpty()) {
                    addBlocker(blockers, "首付及费用", receivableStatus(otherUnpaid),
                            "首付及各项费用必须已结清", "销售顾问/收银财务");
                }
            }
        }

        boolean certificateDeferred = unit != null
                && !CERTIFICATE_READY_STATUSES.contains(unit.getCertStatus());
        if (financeDeferred || certificateDeferred) {
            ApprovalFacade.ApprovalResult approval = approvalFacade.findSpecialDelivery(storeId, order.getId());
            List<String> requiredExceptions = new ArrayList<>();
            if (financeDeferred) {
                requiredExceptions.add("FINANCE_BALANCE（按揭余额未结清）");
            }
            if (certificateDeferred) {
                requiredExceptions.add("CERT_DEFERRED（合格证未在店）");
            }
            List<String> approvedTypes = approval == null || approval.exceptionTypes() == null
                    ? List.of() : approval.exceptionTypes();
            if (approval == null || !approval.approved()) {
                String status = approval == null ? "未发起特批" : "当前状态=" + safe(approval.status());
                addBlocker(blockers, "SPECIAL_DELIVERY 特批审批", status,
                        "存在需特批交车项（" + String.join("、", requiredExceptions)
                                + "），需 SPECIAL_DELIVERY 审批通过",
                        "销售经理/财务经理/店总");
            } else {
                if (financeDeferred && !approvedTypes.contains("FINANCE_BALANCE")) {
                    addBlocker(blockers, "SPECIAL_DELIVERY 特批范围", "已批准范围=" + approvedTypes,
                            "特批审批未包含 FINANCE_BALANCE（按揭余额未结清）例外",
                            "销售经理/财务经理/店总");
                }
                if (certificateDeferred && !approvedTypes.contains("CERT_DEFERRED")) {
                    addBlocker(blockers, "SPECIAL_DELIVERY 特批范围", "已批准范围=" + approvedTypes,
                            "特批审批未包含 CERT_DEFERRED（合格证未在店）例外",
                            "销售经理/财务经理/店总");
                }
            }
            if (certificateDeferred && (approval == null || !approval.approved()
                    || !approvedTypes.contains("CERT_DEFERRED"))) {
                addBlocker(blockers, "合格证状态", "当前状态=" + safe(unit.getCertStatus()),
                        "合格证未在店/未赎回/未移交，需补齐合格证或取得 CERT_DEFERRED 特批",
                        "库管/合格证专员");
            }
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("orderId", order.getId());
        data.put("orderNo", order.getOrderNo());
        data.put("vin", order.getVin());
        data.put("storeId", storeId);
        data.put("orderStatus", order.getStatus());
        data.put("canDeliver", blockers.isEmpty());
        data.put("blockerCount", blockers.size());
        data.put("blockers", blockers);
        return data;
    }

    private void addBlocker(List<Map<String, Object>> blockers, String checkItem,
                            String currentStatus, String reason, String suggestedRole) {
        Map<String, Object> blocker = new LinkedHashMap<>();
        blocker.put("checkItem", checkItem);
        blocker.put("currentStatus", currentStatus);
        blocker.put("reason", reason);
        blocker.put("suggestedRole", suggestedRole);
        blockers.add(blocker);
    }

    private String receivableStatus(List<Receivable> receivables) {
        return receivables.stream()
                .map(ar -> safe(ar.getFeeCategory()) + ":" + safe(ar.getStatus()))
                .collect(Collectors.joining("，"));
    }

    private String safe(Object value) {
        return value == null ? "UNKNOWN" : String.valueOf(value);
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
}
