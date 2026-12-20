package com.ld.cardealer.vehicle.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("veh_vehicle_txn")
public record VehicleTxn(
        Long id,
        Long tenantId,
        Long storeId,
        Long vehicleUnitId,
        String vin,
        String txnType,
        String fromStatus,
        String toStatus,
        String bizType,
        Long bizId,
        String remark,
        @TableField(fill = FieldFill.INSERT) LocalDateTime createdAt,
        @TableField(fill = FieldFill.INSERT_UPDATE) LocalDateTime updatedAt
) {
}
