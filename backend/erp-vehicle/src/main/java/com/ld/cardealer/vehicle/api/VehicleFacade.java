package com.ld.cardealer.vehicle.api;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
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
        if ("DAMAGED_LOCKED".equals(unit.getDamageStatus())) {
            throw BizException.conflict("Vehicle is locked because of transport damage");
        }
        int updated = vehicleMapper.lockVehicle(tenantId, vehicleId, unit.getVersion(),
                "SALES_LOCKED", "SALES_ORDER", orderId, expireAt);
        if (updated == 0) {
            throw BizException.conflict("Vehicle was changed by another session; refresh and retry");
        }
        writeTxn(tenantId, storeId, vehicleId, unit.getVin(), "LOCK", "IN_STOCK",
                "SALES_LOCKED", "SALES_ORDER", orderId, "Vehicle locked by sales order");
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
        writeTxn(tenantId, storeId, vehicleId, unit.getVin(), "UNLOCK", "SALES_LOCKED",
                "IN_STOCK", "SALES_ORDER", null, "Vehicle lock released");
        return requireForStore(tenantId, storeId, vehicleId);
    }

    public VehicleUnit deliver(long tenantId, long storeId, long vehicleId, long orderId) {
        VehicleUnit unit = requireForStore(tenantId, storeId, vehicleId);
        if (!"SALES_LOCKED".equals(unit.getStatus())) {
            throw BizException.conflict("Vehicle is not locked by a sales order");
        }
        if (!"SALES_ORDER".equals(unit.getLockedBizType())
                || !Long.valueOf(orderId).equals(unit.getLockedBizId())) {
            throw BizException.conflict("Vehicle lock does not belong to this sales order");
        }
        int updated = vehicleMapper.deliverVehicle(tenantId, vehicleId, unit.getVersion(), orderId);
        if (updated == 0) {
            throw BizException.conflict("Vehicle was changed by another session; refresh and retry");
        }
        writeTxn(tenantId, storeId, vehicleId, unit.getVin(), "DELIVER", "SALES_LOCKED",
                "DELIVERED", "SALES_ORDER", orderId, "Vehicle delivered");
        return requireForStore(tenantId, storeId, vehicleId);
    }

    public VehicleUnit lockForTransfer(long tenantId, long storeId, long vehicleId, long transferId) {
        VehicleUnit unit = requireForStore(tenantId, storeId, vehicleId);
        if (!"IN_STOCK".equals(unit.getStatus())) {
            throw BizException.conflict("Vehicle is not available for transfer");
        }
        if ("DAMAGED_LOCKED".equals(unit.getDamageStatus())) {
            throw BizException.conflict("Vehicle is locked because of transport damage");
        }
        int updated = vehicleMapper.lockVehicle(tenantId, vehicleId, unit.getVersion(),
                "TRANSFER_LOCKED", "TRANSFER", transferId, null);
        if (updated == 0) {
            throw BizException.conflict("Vehicle was changed by another session; refresh and retry");
        }
        writeTxn(tenantId, storeId, vehicleId, unit.getVin(), "TRANSFER_OUT", "IN_STOCK",
                "TRANSFER_LOCKED", "VEHICLE_TRANSFER", transferId, "Vehicle shipped for transfer");
        return requireForStore(tenantId, storeId, vehicleId);
    }

    public VehicleUnit receiveTransfer(long tenantId, long toStoreId, long vehicleId,
                                       long transferId, String vin) {
        VehicleUnit unit = vehicleMapper.selectById(vehicleId);
        if (unit == null || !unit.getTenantId().equals(tenantId)
                || !"TRANSFER_LOCKED".equals(unit.getStatus())
                || !"TRANSFER".equals(unit.getLockedBizType())
                || !Long.valueOf(transferId).equals(unit.getLockedBizId())) {
            throw BizException.conflict("Vehicle is not transfer-locked by this order");
        }
        int updated = vehicleMapper.receiveTransfer(tenantId, toStoreId, vehicleId, transferId);
        if (updated == 0) {
            throw BizException.conflict("Vehicle was changed by another session; refresh and retry");
        }
        writeTxn(tenantId, toStoreId, vehicleId, vin, "TRANSFER_IN", "TRANSFER_LOCKED",
                "IN_STOCK", "VEHICLE_TRANSFER", transferId, "Vehicle received from transfer");
        return vehicleMapper.selectById(vehicleId);
    }

    public VehicleUnit clearLockExpiry(long tenantId, long storeId, long vehicleId) {
        VehicleUnit unit = requireForStore(tenantId, storeId, vehicleId);
        if ("SALES_LOCKED".equals(unit.getStatus()) && unit.getLockExpireAt() != null) {
            unit.setLockExpireAt(null);
            vehicleMapper.updateById(unit);
        }
        return requireForStore(tenantId, storeId, vehicleId);
    }

    public void writeTxn(long tenantId, long storeId, long vehicleId, String vin, String txnType,
                         String fromStatus, String toStatus, String bizType, Long bizId, String remark) {
        vehicleMapper.insertTxn(IdWorker.getId(), tenantId, storeId, vehicleId, vin, txnType,
                fromStatus, toStatus, bizType, bizId, remark, LocalDateTime.now());
    }
}
