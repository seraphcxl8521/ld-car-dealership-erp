package com.ld.cardealer.vehicle.api;

import com.ld.cardealer.common.BizException;
import com.ld.cardealer.vehicle.domain.VehicleUnit;
import com.ld.cardealer.vehicle.infrastructure.VehicleMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
public class VehicleFacade {

    private final VehicleMapper vehicleMapper;

    public VehicleFacade(VehicleMapper vehicleMapper) {
        this.vehicleMapper = vehicleMapper;
    }

    public VehicleUnit requireForStore(long tenantId, long storeId, long vehicleId) {
        VehicleUnit unit = vehicleMapper.selectById(vehicleId);
        if (unit == null || !unit.getTenantId().equals(tenantId) || !unit.getStoreId().equals(storeId)) {
            throw BizException.notFound("Vehicle is not in the current store");
        }
        return unit;
    }

    public java.util.Optional<VehicleUnit> findForStore(long tenantId, long storeId, long vehicleId) {
        return java.util.Optional.ofNullable(vehicleMapper.selectById(vehicleId))
                .filter(unit -> unit.getTenantId().equals(tenantId) && unit.getStoreId().equals(storeId));
    }

    public VehicleUnit lock(long tenantId, long storeId, long vehicleId, long orderId, LocalDateTime expireAt) {
        VehicleUnit unit = requireForStore(tenantId, storeId, vehicleId);
        if (!"IN_STOCK".equals(unit.getStatus())) {
            throw BizException.conflict("Vehicle is not available for sale");
        }
        if (!"NONE".equals(unit.getDamageStatus())) {
            throw BizException.conflict("Vehicle is locked because of transport damage");
        }
        int updated = vehicleMapper.lockVehicle(tenantId, vehicleId, unit.getVersion(),
                "SALES_LOCKED", "SALES_ORDER", orderId, expireAt);
        if (updated == 0) {
            throw BizException.conflict("Vehicle was changed by another session; refresh and retry");
        }
        return requireForStore(tenantId, storeId, vehicleId);
    }

    public VehicleUnit unlock(long tenantId, long storeId, long vehicleId) {
        VehicleUnit unit = requireForStore(tenantId, storeId, vehicleId);
        if (!"SALES_LOCKED".equals(unit.getStatus())) {
            return unit;
        }
        int updated = vehicleMapper.unlockVehicle(tenantId, vehicleId, unit.getVersion());
        if (updated == 0) {
            throw BizException.conflict("Vehicle was changed by another session; refresh and retry");
        }
        return requireForStore(tenantId, storeId, vehicleId);
    }

    public VehicleUnit deliver(long tenantId, long storeId, long vehicleId) {
        VehicleUnit unit = requireForStore(tenantId, storeId, vehicleId);
        if (!"SALES_LOCKED".equals(unit.getStatus())) {
            throw BizException.conflict("Vehicle is not locked by a sales order");
        }
        int updated = vehicleMapper.deliverVehicle(tenantId, vehicleId, unit.getVersion());
        if (updated == 0) {
            throw BizException.conflict("Vehicle was changed by another session; refresh and retry");
        }
        return requireForStore(tenantId, storeId, vehicleId);
    }

    public VehicleUnit clearLockExpiry(long tenantId, long storeId, long vehicleId) {
        VehicleUnit unit = requireForStore(tenantId, storeId, vehicleId);
        if ("SALES_LOCKED".equals(unit.getStatus()) && unit.getLockExpireAt() != null) {
            unit.setLockExpireAt(null);
            vehicleMapper.updateById(unit);
        }
        return requireForStore(tenantId, storeId, vehicleId);
    }
}
