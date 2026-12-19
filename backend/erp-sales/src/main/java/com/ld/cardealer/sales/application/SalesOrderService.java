package com.ld.cardealer.sales.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.Money;
import com.ld.cardealer.finance.api.ReceivableFacade;
import com.ld.cardealer.finance.api.ReceivablePaidEvent;
import com.ld.cardealer.finance.api.VehicleMarginFacade;
import com.ld.cardealer.finance.domain.Receivable;
import com.ld.cardealer.approval.api.ApprovalFacade;
import com.ld.cardealer.approval.api.ApprovalCompletedEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.crm.api.CrmLeadFacade;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.integration.ContractFacade;
import com.ld.cardealer.infra.outbox.OutboxWriter;
import com.ld.cardealer.infra.period.PeriodGuard;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.master.api.VehicleCatalogFacade;
import com.ld.cardealer.master.api.CustomerFacade;
import com.ld.cardealer.master.api.CustomerVehicleFacade;
import com.ld.cardealer.master.domain.Customer;
import com.ld.cardealer.sales.domain.SalesOrder;
import com.ld.cardealer.sales.domain.SalesOrderItem;
import com.ld.cardealer.sales.api.DeliveryGuardFacade;
import com.ld.cardealer.sales.infrastructure.DeliveryMapper;
import com.ld.cardealer.sales.infrastructure.SalesOrderItemMapper;
import com.ld.cardealer.sales.infrastructure.SalesOrderMapper;
import com.ld.cardealer.vehicle.api.VehicleFacade;
import com.ld.cardealer.vehicle.domain.VehicleUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class SalesOrderService {

    public record CreateOrderRequest(long customerId, long vehicleId, long salePriceCents,
                                     String paymentMethod, Long financeApprovalFileId, Long leadId) {
    }

    public record OrderView(SalesOrder order, List<SalesOrderItem> items, List<Receivable> receivables) {
    }

    public record OrderViewWithVehicle(SalesOrder order, List<SalesOrderItem> items,
                                       List<Receivable> receivables, VehicleUnit vehicle,
                                       ApprovalFacade.ApprovalResult specialDelivery) {
    }

    public record DeliveryResult(SalesOrder order, VehicleUnit vehicle, List<Receivable> receivables,
                                 long customerVehicleId, VehicleMarginFacade.MarginView margin) {
    }

    private final SalesOrderMapper salesOrderMapper;
    private final SalesOrderItemMapper salesOrderItemMapper;
    private final CustomerFacade customerFacade;
    private final CustomerVehicleFacade customerVehicleFacade;
    private final VehicleFacade vehicleFacade;
    private final ReceivableFacade receivableFacade;
    private final DeliveryMapper deliveryMapper;
    private final AuditService auditService;
    private final VehicleCatalogFacade vehicleCatalogFacade;
    private final DeliveryGuardFacade deliveryGuardFacade;
    private final ApprovalFacade approvalFacade;
    private final VehicleMarginFacade vehicleMarginFacade;
    private final ContractFacade contractFacade;
    private final CrmLeadFacade crmLeadFacade;
    private final OutboxWriter outboxWriter;
    private final ObjectMapper objectMapper;
    private final int lockMinutes;

    public SalesOrderService(SalesOrderMapper salesOrderMapper, SalesOrderItemMapper salesOrderItemMapper,
                             CustomerFacade customerFacade, CustomerVehicleFacade customerVehicleFacade,
                             VehicleFacade vehicleFacade,
                             ReceivableFacade receivableFacade, DeliveryMapper deliveryMapper,
                             AuditService auditService, VehicleCatalogFacade vehicleCatalogFacade,
                             DeliveryGuardFacade deliveryGuardFacade, ApprovalFacade approvalFacade,
                             VehicleMarginFacade vehicleMarginFacade, ContractFacade contractFacade,
                             CrmLeadFacade crmLeadFacade, OutboxWriter outboxWriter,
                             ObjectMapper objectMapper,
                             @Value("${demo.lock-minutes:1440}") int lockMinutes) {
        this.salesOrderMapper = salesOrderMapper;
        this.salesOrderItemMapper = salesOrderItemMapper;
        this.customerFacade = customerFacade;
        this.customerVehicleFacade = customerVehicleFacade;
        this.vehicleFacade = vehicleFacade;
        this.receivableFacade = receivableFacade;
        this.deliveryMapper = deliveryMapper;
        this.auditService = auditService;
        this.vehicleCatalogFacade = vehicleCatalogFacade;
        this.deliveryGuardFacade = deliveryGuardFacade;
        this.approvalFacade = approvalFacade;
        this.vehicleMarginFacade = vehicleMarginFacade;
        this.contractFacade = contractFacade;
        this.crmLeadFacade = crmLeadFacade;
        this.outboxWriter = outboxWriter;
        this.objectMapper = objectMapper;
        this.lockMinutes = lockMinutes;
    }

    @Transactional
    public SalesOrder create(CreateOrderRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "SALES_CONSULTANT")) {
            throw BizException.forbidden("Current role cannot create a sales order");
        }
        Money.requirePositive(request.salePriceCents(), "salePriceCents");
        Customer customer = customerFacade.requireCustomer(request.customerId());
        CrmLeadFacade.LeadAttribution attribution = null;
        if (request.leadId() != null) {
            attribution = crmLeadFacade.resolveForOrder(request.leadId());
            if (attribution.customerId() != customer.getId()) {
                throw BizException.badRequest("Lead customer does not match order customer");
            }
        }
        VehicleUnit unit = vehicleFacade.requireForStore(
                current.tenantId(), current.currentStoreId(), request.vehicleId());
        vehicleCatalogFacade.requireAuthorizedSku(
                current.tenantId(), current.currentStoreId(), unit.getVehicleSkuId());

        SalesOrder order = new SalesOrder();
        order.setId(IdWorker.getId());
        order.setStoreId(current.currentStoreId());
        order.setOrderNo("SO-" + IdWorker.getId());
        order.setCustomerId(customer.getId());
        order.setSalesConsultantId(current.userId());
        order.setVehicleUnitId(unit.getId());
        order.setVin(unit.getVin());
        order.setVehicleSalePriceCents(request.salePriceCents());
        order.setPaidAmountCents(0L);
        order.setStatus("SIGNED");
        String paymentMethod = request.paymentMethod() == null ? "FULL" : request.paymentMethod();
        if (!"FULL".equals(paymentMethod) && !"FINANCE".equals(paymentMethod)) {
            throw BizException.badRequest("paymentMethod must be FULL or FINANCE");
        }
        if ("FINANCE".equals(paymentMethod) && request.financeApprovalFileId() == null) {
            throw BizException.badRequest("financeApprovalFileId is required for FINANCE order");
        }
        order.setOrderMode("SPOT");
        order.setPaymentMethod(paymentMethod);
        order.setFinanceApprovalFileId(request.financeApprovalFileId());
        if (attribution != null) {
            order.setLeadId(attribution.leadId());
            order.setSourceChannelId(attribution.channelId());
            order.setSourceCampaignId(attribution.campaignId());
            order.setReferrerCustomerId(attribution.referrerCustomerId());
        }
        order.setCreatedAt(LocalDateTime.now());
        salesOrderMapper.insert(order);
        if (attribution != null) {
            crmLeadFacade.markConverted(attribution.leadId(), order.getId());
        }

        vehicleFacade.lock(current.tenantId(), current.currentStoreId(), unit.getId(),
                order.getId(), LocalDateTime.now().plusMinutes(lockMinutes));
        contractFacade.createSignedDemoContract(current.tenantId(), current.currentStoreId(),
                order.getId(), order.getOrderNo(), unit.getVin());

        SalesOrderItem item = new SalesOrderItem();
        item.setId(IdWorker.getId());
        item.setStoreId(current.currentStoreId());
        item.setOrderId(order.getId());
        item.setItemType("VEHICLE");
        item.setItemName(unit.getVin());
        item.setAmountCents(request.salePriceCents());
        item.setGift(false);
        salesOrderItemMapper.insert(item);

        if ("FINANCE".equals(paymentMethod)) {
            long downPayment = request.salePriceCents() / 3;
            long loan = request.salePriceCents() - downPayment;
            receivableFacade.createForFinanceOrder(current.tenantId(), current.currentStoreId(),
                    order.getId(), request.salePriceCents(), downPayment, loan, customer.getCustomerName());
        } else {
            receivableFacade.createForOrder(current.tenantId(), current.currentStoreId(),
                    order.getId(), request.salePriceCents(), customer.getCustomerName(), "BALANCE");
        }
        auditService.record("WRITE", "SALES_ORDER_CREATED", "SALES_ORDER", order.getId(),
                order.getOrderNo(), order.getVin(), "Vehicle locked by a sales order", "SUCCESS");
        return order;
    }

    public List<SalesOrder> listCurrentStore() {
        return salesOrderMapper.selectList(new LambdaQueryWrapper<SalesOrder>()
                .eq(SalesOrder::getStoreId, TenantContext.storeId())
                .orderByDesc(SalesOrder::getId));
    }

    public OrderViewWithVehicle detail(long orderId) {
        TenantContext.CurrentUser current = TenantContext.require();
        SalesOrder order = requireOrder(current, orderId);
        List<SalesOrderItem> items = salesOrderItemMapper.selectList(
                new LambdaQueryWrapper<SalesOrderItem>().eq(SalesOrderItem::getOrderId, orderId));
        List<Receivable> receivables = receivableFacade.listForOrder(
                current.tenantId(), current.currentStoreId(), orderId);
        VehicleUnit vehicle = order.getVehicleUnitId() == null ? null : vehicleFacade.findForStore(
                current.tenantId(), current.currentStoreId(), order.getVehicleUnitId()).orElse(null);
        return new OrderViewWithVehicle(order, items, receivables, vehicle,
                approvalFacade.findSpecialDelivery(current.currentStoreId(), orderId));
    }

    @Transactional
    @PeriodGuard
    public DeliveryResult deliver(long orderId) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "STORE_FINANCE", "SALES_CONSULTANT")) {
            throw BizException.forbidden("Current role cannot deliver a vehicle");
        }
        SalesOrder order = requireOrder(current, orderId);
        if (order.getVehicleUnitId() == null) {
            throw BizException.conflict("Order has no vehicle assigned");
        }
        if (!"SIGNED".equals(order.getStatus()) && !"DEPOSIT_PAID".equals(order.getStatus())
                && !"FULL_PAID".equals(order.getStatus())
                && !"DELIVERY_APPROVED".equals(order.getStatus())) {
            throw BizException.conflict("Order is not ready for delivery");
        }
        VehicleUnit unit = vehicleFacade.requireForStore(
                current.tenantId(), current.currentStoreId(), order.getVehicleUnitId());
        if (!"PASSED".equals(unit.getPdiStatus())) {
            throw BizException.conflict("PDI must pass before delivery");
        }

        VehicleCatalogFacade.VehicleSkuSnapshot sku =
                vehicleCatalogFacade.requireSku(current.tenantId(), unit.getVehicleSkuId());
        DeliveryGuardFacade.GuardResult guard = deliveryGuardFacade.guardDelivery(order, unit);
        boolean certificateHandedOver = !guard.certificateDeferred();
        String accountingPeriod = YearMonth.now().toString();
        if (!"SALES_ORDER".equals(unit.getLockedBizType())
                || !order.getId().equals(unit.getLockedBizId())) {
            throw BizException.conflict("Vehicle lock does not belong to this sales order");
        }
        VehicleUnit delivered = vehicleFacade.deliver(
                current.tenantId(), current.currentStoreId(), unit.getId(), order.getId());
        long customerVehicleId = IdWorker.getId();
        LocalDateTime deliveredAt = LocalDateTime.now();
        customerVehicleFacade.createSelfSold(customerVehicleId, current.tenantId(),
                current.currentStoreId(), order.getVin(), order.getCustomerId(),
                unit.getVehicleSkuId(), sku.brandName(), sku.skuName(), order.getId(),
                deliveredAt);
        long deliveryRecordId = IdWorker.getId();
        deliveryMapper.insertDelivery(deliveryRecordId, current.tenantId(), current.currentStoreId(),
                order.getId(), unit.getId(), order.getVin(), customerVehicleId, current.userId(),
                deliveredAt, guard.approvalInstanceId(),
                certificateHandedOver, accountingPeriod);

        List<Receivable> receivablesAfterDelivery = receivableFacade.listForOrder(
                current.tenantId(), current.currentStoreId(), order.getId());
        order.setStatus("DELIVERED");
        order.setPaidAmountCents(receivablesAfterDelivery.stream()
                .mapToLong(Receivable::getReceivedCents).sum());
        order.setDeliveredAt(deliveredAt);
        salesOrderMapper.updateById(order);
        VehicleMarginFacade.MarginView margin = vehicleMarginFacade.margin(
                unit.getId(), order.getVehicleSalePriceCents(), accountingPeriod);
        auditService.record("WRITE", "VEHICLE_DELIVERED", "SALES_ORDER", order.getId(),
                order.getOrderNo(), order.getVin(), "Vehicle delivered and customer archive created", "SUCCESS");
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("tenantId", current.tenantId());
        payload.put("storeId", current.currentStoreId());
        payload.put("orderId", order.getId());
        payload.put("deliveryRecordId", deliveryRecordId);
        payload.put("customerId", order.getCustomerId());
        payload.put("customerVehicleId", customerVehicleId);
        payload.put("vin", order.getVin());
        payload.put("vehicleSkuId", unit.getVehicleSkuId());
        payload.put("brandName", sku.brandName());
        payload.put("modelName", sku.skuName());
        payload.put("deliveredAt", deliveredAt.toString());
        try {
            outboxWriter.append(current.tenantId(), current.currentStoreId(),
                    "VehicleDeliveredEvent", "VEHICLE_DELIVERED:" + deliveryRecordId,
                    objectMapper.writeValueAsString(payload));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize VehicleDeliveredEvent", ex);
        }
        return new DeliveryResult(order, delivered, receivablesAfterDelivery,
                customerVehicleId, margin);
    }

    public ApprovalFacade.ApprovalResult requestSpecialDelivery(long orderId, List<String> exceptionTypes) {
        TenantContext.CurrentUser current = TenantContext.require();
        SalesOrder order = requireOrder(current, orderId);
        VehicleUnit unit = vehicleFacade.requireForStore(
                current.tenantId(), current.currentStoreId(), order.getVehicleUnitId());
        List<String> required = deliveryGuardFacade.requiredExceptions(order, unit);
        if (required.isEmpty()) {
            throw BizException.conflict("Order does not require special delivery approval");
        }
        if (exceptionTypes == null || exceptionTypes.isEmpty()
                || !required.containsAll(exceptionTypes)) {
            throw BizException.badRequest("Requested exception types do not match current order exceptions: " + required);
        }
        return approvalFacade.requestSpecialDelivery(current.currentStoreId(), orderId,
                order.getOrderNo(), unit.getVin(), exceptionTypes);
    }

    public void approveSpecialDelivery(long instanceId, boolean approve, String comment) {
        approvalFacade.act(instanceId, approve, comment);
    }

    public List<ApprovalFacade.ApprovalTaskView> approvalTasks(long instanceId) {
        return approvalFacade.pendingTasks(instanceId);
    }

    public void onSpecialDeliveryApproved(ApprovalCompletedEvent event) {
        if (!"SPECIAL_DELIVERY".equals(event.bizType()) || !event.approved()) {
            return;
        }
        TenantContext.CurrentUser current = TenantContext.require();
        if (event.tenantId() != current.tenantId()) {
            return;
        }
        SalesOrder order = salesOrderMapper.selectById(event.bizId());
        if (order == null || !order.getTenantId().equals(event.tenantId())
                || !order.getStoreId().equals(event.storeId())) {
            return;
        }
        if ("SIGNED".equals(order.getStatus()) || "DEPOSIT_PAID".equals(order.getStatus())
                || "FULL_PAID".equals(order.getStatus())) {
            order.setStatus("DELIVERY_APPROVED");
            salesOrderMapper.updateById(order);
        }
    }

    private SalesOrder requireOrder(TenantContext.CurrentUser current, long orderId) {
        SalesOrder order = salesOrderMapper.selectById(orderId);
        if (order == null || !order.getTenantId().equals(current.tenantId())
                || !order.getStoreId().equals(current.currentStoreId())) {
            throw BizException.notFound("Sales order is not in the current store");
        }
        return order;
    }

    public void onReceivablePaid(ReceivablePaidEvent event) {
        if (!"VEHICLE_SALES".equals(event.bizType())) {
            return;
        }
        SalesOrder order = salesOrderMapper.selectById(event.bizId());
        if (order == null || !order.getTenantId().equals(event.tenantId())
                || !order.getStoreId().equals(event.storeId())) {
            return;
        }
        if (order.getVehicleUnitId() != null) {
            vehicleFacade.clearLockExpiry(event.tenantId(), event.storeId(), order.getVehicleUnitId());
        }
        long paid = receivableFacade.listForOrder(event.tenantId(), event.storeId(), order.getId())
                .stream().mapToLong(Receivable::getReceivedCents).sum();
        order.setPaidAmountCents(paid);
        if ("SIGNED".equals(order.getStatus()) || "DEPOSIT_PAID".equals(order.getStatus())
                || "FULL_PAID".equals(order.getStatus())) {
            if (paid >= order.getVehicleSalePriceCents()) {
                order.setStatus("FULL_PAID");
            } else if (paid > 0 && "SIGNED".equals(order.getStatus())) {
                order.setStatus("DEPOSIT_PAID");
            }
        }
        salesOrderMapper.updateById(order);
    }
}
