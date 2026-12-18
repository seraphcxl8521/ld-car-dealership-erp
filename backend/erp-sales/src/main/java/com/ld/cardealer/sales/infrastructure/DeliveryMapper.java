package com.ld.cardealer.sales.infrastructure;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;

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

    @Insert("""
            INSERT INTO mst_customer_vehicle
            (id, tenant_id, vin, customer_id, vehicle_sku_id, brand_name, model_name,
             source_type, sold_store_id, sold_order_id, delivered_at, created_at)
            VALUES (#{id}, #{tenantId}, #{vin}, #{customerId}, #{vehicleSkuId}, #{brandName},
                    #{modelName}, #{sourceType}, #{storeId}, #{orderId}, #{deliveredAt},
                    #{deliveredAt})
            """)
    int insertCustomerVehicle(long id, long tenantId, String vin, long customerId,
                              long vehicleSkuId, String brandName, String modelName,
                              String sourceType, long storeId, long orderId,
                              java.time.LocalDateTime deliveredAt);
}
