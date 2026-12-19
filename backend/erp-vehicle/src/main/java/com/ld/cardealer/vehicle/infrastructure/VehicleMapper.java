package com.ld.cardealer.vehicle.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.cardealer.vehicle.domain.VehicleUnit;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

@Mapper
public interface VehicleMapper extends BaseMapper<VehicleUnit> {

    @Update("""
            UPDATE veh_vehicle_unit
            SET status = #{toStatus}, locked_biz_type = #{bizType}, locked_biz_id = #{bizId},
                lock_expire_at = #{lockExpireAt}, version = version + 1
            WHERE tenant_id = #{tenantId} AND id = #{vehicleId} AND version = #{version}
            """)
    int lockVehicle(long tenantId, long vehicleId, int version, String toStatus,
                    String bizType, Long bizId, LocalDateTime lockExpireAt);

    @Update("""
            UPDATE veh_vehicle_unit
            SET status = 'IN_STOCK', locked_biz_type = NULL, locked_biz_id = NULL,
                lock_expire_at = NULL, version = version + 1
            WHERE tenant_id = #{tenantId} AND id = #{vehicleId} AND version = #{version}
              AND status = 'SALES_LOCKED'
            """)
    int unlockVehicle(long tenantId, long vehicleId, int version);

    @Update("""
            UPDATE veh_vehicle_unit
            SET store_id = #{toStoreId}, status = 'IN_STOCK', locked_biz_type = NULL,
                locked_biz_id = NULL, lock_expire_at = NULL, version = version + 1
            WHERE tenant_id = #{tenantId} AND id = #{vehicleId} AND status = 'TRANSFER_LOCKED'
              AND locked_biz_type = 'TRANSFER' AND locked_biz_id = #{transferId}
            """)
    int receiveTransfer(long tenantId, long toStoreId, long vehicleId, long transferId);

    @Update("""
            UPDATE veh_vehicle_unit
            SET status = 'DELIVERED',
                cert_status = CASE
                    WHEN cert_status IN ('IN_STORE', 'REDEEMED') THEN 'HANDED_OVER'
                    ELSE cert_status
                END,
                delivered_at = CURRENT_TIMESTAMP,
                version = version + 1
            WHERE tenant_id = #{tenantId} AND id = #{vehicleId} AND version = #{version}
              AND status = 'SALES_LOCKED' AND locked_biz_type = 'SALES_ORDER'
              AND locked_biz_id = #{orderId}
            """)
    int deliverVehicle(long tenantId, long vehicleId, int version, long orderId);

    @Insert("""
            INSERT INTO veh_vehicle_txn
            (id, tenant_id, store_id, vehicle_unit_id, vin, txn_type, from_status, to_status,
             biz_type, biz_id, remark, created_at)
            VALUES (#{id}, #{tenantId}, #{storeId}, #{vehicleUnitId}, #{vin}, #{txnType},
                    #{fromStatus}, #{toStatus}, #{bizType}, #{bizId}, #{remark}, #{createdAt})
            """)
    int insertTxn(long id, long tenantId, long storeId, long vehicleUnitId, String vin,
                  String txnType, String fromStatus, String toStatus, String bizType,
                  Long bizId, String remark, LocalDateTime createdAt);
}
