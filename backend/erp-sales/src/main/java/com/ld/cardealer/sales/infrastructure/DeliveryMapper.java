package com.ld.cardealer.sales.infrastructure;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

@Mapper
public interface DeliveryMapper {

    @Insert("""
            INSERT INTO sal_delivery_record
            (id, tenant_id, store_id, order_id, vehicle_unit_id, vin, customer_vehicle_id,
             delivered_by, delivered_at, delivery_approval_id, certificate_handed_over,
             accounting_period)
            VALUES (#{id}, #{tenantId}, #{storeId}, #{orderId}, #{vehicleUnitId}, #{vin},
                    #{customerVehicleId}, #{deliveredBy}, #{deliveredAt}, #{deliveryApprovalId},
                    #{certificateHandedOver}, #{accountingPeriod})
            """)
    int insertDelivery(long id, long tenantId, long storeId, long orderId, long vehicleUnitId,
                       String vin, long customerVehicleId, long deliveredBy,
                       java.time.LocalDateTime deliveredAt, Long deliveryApprovalId,
                       boolean certificateHandedOver, String accountingPeriod);

    @Update("""
            UPDATE sal_delivery_record
            SET certificate_handed_over = TRUE
            WHERE tenant_id = #{tenantId} AND vehicle_unit_id = #{vehicleUnitId}
            """)
    int markCertificateHandedOver(long tenantId, long vehicleUnitId);

    @Select("""
            SELECT * FROM sal_delivery_record
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
            ORDER BY created_at DESC, id DESC
            """)
    List<Map<String, Object>> listByStore(@Param("tenantId") long tenantId,
                                          @Param("storeId") long storeId);
}
