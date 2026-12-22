package com.ld.cardealer.vehicle.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.cardealer.vehicle.domain.VehicleUnit;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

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

    @Select("""
            SELECT id, tenant_id, store_id, vin, version, locked_biz_type, locked_biz_id
            FROM veh_vehicle_unit
            WHERE tenant_id = #{tenantId} AND status = 'SALES_LOCKED' AND lock_expire_at < #{now}
            """)
    List<Map<String, Object>> findExpiredSalesLocks(@Param("tenantId") long tenantId,
                                                    @Param("now") LocalDateTime now);

    @Update("""
            UPDATE veh_vehicle_unit
            SET status = 'IN_STOCK', locked_biz_type = NULL, locked_biz_id = NULL,
                lock_expire_at = NULL, version = version + 1
            WHERE tenant_id = #{tenantId} AND id = #{vehicleId}
              AND version = #{version} AND status = 'SALES_LOCKED'
              AND locked_biz_type = 'SALES_ORDER' AND locked_biz_id = #{orderId}
            """)
    int releaseExpiredSalesLock(@Param("tenantId") long tenantId,
                                @Param("vehicleId") long vehicleId,
                                @Param("version") int version,
                                @Param("orderId") long orderId);

    @Select("""
            SELECT * FROM veh_vehicle_unit
            WHERE tenant_id = #{tenantId} AND id = #{vehicleId} AND status = 'TRANSFER_LOCKED'
              AND locked_biz_type = 'TRANSFER' AND locked_biz_id = #{transferId}
            """)
    VehicleUnit findTransferLocked(@Param("tenantId") long tenantId,
                                   @Param("vehicleId") long vehicleId,
                                   @Param("transferId") long transferId);

    @Update("""
            UPDATE veh_vehicle_unit
            SET store_id = #{toStoreId}, status = 'IN_STOCK', locked_biz_type = NULL,
                locked_biz_id = NULL, lock_expire_at = NULL, version = version + 1
            WHERE tenant_id = #{tenantId} AND id = #{vehicleId} AND status = 'TRANSFER_LOCKED'
              AND locked_biz_type = 'TRANSFER' AND locked_biz_id = #{transferId}
            """)
    int receiveTransferUnit(@Param("tenantId") long tenantId,
                            @Param("toStoreId") long toStoreId,
                            @Param("vehicleId") long vehicleId,
                            @Param("transferId") long transferId);

    @Select("""
            SELECT COUNT(*) FROM veh_vehicle_unit
            WHERE tenant_id = #{tenantId} AND vehicle_sku_id = #{vehicleSkuId}
              AND status NOT IN ('DELIVERED', 'CANCELLED')
            """)
    Long countActiveBySku(@Param("tenantId") long tenantId,
                          @Param("vehicleSkuId") long vehicleSkuId);
}
