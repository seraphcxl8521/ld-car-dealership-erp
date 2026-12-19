package com.ld.cardealer.vehicle.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.cost.VehicleCostRecorder;
import com.ld.cardealer.infra.period.PeriodGuard;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.master.api.VehicleCatalogFacade;
import com.ld.cardealer.vehicle.domain.PurchaseOrder;
import com.ld.cardealer.vehicle.domain.PurchaseOrderItem;
import com.ld.cardealer.vehicle.domain.VehicleUnit;
import com.ld.cardealer.vehicle.infrastructure.PurchaseItemMapper;
import com.ld.cardealer.vehicle.infrastructure.PurchaseMapper;
import com.ld.cardealer.vehicle.infrastructure.VehicleMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

@Service
public class PurchaseService {

    public record InboundRequest(String vin, long vehicleSkuId, long purchasePriceCents) {
    }

    private final PurchaseMapper purchaseMapper;
    private final PurchaseItemMapper purchaseItemMapper;
    private final VehicleMapper vehicleMapper;
    private final AuditService auditService;
    private final VehicleCatalogFacade vehicleCatalogFacade;
    private final VehicleCostRecorder vehicleCostRecorder;

    public PurchaseService(PurchaseMapper purchaseMapper, PurchaseItemMapper purchaseItemMapper,
                           VehicleMapper vehicleMapper, AuditService auditService,
                           VehicleCatalogFacade vehicleCatalogFacade,
                           VehicleCostRecorder vehicleCostRecorder) {
        this.purchaseMapper = purchaseMapper;
        this.purchaseItemMapper = purchaseItemMapper;
        this.vehicleMapper = vehicleMapper;
        this.auditService = auditService;
        this.vehicleCatalogFacade = vehicleCatalogFacade;
        this.vehicleCostRecorder = vehicleCostRecorder;
    }

    public List<PurchaseOrder> listCurrentStore() {
        return purchaseMapper.selectList(new LambdaQueryWrapper<PurchaseOrder>()
                .eq(PurchaseOrder::getStoreId, TenantContext.storeId())
                .orderByDesc(PurchaseOrder::getId));
    }

    @Transactional
    @PeriodGuard
    public VehicleUnit inbound(InboundRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "SALES_CONSULTANT")) {
            throw BizException.forbidden("Current role cannot receive a vehicle");
        }
        if (request.vin() == null || request.vin().isBlank()) {
            throw BizException.badRequest("VIN is required");
        }
        if (request.vehicleSkuId() <= 0) {
            throw BizException.badRequest("vehicleSkuId is required");
        }
        vehicleCatalogFacade.requireAuthorizedSku(
                current.tenantId(), current.currentStoreId(), request.vehicleSkuId());
        long existing = vehicleMapper.selectCount(new LambdaQueryWrapper<VehicleUnit>()
                .eq(VehicleUnit::getVin, request.vin()));
        if (existing > 0) {
            throw BizException.conflict("VIN is already in the vehicle ledger");
        }

        String poNo = "PO-" + current.currentStoreId() + "-" + IdWorker.getId();
        PurchaseOrder order = new PurchaseOrder();
        order.setId(IdWorker.getId());
        order.setStoreId(current.currentStoreId());
        order.setPoNo(poNo);
        order.setSupplierName("Demo OEM supplier");
        order.setTotalAmountCents(request.purchasePriceCents());
        order.setStatus("COMPLETED");
        order.setCreatedAt(LocalDateTime.now());
        purchaseMapper.insert(order);

        PurchaseOrderItem item = new PurchaseOrderItem();
        item.setId(IdWorker.getId());
        item.setStoreId(current.currentStoreId());
        item.setPoId(order.getId());
        item.setVehicleSkuId(request.vehicleSkuId());
        item.setVin(request.vin());
        item.setUnitPriceCents(request.purchasePriceCents());
        item.setStatus("RECEIVED");
        purchaseItemMapper.insert(item);

        VehicleUnit unit = new VehicleUnit();
        unit.setId(IdWorker.getId());
        unit.setStoreId(current.currentStoreId());
        unit.setVin(request.vin());
        unit.setVehicleSkuId(request.vehicleSkuId());
        unit.setPurchasePriceCents(request.purchasePriceCents());
        unit.setCertStatus("IN_STORE");
        unit.setStatus("IN_STOCK");
        unit.setDamageStatus("NONE");
        unit.setPdiStatus("PENDING");
        unit.setInboundAt(LocalDateTime.now());
        unit.setVersion(0);
        vehicleMapper.insert(unit);
        vehicleMapper.insertTxn(IdWorker.getId(), current.tenantId(), current.currentStoreId(),
                unit.getId(), unit.getVin(), "INBOUND", null, "IN_STOCK",
                "VEHICLE_INBOUND", order.getId(), "Vehicle inbound", LocalDateTime.now());

        vehicleCostRecorder.recordCost(current.currentStoreId(), unit.getId(), unit.getVin(),
                "PURCHASE", "ADD", request.purchasePriceCents(), YearMonth.now().toString(),
                "VEHICLE_INBOUND", unit.getId(), "Vehicle purchase cost");
        auditService.record("WRITE", "VEHICLE_INBOUND", "VEHICLE_UNIT", unit.getId(),
                poNo, unit.getVin(), "Vehicle received into stock", "SUCCESS");
        return unit;
    }
}
