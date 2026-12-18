package com.ld.cardealer.sales.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.Money;
import com.ld.cardealer.finance.api.ReceivableFacade;
import com.ld.cardealer.finance.api.ReceivablePaidEvent;
import com.ld.cardealer.finance.domain.Receivable;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.master.api.VehicleCatalogFacade;
import com.ld.cardealer.master.domain.Customer;
import com.ld.cardealer.master.infrastructure.CustomerMapper;
import com.ld.cardealer.sales.domain.SalesOrder;
import com.ld.cardealer.sales.domain.SalesOrderItem;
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
import java.util.List;

@Service
public class SalesOrderService {

    public record CreateOrderRequest(long customerId, long vehicleId, long salePriceCents) {
    }

    public record OrderView(SalesOrder order, List<SalesOrderItem> items, List<Receivable> receivables) {
    }

    public record OrderViewWithVehicle(SalesOrder order, List<SalesOrderItem> items,
                                       List<Receivable> receivables, VehicleUnit vehicle) {
    }

    public record DeliveryResult(SalesOrder order, VehicleUnit vehicle, Receivable receivable,
                                 long customerVehicleId) {
    }

    private final SalesOrderMapper salesOrderMapper;
    private final SalesOrderItemMapper salesOrderItemMapper;
    private final CustomerMapper customerMapper;
    private final VehicleFacade vehicleFacade;
    private final ReceivableFacade receivableFacade;
    private final DeliveryMapper deliveryMapper;
    private final AuditService auditService;
    private final VehicleCatalogFacade vehicleCatalogFacade;
    private final int lockMinutes;

    public SalesOrderService(SalesOrderMapper salesOrderMapper, SalesOrderItemMapper salesOrderItemMapper,
                             CustomerMapper customerMapper, VehicleFacade vehicleFacade,
                             ReceivableFacade receivableFacade, DeliveryMapper deliveryMapper,
                             AuditService auditService, VehicleCatalogFacade vehicleCatalogFacade,
                             @Value("${demo.lock-minutes:1440}") int lockMinutes) {
        this.salesOrderMapper = salesOrderMapper;
        this.salesOrderItemMapper = salesOrderItemMapper;
        this.customerMapper = customerMapper;
        this.vehicleFacade = vehicleFacade;
        this.receivableFacade = receivableFacade;
        this.deliveryMapper = deliveryMapper;
        this.auditService = auditService;
        this.vehicleCatalogFacade = vehicleCatalogFacade;
        this.lockMinutes = lockMinutes;
    }

