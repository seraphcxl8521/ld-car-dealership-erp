package com.ld.cardealer.sales.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ld.cardealer.sales.domain.SalesOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface SalesOrderMapper extends BaseMapper<SalesOrder> {

    @Select("""
            SELECT id, status, vehicle_unit_id, vin, paid_amount_cents
            FROM sal_order WHERE tenant_id = #{tenantId} AND id = #{id} AND store_id = #{storeId}
            """)
    Map<String, Object> findOrderForLockExpiry(@Param("tenantId") long tenantId,
                                               @Param("id") long id,
                                               @Param("storeId") long storeId);

    @Update("""
            UPDATE sal_order SET vehicle_unit_id = NULL, vin = NULL, updated_at = #{now}
            WHERE tenant_id = #{tenantId} AND id = #{id} AND store_id = #{storeId}
            """)
    int unlinkVehicle(@Param("tenantId") long tenantId,
                      @Param("id") long id,
                      @Param("storeId") long storeId,
                      @Param("now") LocalDateTime now);

    @Select("""
            SELECT COUNT(*) FROM sal_order
            WHERE tenant_id = #{tenantId} AND customer_id = #{customerId}
              AND status = 'DELIVERED' AND store_id <> #{excludeStoreId}
            """)
    Long countDeliveredDealsAtOtherStores(@Param("tenantId") long tenantId,
                                          @Param("customerId") long customerId,
                                          @Param("excludeStoreId") long excludeStoreId);

    @Select("""
            <script>
            SELECT id, store_id, source_channel_id, source_campaign_id, customer_id, delivered_at
            FROM sal_order
            WHERE tenant_id = #{tenantId} AND status = 'DELIVERED' AND store_id IN
            <foreach collection="storeIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            <if test="from != null"> AND delivered_at &gt;= #{from}</if>
            <if test="to != null"> AND delivered_at &lt; #{to}</if>
            ORDER BY id
            </script>
            """)
    List<Map<String, Object>> findDeliveredAttributions(@Param("tenantId") long tenantId,
                                                        @Param("storeIds") List<Long> storeIds,
                                                        @Param("from") LocalDateTime from,
                                                        @Param("to") LocalDateTime to);

    @Select("""
            SELECT COUNT(*)
            FROM sal_order
            WHERE tenant_id = #{tenantId} AND sales_consultant_id = #{userId}
              AND status = 'DELIVERED'
              AND delivered_at >= #{from} AND delivered_at < #{to}
            """)
    Long countDelivered(@Param("tenantId") long tenantId,
                        @Param("userId") long userId,
                        @Param("from") LocalDateTime from,
                        @Param("to") LocalDateTime to);

    @Select("""
            SELECT COALESCE(SUM(vehicle_sale_price_cents), 0)
            FROM sal_order
            WHERE tenant_id = #{tenantId} AND sales_consultant_id = #{userId}
              AND status = 'DELIVERED'
              AND delivered_at >= #{from} AND delivered_at < #{to}
            """)
    Long sumDeliveredAmount(@Param("tenantId") long tenantId,
                            @Param("userId") long userId,
                            @Param("from") LocalDateTime from,
                            @Param("to") LocalDateTime to);

    @Select("""
            SELECT COUNT(*)
            FROM sal_order
            WHERE tenant_id = #{tenantId} AND sales_consultant_id = #{userId}
              AND status = 'DELIVERED' AND payment_method = 'FINANCE'
              AND delivered_at >= #{from} AND delivered_at < #{to}
            """)
    Long countFinanceDelivered(@Param("tenantId") long tenantId,
                               @Param("userId") long userId,
                               @Param("from") LocalDateTime from,
                               @Param("to") LocalDateTime to);

    @Select("""
            SELECT COUNT(*) FROM sal_order
            WHERE tenant_id = #{tenantId} AND vehicle_sku_id = #{vehicleSkuId}
              AND status NOT IN ('DELIVERED', 'CANCELLED')
            """)
    Long countOpenByVehicleSku(@Param("tenantId") long tenantId,
                               @Param("vehicleSkuId") long vehicleSkuId);
}
