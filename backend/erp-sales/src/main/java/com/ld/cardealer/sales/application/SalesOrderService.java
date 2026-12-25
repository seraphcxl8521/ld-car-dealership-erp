package com.ld.cardealer.sales.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.DocumentTimeQuery;
import com.ld.cardealer.common.Money;
import com.ld.cardealer.finance.api.ReceivableFacade;
import com.ld.cardealer.finance.api.ReceivablePaidEvent;
import com.ld.cardealer.finance.api.RefundApprovedEvent;
import com.ld.cardealer.finance.api.RefundFacade;
import com.ld.cardealer.finance.api.VehicleMarginFacade;
import com.ld.cardealer.finance.domain.Receivable;
import com.ld.cardealer.approval.api.ApprovalFacade;
import com.ld.cardealer.approval.api.ApprovalCompletedEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.crm.api.CrmLeadFacade;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.audit.AuditFieldDiff;
import com.ld.cardealer.infra.event.AnalyticsRecalcRequestedEvent;
import com.ld.cardealer.infra.event.VehicleLockExpiredEvent;
import com.ld.cardealer.infra.integration.ContractFacade;
import com.ld.cardealer.infra.outbox.OutboxWriter;
import com.ld.cardealer.infra.period.PeriodGuard;
import com.ld.cardealer.infra.security.DistributedLock;
import com.ld.cardealer.infra.security.LockKeys;
import com.ld.cardealer.infra.security.LockSupport;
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
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class SalesOrderService {

    public static final java.util.Map<String, DocumentTimeQuery.Field> TIME_FIELDS = java.util.Map.of(
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME),
            "signedAt", new DocumentTimeQuery.Field("signedAt", "signed_at", DocumentTimeQuery.Kind.DATETIME),
            "deliveredAt", new DocumentTimeQuery.Field("deliveredAt", "delivered_at", DocumentTimeQuery.Kind.DATETIME),
            "expectedDeliveryDate", new DocumentTimeQuery.Field("expectedDeliveryDate",
                    "expected_delivery_date", DocumentTimeQuery.Kind.DATE));
    public static final java.util.Map<String, DocumentTimeQuery.Field> DELIVERY_TIME_FIELDS = java.util.Map.of(
            "deliveredAt", new DocumentTimeQuery.Field("deliveredAt", "delivered_at", DocumentTimeQuery.Kind.DATETIME),
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME));

    public record CreateOrderRequest(long customerId, long vehicleId, long salePriceCents,
                                     String paymentMethod, Long financeApprovalFileId, Long leadId,
                                     Long downPaymentCents, String orderMode, Boolean draft,
                                     Long vehicleSkuId, LocalDate expectedDeliveryDate) {
        public CreateOrderRequest(long customerId, long vehicleId, long salePriceCents,
                                  String paymentMethod, Long financeApprovalFileId, Long leadId,
                                  Long downPaymentCents) {
            this(customerId, vehicleId, salePriceCents, paymentMethod, financeApprovalFileId,
                    leadId, downPaymentCents, null, null, null, null);
        }
    }

    public record CancelRequest(long penaltyCents, String reason) {
    }

    public record PriceChangeRequest(long newSalePriceCents, String reason) {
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
    private final DistributedLock distributedLock;
    private final RefundFacade refundFacade;
    private final org.springframework.context.ApplicationEventPublisher eventPublisher;

    public SalesOrderService(SalesOrderMapper salesOrderMapper, SalesOrderItemMapper salesOrderItemMapper,
                             CustomerFacade customerFacade, CustomerVehicleFacade customerVehicleFacade,
                             VehicleFacade vehicleFacade,
                             ReceivableFacade receivableFacade, DeliveryMapper deliveryMapper,
                             AuditService auditService, VehicleCatalogFacade vehicleCatalogFacade,
                             DeliveryGuardFacade deliveryGuardFacade, ApprovalFacade approvalFacade,
                             VehicleMarginFacade vehicleMarginFacade, ContractFacade contractFacade,
                             CrmLeadFacade crmLeadFacade, OutboxWriter outboxWriter,
                             ObjectMapper objectMapper,
                             @Value("${demo.lock-minutes:1440}") int lockMinutes,
                             DistributedLock distributedLock,
                             RefundFacade refundFacade,
                             org.springframework.context.ApplicationEventPublisher eventPublisher) {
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
        this.distributedLock = distributedLock;
        this.refundFacade = refundFacade;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public SalesOrder create(CreateOrderRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "SALES_CONSULTANT", "SALES_MANAGER")) {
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
        String orderMode = request.orderMode() == null || request.orderMode().isBlank()
                ? "SPOT" : request.orderMode().trim().toUpperCase();
        if (!"SPOT".equals(orderMode) && !"PRE_ORDER".equals(orderMode)) {
            throw BizException.badRequest("orderMode must be SPOT or PRE_ORDER");
        }
        boolean draft = Boolean.TRUE.equals(request.draft());
        VehicleUnit unit = null;
        long vehicleSkuId;
        if ("PRE_ORDER".equals(orderMode)) {
            if (request.vehicleSkuId() == null || request.vehicleSkuId() <= 0) {
                throw BizException.badRequest("vehicleSkuId is required for PRE_ORDER");
            }
            vehicleCatalogFacade.requireAuthorizedSku(
                    current.tenantId(), current.currentStoreId(), request.vehicleSkuId());
            vehicleSkuId = request.vehicleSkuId();
        } else {
            if (request.vehicleId() <= 0) {
                throw BizException.badRequest("vehicleId is required for SPOT");
            }
            unit = vehicleFacade.requireForStore(
                    current.tenantId(), current.currentStoreId(), request.vehicleId());
            vehicleCatalogFacade.requireAuthorizedSku(
                    current.tenantId(), current.currentStoreId(), unit.getVehicleSkuId());
            DistributedLock.LockHandle lockHandle = distributedLock.tryAcquire(
                    LockKeys.vehicle(current.tenantId(), unit.getVin()), Duration.ofSeconds(15));
            if (lockHandle == null) {
                throw BizException.conflict("Vehicle is busy; please retry");
            }
            LockSupport.releaseAfterTransaction(lockHandle);
            unit = vehicleFacade.requireForStore(
                    current.tenantId(), current.currentStoreId(), request.vehicleId());
            if (!"IN_STOCK".equals(unit.getStatus())) {
                throw BizException.conflict("Vehicle is not available for sale");
            }
            vehicleSkuId = unit.getVehicleSkuId();
        }

        SalesOrder order = new SalesOrder();
        order.setId(IdWorker.getId());
        order.setStoreId(current.currentStoreId());
        order.setOrderNo("SO-" + IdWorker.getId());
        order.setCustomerId(customer.getId());
        order.setSalesConsultantId(current.userId());
        order.setVehicleUnitId(unit == null ? null : unit.getId());
        order.setVin(unit == null ? null : unit.getVin());
        order.setVehicleSkuId(vehicleSkuId);
        order.setVehicleSalePriceCents(request.salePriceCents());
        order.setPaidAmountCents(0L);
        order.setStatus(draft ? "DRAFT" : "SIGNED");
        order.setExpectedDeliveryDate(request.expectedDeliveryDate());
        String paymentMethod = request.paymentMethod() == null ? "FULL" : request.paymentMethod();
        if (!"FULL".equals(paymentMethod) && !"FINANCE".equals(paymentMethod)) {
            throw BizException.badRequest("paymentMethod must be FULL or FINANCE");
        }
        order.setOrderMode(orderMode);
        order.setPaymentMethod(paymentMethod);
        order.setFinanceApprovalFileId(request.financeApprovalFileId());
        if (attribution != null) {
            order.setLeadId(attribution.leadId());
            order.setSourceChannelId(attribution.channelId());
            order.setSourceCampaignId(attribution.campaignId());
            order.setReferrerCustomerId(attribution.referrerCustomerId());
        }
        order.setCreatedAt(LocalDateTime.now());
        if (!draft) {
            order.setSignedAt(LocalDateTime.now());
        }
        salesOrderMapper.insert(order);
        if (attribution != null) {
            crmLeadFacade.markConverted(attribution.leadId(), order.getId());
        }

        if (unit != null) {
            vehicleFacade.lock(current.tenantId(), current.currentStoreId(), unit.getId(),
                    order.getId(), LocalDateTime.now().plusMinutes(lockMinutes));
        }
        if (draft) {
            contractFacade.createDemoContract(current.currentStoreId(), "VEHICLE_SALES",
                    order.getId(), "MAIN", order.getOrderNo());
        } else {
            contractFacade.createSignedDemoContract(current.tenantId(), current.currentStoreId(),
                    order.getId(), order.getOrderNo(), unit == null ? "" : unit.getVin());
        }

        SalesOrderItem item = new SalesOrderItem();
        item.setId(IdWorker.getId());
        item.setStoreId(current.currentStoreId());
        item.setOrderId(order.getId());
        item.setItemType("VEHICLE");
        item.setItemName(unit == null ? "期货车型 SKU-" + vehicleSkuId : unit.getVin());
        item.setAmountCents(request.salePriceCents());
        item.setGift(false);
        salesOrderItemMapper.insert(item);

        if ("FINANCE".equals(paymentMethod)) {
            long downPayment = request.downPaymentCents() == null
                    ? request.salePriceCents() / 3 : request.downPaymentCents();
            if (downPayment <= 0 || downPayment >= request.salePriceCents()) {
                throw BizException.badRequest("downPaymentCents must be greater than 0 and less than salePriceCents");
            }
            long loan = request.salePriceCents() - downPayment;
            receivableFacade.createForFinanceOrder(current.tenantId(), current.currentStoreId(),
                    order.getId(), request.salePriceCents(), downPayment, loan, customer.getCustomerName());
        } else {
            receivableFacade.createForOrder(current.tenantId(), current.currentStoreId(),
                    order.getId(), request.salePriceCents(), customer.getCustomerName(), "BALANCE");
        }
        auditService.record("WRITE", "SALES_ORDER_CREATED", "SALES_ORDER", order.getId(),
                order.getOrderNo(), order.getVin(), "Vehicle locked by a sales order", "SUCCESS");
        eventPublisher.publishEvent(new AnalyticsRecalcRequestedEvent(
                current.tenantId(), current.currentStoreId(), YearMonth.now().toString(), unit == null ? null : unit.getId()));
        return order;
    }

    public List<SalesOrder> listCurrentStore() {
        return listCurrentStore(null, null, null);
    }

    public List<SalesOrder> listCurrentStore(String timeField, String startDate, String endDate) {
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve(timeField, startDate, endDate, TIME_FIELDS);
        LambdaQueryWrapper<SalesOrder> query = new LambdaQueryWrapper<SalesOrder>()
                .eq(SalesOrder::getStoreId, TenantContext.storeId());
        DocumentTimeQuery.Range range = resolved.range();
        if (range.hasBound()) {
            switch (resolved.timeField()) {
                case "signedAt" -> query.ge(SalesOrder::getSignedAt, range.startInclusive())
                        .lt(SalesOrder::getSignedAt, range.endExclusive());
                case "deliveredAt" -> query.ge(SalesOrder::getDeliveredAt, range.startInclusive())
                        .lt(SalesOrder::getDeliveredAt, range.endExclusive());
                case "expectedDeliveryDate" -> query.ge(SalesOrder::getExpectedDeliveryDate, range.dateStart())
                        .le(SalesOrder::getExpectedDeliveryDate, range.dateEnd());
                default -> query.ge(SalesOrder::getCreatedAt, range.startInclusive())
                        .lt(SalesOrder::getCreatedAt, range.endExclusive());
            }
        }
        return salesOrderMapper.selectList(query.orderByDesc(SalesOrder::getId));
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

    public List<Map<String, Object>> listDeliveries(String timeField, String startDate, String endDate) {
        TenantContext.CurrentUser current = TenantContext.require();
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve(timeField, startDate, endDate, DELIVERY_TIME_FIELDS, "deliveredAt");
        List<Map<String, Object>> rows =
                deliveryMapper.listByStore(current.tenantId(), current.currentStoreId());
        if (!resolved.range().hasBound()) {
            return rows;
        }
        DocumentTimeQuery.Range range = resolved.range();
        return rows.stream().filter(row -> {
            Object raw = row.get(resolved.field().column());
            LocalDateTime value = raw instanceof LocalDateTime dt ? dt
                    : raw instanceof java.sql.Timestamp ts ? ts.toLocalDateTime() : null;
            return value != null && !value.isBefore(range.startInclusive())
                    && value.isBefore(range.endExclusive());
        }).toList();
    }

    public List<ContractFacade.ContractView> listContracts(long orderId) {
        return listContracts(orderId, null, null, null);
    }

    public List<ContractFacade.ContractView> listContracts(long orderId,
                                                           String timeField, String startDate,
                                                           String endDate) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireOrder(current, orderId);
        return contractFacade.listForBiz(current.currentStoreId(), "VEHICLE_SALES", orderId,
                timeField, startDate, endDate);
    }

    @Transactional
    public SalesOrder sign(long orderId) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "SALES_MANAGER", "SALES_CONSULTANT")) {
            throw BizException.forbidden("Current role cannot sign a sales order");
        }
        SalesOrder order = requireOrder(current, orderId);
        if (!"DRAFT".equals(order.getStatus())) {
            throw BizException.conflict("Only DRAFT sales order can be signed");
        }
        contractFacade.signLatestDemoContract(current.currentStoreId(), "VEHICLE_SALES",
                orderId, "MAIN");
        order.setStatus("SIGNED");
        order.setSignedAt(LocalDateTime.now());
        salesOrderMapper.updateById(order);
        auditService.record("WRITE", "SALES_ORDER_SIGNED", "SALES_ORDER", orderId,
                order.getOrderNo(), order.getVin(), "Sales order signed", "SUCCESS");
        return order;
    }

    @Transactional
    public ContractFacade.ContractView voidContract(long orderId, String contractType) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "SALES_MANAGER", "SALES_CONSULTANT")) {
            throw BizException.forbidden("Current role cannot void a sales contract");
        }
        SalesOrder order = requireOrder(current, orderId);
        ContractFacade.ContractView contract = contractFacade.voidLatestDemoContract(
                current.currentStoreId(), "VEHICLE_SALES", orderId,
                contractType == null || contractType.isBlank() ? "MAIN" : contractType);
        auditService.record("WRITE", "SALES_CONTRACT_VOIDED", "SALES_ORDER", orderId,
                order.getOrderNo(), order.getVin(), "Contract voided: " + contract.contractNo(), "SUCCESS");
        return contract;
    }

    @Transactional
    public SalesOrder updatePrice(long orderId, PriceChangeRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "STORE_GM", "SALES_MANAGER")) {
            throw BizException.forbidden("Current role cannot change sales order price");
        }
        if (request == null) {
            throw BizException.badRequest("newSalePriceCents and reason are required");
        }
        Money.requirePositive(request.newSalePriceCents(), "newSalePriceCents");
        if (request.reason() == null || request.reason().isBlank()) {
            throw BizException.badRequest("reason is required for price change");
        }
        SalesOrder order = requireOrder(current, orderId);
        if (List.of("DELIVERED", "CANCELLED", "REFUNDING").contains(order.getStatus())
                || order.getDeliveredAt() != null) {
            throw BizException.conflict("Sales order cannot change price in " + order.getStatus());
        }
        long beforePrice = order.getVehicleSalePriceCents() == null ? 0L
                : order.getVehicleSalePriceCents();
        if (beforePrice == request.newSalePriceCents()) {
            throw BizException.conflict("New sale price must differ from the current price");
        }
        List<Receivable> receivables = receivableFacade.listForOrder(
                current.tenantId(), current.currentStoreId(), orderId);
        long received = receivables.stream().mapToLong(Receivable::getReceivedCents).sum();
        if (received > request.newSalePriceCents()) {
            throw BizException.conflict("Received amount exceeds the new sale price");
        }
        boolean fullySettled = !receivables.isEmpty() && receivables.stream()
                .allMatch(receivable -> "PAID".equals(receivable.getStatus()));
        if (fullySettled && received >= beforePrice) {
            throw BizException.conflict("Sales order receivable is already settled");
        }
        order.setVehicleSalePriceCents(request.newSalePriceCents());
        salesOrderMapper.updateById(order);
        for (SalesOrderItem item : salesOrderItemMapper.selectList(
                new LambdaQueryWrapper<SalesOrderItem>().eq(SalesOrderItem::getOrderId, orderId))) {
            if ("VEHICLE".equals(item.getItemType())) {
                item.setAmountCents(request.newSalePriceCents());
                salesOrderItemMapper.updateById(item);
            }
        }
        receivableFacade.syncOrderTotal(current.tenantId(), current.currentStoreId(), orderId,
                request.newSalePriceCents());
        long paidAfter = receivableFacade.listForOrder(current.tenantId(), current.currentStoreId(), orderId)
                .stream().mapToLong(Receivable::getReceivedCents).sum();
        order.setPaidAmountCents(paidAfter);
        if ("FULL_PAID".equals(order.getStatus()) && paidAfter < request.newSalePriceCents()) {
            order.setStatus(paidAfter > 0 ? "DEPOSIT_PAID" : "SIGNED");
            if (paidAfter > 0) {
                order.setDepositPaidAt(LocalDateTime.now());
            }
            order.setFullPaidAt(null);
        } else if ("FULL_PAID".equals(order.getStatus()) && paidAfter == request.newSalePriceCents()) {
            order.setStatus("FULL_PAID");
        }
        salesOrderMapper.updateById(order);
        auditService.record("WRITE", "SALES_ORDER_UPDATE_PRICE", "SALES_ORDER", orderId,
                order.getOrderNo(), order.getVin(),
                "Sale price changed from " + Money.yuan(beforePrice) + " to "
                        + Money.yuan(request.newSalePriceCents()) + "; reason=" + request.reason().trim(),
                "SUCCESS", "HIGH",
                List.of(AuditFieldDiff.of("vehicleSalePriceCents", "整车成交价（分）",
                                beforePrice, request.newSalePriceCents()),
                        AuditFieldDiff.of("reason", "改价原因", null, request.reason().trim())));
        return order;
    }

    @Transactional
    public SalesOrder allocateVehicle(long orderId, long vehicleId) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "SALES_MANAGER", "SALES_CONSULTANT", "WAREHOUSE_KEEPER")) {
            throw BizException.forbidden("Current role cannot allocate a vehicle");
        }
        SalesOrder order = requireOrder(current, orderId);
        if (!"PRE_ORDER".equals(order.getOrderMode())) {
            throw BizException.conflict("Only PRE_ORDER sales order can allocate a vehicle");
        }
        if (order.getVehicleUnitId() != null) {
            throw BizException.conflict("Sales order already has a vehicle assigned");
        }
        if (!List.of("DRAFT", "SIGNED", "DEPOSIT_PAID", "FULL_PAID").contains(order.getStatus())) {
            throw BizException.conflict("Sales order cannot allocate a vehicle in " + order.getStatus());
        }
        VehicleUnit unit = vehicleFacade.requireForStore(
                current.tenantId(), current.currentStoreId(), vehicleId);
        vehicleCatalogFacade.requireAuthorizedSku(
                current.tenantId(), current.currentStoreId(), unit.getVehicleSkuId());
        if (!"IN_STOCK".equals(unit.getStatus())) {
            throw BizException.conflict("Vehicle is not available for allocation");
        }
        DistributedLock.LockHandle lockHandle = distributedLock.tryAcquire(
                LockKeys.vehicle(current.tenantId(), unit.getVin()), Duration.ofSeconds(15));
        if (lockHandle == null) {
            throw BizException.conflict("Vehicle is busy; please retry");
        }
        LockSupport.releaseAfterTransaction(lockHandle);
        vehicleFacade.lock(current.tenantId(), current.currentStoreId(), unit.getId(),
                order.getId(), order.getPaidAmountCents() != null && order.getPaidAmountCents() > 0
                        ? null : LocalDateTime.now().plusMinutes(lockMinutes));
        order.setVehicleUnitId(unit.getId());
        order.setVin(unit.getVin());
        salesOrderMapper.updateById(order);
        auditService.record("WRITE", "SALES_ORDER_VEHICLE_ALLOCATED", "SALES_ORDER", orderId,
                order.getOrderNo(), unit.getVin(), "Vehicle allocated to pre-order", "SUCCESS");
        return order;
    }

    @Transactional
    public ApprovalFacade.ApprovalResult requestCancel(long orderId, CancelRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "SALES_MANAGER", "SALES_CONSULTANT", "STORE_GM")) {
            throw BizException.forbidden("Current role cannot request cancellation");
        }
        SalesOrder order = requireOrder(current, orderId);
        if (List.of("DELIVERED", "CANCELLED", "REFUNDING").contains(order.getStatus())) {
            throw BizException.conflict("Sales order cannot be cancelled from " + order.getStatus());
        }
        long penalty = request == null || request.penaltyCents() < 0 ? 0L : request.penaltyCents();
        long paid = order.getPaidAmountCents() == null ? 0L : order.getPaidAmountCents();
        if (penalty > paid) {
            throw BizException.badRequest("penaltyCents cannot exceed paid amount");
        }
        String reason = request == null || request.reason() == null || request.reason().isBlank()
                ? "Customer cancellation" : request.reason().trim();
        ApprovalFacade.ApprovalResult approval = approvalFacade.request(
                new ApprovalFacade.ApprovalRequest(
                        "SALES_REFUND", orderId, order.getOrderNo(),
                        "新车退订 " + order.getOrderNo(),
                        "{\"order_id\":" + orderId + ",\"penalty_cents\":" + penalty
                                + ",\"refund_cents\":" + (paid - penalty)
                                + ",\"reason\":\"" + reason.replace("\"", "\\\"") + "\"}",
                        Map.of("amount_cents", paid),
                        "REJECT_PENDING", current.currentStoreId()));
        order.setStatus("REFUNDING");
        salesOrderMapper.updateById(order);
        auditService.record("WRITE", "SALES_CANCEL_REQUESTED", "SALES_ORDER", orderId,
                order.getOrderNo(), order.getVin(),
                "Cancellation requested; penalty " + penalty + "; " + reason, "SUCCESS");
        refundFacade.createPendingSalesRefund(current.tenantId(), current.currentStoreId(),
                orderId, paid - penalty, penalty, reason,
                approval.instanceId());
        return approval;
    }

    public void onRefundDisbursed(RefundApprovedEvent event) {
        if (!"VEHICLE_SALES".equals(event.bizType())) {
            return;
        }
        SalesOrder order = salesOrderMapper.selectById(event.bizId());
        if (order == null || !order.getTenantId().equals(event.tenantId())
                || !order.getStoreId().equals(event.storeId())) {
            return;
        }
        if (!"REFUNDING".equals(order.getStatus())) {
            return;
        }
        if (order.getVehicleUnitId() != null) {
            vehicleFacade.unlock(order.getTenantId(), order.getStoreId(), order.getVehicleUnitId());
        }
        order.setStatus("CANCELLED");
        order.setCancelledAt(LocalDateTime.now());
        salesOrderMapper.updateById(order);
        auditService.record("WRITE", "SALES_ORDER_CANCELLED_AFTER_REFUND", "SALES_ORDER",
                order.getId(), order.getOrderNo(), order.getVin(),
                "Refund disbursed; VAT/vehicle lock released and order cancelled", "SUCCESS");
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
        DistributedLock.LockHandle lockHandle = distributedLock.tryAcquire(
                LockKeys.vehicle(current.tenantId(), unit.getVin()), Duration.ofSeconds(15));
        if (lockHandle == null) {
            throw BizException.conflict("Vehicle is busy; please retry delivery");
        }
        LockSupport.releaseAfterTransaction(lockHandle);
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
        eventPublisher.publishEvent(new AnalyticsRecalcRequestedEvent(
                current.tenantId(), current.currentStoreId(), accountingPeriod, unit.getId()));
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
            order.setDeliveryApprovedAt(LocalDateTime.now());
            salesOrderMapper.updateById(order);
        }
    }

    @org.springframework.context.event.EventListener
    public void onCertificateHandedOver(com.ld.cardealer.infra.event.CertificateHandedOverEvent event) {
        deliveryMapper.markCertificateHandedOver(event.tenantId(), event.vehicleUnitId());
    }

    @org.springframework.context.event.EventListener
    public void onVehicleLockExpired(VehicleLockExpiredEvent event) {
        TenantContext.CurrentUser previous = TenantContext.peek();
        if (previous == null) {
            TenantContext.set(new TenantContext.CurrentUser(
                    event.tenantId(), 0L, "SYSTEM", event.storeId(),
                    List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
        }
        try {
            unlinkExpiredVehicleLock(event);
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }

    private void unlinkExpiredVehicleLock(VehicleLockExpiredEvent event) {
        if (event.salesOrderId() == null) {
            return;
        }
        Map<String, Object> row = salesOrderMapper.findOrderForLockExpiry(
                event.tenantId(), event.salesOrderId(), event.storeId());
        if (row == null) {
            return;
        }
        String status = String.valueOf(row.get("status"));
        if (!List.of("DRAFT", "SIGNED", "DEPOSIT_PAID").contains(status)) {
            return;
        }
        Long vehicleUnitId = row.get("vehicle_unit_id") == null ? null
                : ((Number) row.get("vehicle_unit_id")).longValue();
        if (vehicleUnitId != null && !vehicleUnitId.equals(event.vehicleUnitId())) {
            return;
        }
        long paid = row.get("paid_amount_cents") == null ? 0L
                : ((Number) row.get("paid_amount_cents")).longValue();
        List<Receivable> receivables = receivableFacade.listForOrder(
                event.tenantId(), event.storeId(), event.salesOrderId());
        boolean allSettled = !receivables.isEmpty() && receivables.stream().allMatch(receivable ->
                List.of("PAID", "CLOSED", "REFUNDED").contains(receivable.getStatus())
                        || receivable.getReceivedCents() > 0);
        if (paid > 0 || allSettled) {
            return;
        }
        salesOrderMapper.unlinkVehicle(event.tenantId(), event.salesOrderId(),
                event.storeId(), LocalDateTime.now());
        auditService.record("WRITE", "SALES_ORDER_VEHICLE_UNLINKED", "SALES_ORDER", event.salesOrderId(),
                null, event.vin(),
                "Vehicle lock expired and VIN was cleared from the sales order", "SUCCESS");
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
                order.setFullPaidAt(LocalDateTime.now());
                if (order.getDepositPaidAt() == null) {
                    order.setDepositPaidAt(LocalDateTime.now());
                }
            } else if (paid > 0 && "SIGNED".equals(order.getStatus())) {
                order.setStatus("DEPOSIT_PAID");
                order.setDepositPaidAt(LocalDateTime.now());
            } else if (paid > 0 && order.getDepositPaidAt() == null) {
                order.setDepositPaidAt(LocalDateTime.now());
            }
        }
        salesOrderMapper.updateById(order);
    }
}