    @Transactional
    public SalesOrder create(CreateOrderRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "SALES_CONSULTANT")) {
            throw BizException.forbidden("Current role cannot create a sales order");
        }
        Money.requirePositive(request.salePriceCents(), "salePriceCents");
        Customer customer = customerMapper.selectById(request.customerId());
        if (customer == null) {
            throw BizException.notFound("Customer not found");
        }
        VehicleUnit unit = vehicleFacade.requireForStore(
                current.tenantId(), current.currentStoreId(), request.vehicleId());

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
        order.setCreatedAt(LocalDateTime.now());
        salesOrderMapper.insert(order);

        vehicleFacade.lock(current.tenantId(), current.currentStoreId(), unit.getId(),
                order.getId(), LocalDateTime.now().plusMinutes(lockMinutes));

        SalesOrderItem item = new SalesOrderItem();
        item.setId(IdWorker.getId());
        item.setStoreId(current.currentStoreId());
        item.setOrderId(order.getId());
        item.setItemType("VEHICLE");
        item.setItemName(unit.getVin());
        item.setAmountCents(request.salePriceCents());
        item.setGift(false);
        salesOrderItemMapper.insert(item);

        receivableFacade.createForOrder(current.tenantId(), current.currentStoreId(),
                order.getId(), request.salePriceCents(), customer.getCustomerName(), "BALANCE");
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
        VehicleUnit vehicle = vehicleFacade.findForStore(
                current.tenantId(), current.currentStoreId(), order.getVehicleUnitId()).orElse(null);
        return new OrderViewWithVehicle(order, items, receivables, vehicle);
    }

    @Transactional
    public DeliveryResult deliver(long orderId) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "STORE_FINANCE", "SALES_CONSULTANT")) {
            throw BizException.forbidden("Current role cannot deliver a vehicle");
        }
        SalesOrder order = requireOrder(current, orderId);
        if (!"SIGNED".equals(order.getStatus()) && !"DEPOSIT_PAID".equals(order.getStatus())
                && !"FULL_PAID".equals(order.getStatus())) {
            throw BizException.conflict("Order is not ready for delivery");
        }
        VehicleUnit unit = vehicleFacade.requireForStore(
                current.tenantId(), current.currentStoreId(), order.getVehicleUnitId());
        if (!"PASSED".equals(unit.getPdiStatus())) {
            throw BizException.conflict("PDI must pass before delivery");
        }
        if (!receivableFacade.isPaid(current.tenantId(), current.currentStoreId(), order.getId())) {
            throw BizException.conflict("Receivable is not fully paid");
        }

        VehicleCatalogFacade.VehicleSkuSnapshot sku =
                vehicleCatalogFacade.requireSku(current.tenantId(), unit.getVehicleSkuId());
        boolean certificateHandedOver = "IN_STORE".equals(unit.getCertStatus())
                || "REDEEMED".equals(unit.getCertStatus());
        String accountingPeriod = YearMonth.now().toString();
        VehicleUnit delivered = vehicleFacade.deliver(
                current.tenantId(), current.currentStoreId(), unit.getId());
        long customerVehicleId = IdWorker.getId();
        LocalDateTime deliveredAt = LocalDateTime.now();
        deliveryMapper.insertCustomerVehicle(customerVehicleId, current.tenantId(), order.getVin(),
                order.getCustomerId(), unit.getVehicleSkuId(), sku.brandName(), sku.skuName(),
                "SELF_SOLD", current.currentStoreId(), order.getId(), deliveredAt);
        deliveryMapper.insertDelivery(IdWorker.getId(), current.tenantId(), current.currentStoreId(),
                order.getId(), unit.getId(), order.getVin(), customerVehicleId, current.userId(),
                deliveredAt, null, certificateHandedOver, accountingPeriod);

        order.setStatus("DELIVERED");
        order.setPaidAmountCents(order.getVehicleSalePriceCents());
        order.setDeliveredAt(deliveredAt);
        salesOrderMapper.updateById(order);
        Receivable payable = receivableFacade.listForOrder(
                current.tenantId(), current.currentStoreId(), order.getId()).getFirst();
        auditService.record("WRITE", "VEHICLE_DELIVERED", "SALES_ORDER", order.getId(),
                order.getOrderNo(), order.getVin(), "Vehicle delivered and customer archive created", "SUCCESS");
        return new DeliveryResult(order, delivered, payable, customerVehicleId);
    }

    private SalesOrder requireOrder(TenantContext.CurrentUser current, long orderId) {
        SalesOrder order = salesOrderMapper.selectById(orderId);
        if (order == null || !order.getStoreId().equals(current.currentStoreId())) {
            throw BizException.notFound("Sales order is not in the current store");
        }
        return order;
    }

    public void onReceivablePaid(ReceivablePaidEvent event) {
        SalesOrder order = salesOrderMapper.selectById(event.bizId());
        if (order == null || !order.getTenantId().equals(event.tenantId())
                || !order.getStoreId().equals(event.storeId())) {
            return;
        }
        vehicleFacade.clearLockExpiry(event.tenantId(), event.storeId(), order.getVehicleUnitId());
        order.setPaidAmountCents(order.getVehicleSalePriceCents());
        order.setStatus("FULL_PAID");
        salesOrderMapper.updateById(order);
    }
}
