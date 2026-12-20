package com.ld.cardealer.finance.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.finance.domain.VehicleCostItem;
import com.ld.cardealer.finance.infrastructure.VehicleCostItemMapper;
import com.ld.cardealer.infra.cost.VehicleCostRecorder;
import com.ld.cardealer.infra.event.AnalyticsRecalcRequestedEvent;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class VehicleMarginFacade implements VehicleCostRecorder {

    public record MarginView(long vehicleUnitId, String vin, String deliveryPeriod,
                             long revenueCents, long deliverySnapshotCostCents,
                             long dynamicCostCents, long snapshotGrossMarginCents,
                             long dynamicGrossMarginCents) {
    }

    private final VehicleCostItemMapper vehicleCostItemMapper;
    private final ApplicationEventPublisher eventPublisher;

    public VehicleMarginFacade(VehicleCostItemMapper vehicleCostItemMapper,
                               ApplicationEventPublisher eventPublisher) {
        this.vehicleCostItemMapper = vehicleCostItemMapper;
        this.eventPublisher = eventPublisher;
    }

    @Override
    public void recordCost(long storeId, long vehicleUnitId, String vin, String costType, String direction,
                           long amountCents, String accountingPeriod, String bizType, long bizId, String remark) {
        TenantContext.CurrentUser current = TenantContext.require();
        VehicleCostItem item = new VehicleCostItem();
        item.setId(com.baomidou.mybatisplus.core.toolkit.IdWorker.getId());
        item.setTenantId(current.tenantId());
        item.setStoreId(storeId);
        item.setVehicleUnitId(vehicleUnitId);
        item.setVin(vin);
        item.setCostType(costType);
        item.setDirection(direction);
        item.setAmountCents(amountCents);
        item.setBizOccurredAt(java.time.LocalDateTime.now());
        item.setAccountingPeriod(accountingPeriod);
        item.setBizType(bizType);
        item.setBizId(bizId);
        item.setRemark(remark);
        item.setCreatedAt(java.time.LocalDateTime.now());
        vehicleCostItemMapper.insert(item);
        eventPublisher.publishEvent(new AnalyticsRecalcRequestedEvent(
                current.tenantId(), storeId, accountingPeriod, vehicleUnitId));
    }

    public MarginView margin(long vehicleUnitId, long revenueCents, String deliveryPeriod) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (revenueCents < 0) {
            throw BizException.badRequest("revenueCents must not be negative");
        }
        if (deliveryPeriod == null || !deliveryPeriod.matches("\\d{4}-(0[1-9]|1[0-2])")) {
            throw BizException.badRequest("deliveryPeriod must use YYYY-MM");
        }
        Long owned = vehicleCostItemMapper.selectCount(
                new LambdaQueryWrapper<VehicleCostItem>()
                        .eq(VehicleCostItem::getTenantId, current.tenantId())
                        .eq(VehicleCostItem::getVehicleUnitId, vehicleUnitId));
        if (owned == null || owned == 0) {
            throw BizException.notFound("Vehicle cost ledger not found");
        }
        if (!current.hasAllTenantScope()) {
            List<VehicleCostItem> scoped = vehicleCostItemMapper.selectList(
                    new LambdaQueryWrapper<VehicleCostItem>()
                            .eq(VehicleCostItem::getTenantId, current.tenantId())
                            .eq(VehicleCostItem::getStoreId, current.currentStoreId())
                            .eq(VehicleCostItem::getVehicleUnitId, vehicleUnitId));
            if (scoped.isEmpty()) {
                throw BizException.notFound("Vehicle cost ledger not found in the current store");
            }
        }
        List<VehicleCostItem> items = vehicleCostItemMapper.selectList(
                new LambdaQueryWrapper<VehicleCostItem>()
                        .eq(VehicleCostItem::getTenantId, current.tenantId())
                        .eq(VehicleCostItem::getVehicleUnitId, vehicleUnitId));
        if (items.isEmpty()) {
            throw BizException.notFound("Vehicle cost ledger not found");
        }
        long snapshotCost = 0;
        long dynamicCost = 0;
        String vin = items.getFirst().getVin();
        for (VehicleCostItem item : items) {
            long cost = "DEDUCT".equals(item.getDirection())
                    ? -item.getAmountCents() : item.getAmountCents();
            dynamicCost += cost;
            if (deliveryPeriod != null && item.getAccountingPeriod() != null
                    && item.getAccountingPeriod().compareTo(deliveryPeriod) <= 0) {
                snapshotCost += cost;
            }
        }
        return new MarginView(vehicleUnitId, vin, deliveryPeriod, revenueCents, snapshotCost,
                dynamicCost, revenueCents - snapshotCost, revenueCents - dynamicCost);
    }
}
