package com.ld.cardealer.sales.infrastructure;

import com.ld.cardealer.sales.domain.SalesOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;

@Mapper
public interface SalesDocumentQueryMapper {

    @Select("""
            <script>
            SELECT * FROM sal_order
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
            <if test="statuses != null and statuses.size() > 0">
              AND status IN
              <foreach collection="statuses" item="status" open="(" separator="," close=")">#{status}</foreach>
            </if>
            <if test="salesConsultantId != null">AND sales_consultant_id = #{salesConsultantId}</if>
            <if test="orderMode != null">AND order_mode = #{orderMode}</if>
            <if test="paymentMethod != null">AND payment_method = #{paymentMethod}</if>
            <if test="likeKeyword != null or customerIds != null">
              AND (
                <if test="likeKeyword != null">
                  order_no LIKE #{likeKeyword} OR vin LIKE #{likeKeyword}
                </if>
                <if test="likeKeyword != null and customerIds != null">OR</if>
                <if test="customerIds != null">
                  customer_id IN
                  <foreach collection="customerIds" item="id" open="(" separator="," close=")">#{id}</foreach>
                </if>
              )
            </if>
            <if test="createdStart != null">AND created_at &gt;= #{createdStart}</if>
            <if test="createdEnd != null">AND created_at &lt; #{createdEnd}</if>
            <if test="signedStart != null">AND signed_at &gt;= #{signedStart}</if>
            <if test="signedEnd != null">AND signed_at &lt; #{signedEnd}</if>
            <if test="deliveredStart != null">AND delivered_at &gt;= #{deliveredStart}</if>
            <if test="deliveredEnd != null">AND delivered_at &lt; #{deliveredEnd}</if>
            <if test="expectedDeliveryStart != null">AND expected_delivery_date &gt;= #{expectedDeliveryStart}</if>
            <if test="expectedDeliveryEnd != null">AND expected_delivery_date &lt;= #{expectedDeliveryEnd}</if>
            ORDER BY
            <choose>
              <when test="sortField == 'orderNo'">order_no</when>
              <when test="sortField == 'vin'">vin</when>
              <when test="sortField == 'vehicleSalePriceCents'">vehicle_sale_price_cents</when>
              <when test="sortField == 'paidAmountCents'">paid_amount_cents</when>
              <when test="sortField == 'status'">status</when>
              <otherwise>created_at</otherwise>
            </choose>
            <choose><when test="sortAsc">ASC</when><otherwise>DESC</otherwise></choose>,
            id <choose><when test="sortAsc">ASC</when><otherwise>DESC</otherwise></choose>
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<SalesOrder> listOrders(@Param("tenantId") long tenantId,
                                @Param("storeId") long storeId,
                                @Param("statuses") List<String> statuses,
                                @Param("salesConsultantId") Long salesConsultantId,
                                @Param("orderMode") String orderMode,
                                @Param("paymentMethod") String paymentMethod,
                                @Param("likeKeyword") String likeKeyword,
                                @Param("customerIds") Collection<Long> customerIds,
                                @Param("createdStart") LocalDateTime createdStart,
                                @Param("createdEnd") LocalDateTime createdEnd,
                                @Param("signedStart") LocalDateTime signedStart,
                                @Param("signedEnd") LocalDateTime signedEnd,
                                @Param("deliveredStart") LocalDateTime deliveredStart,
                                @Param("deliveredEnd") LocalDateTime deliveredEnd,
                                @Param("expectedDeliveryStart") LocalDate expectedDeliveryStart,
                                @Param("expectedDeliveryEnd") LocalDate expectedDeliveryEnd,
                                @Param("limit") int limit,
                                @Param("offset") long offset,
                                @Param("sortField") String sortField,
                                @Param("sortAsc") boolean sortAsc);

    @Select("""
            <script>
            SELECT COUNT(*) FROM sal_order
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
            <if test="statuses != null and statuses.size() > 0">
              AND status IN
              <foreach collection="statuses" item="status" open="(" separator="," close=")">#{status}</foreach>
            </if>
            <if test="salesConsultantId != null">AND sales_consultant_id = #{salesConsultantId}</if>
            <if test="orderMode != null">AND order_mode = #{orderMode}</if>
            <if test="paymentMethod != null">AND payment_method = #{paymentMethod}</if>
            <if test="likeKeyword != null or customerIds != null">
              AND (
                <if test="likeKeyword != null">
                  order_no LIKE #{likeKeyword} OR vin LIKE #{likeKeyword}
                </if>
                <if test="likeKeyword != null and customerIds != null">OR</if>
                <if test="customerIds != null">
                  customer_id IN
                  <foreach collection="customerIds" item="id" open="(" separator="," close=")">#{id}</foreach>
                </if>
              )
            </if>
            <if test="createdStart != null">AND created_at &gt;= #{createdStart}</if>
            <if test="createdEnd != null">AND created_at &lt; #{createdEnd}</if>
            <if test="signedStart != null">AND signed_at &gt;= #{signedStart}</if>
            <if test="signedEnd != null">AND signed_at &lt; #{signedEnd}</if>
            <if test="deliveredStart != null">AND delivered_at &gt;= #{deliveredStart}</if>
            <if test="deliveredEnd != null">AND delivered_at &lt; #{deliveredEnd}</if>
            <if test="expectedDeliveryStart != null">AND expected_delivery_date &gt;= #{expectedDeliveryStart}</if>
            <if test="expectedDeliveryEnd != null">AND expected_delivery_date &lt;= #{expectedDeliveryEnd}</if>
            </script>
            """)
    Long countOrders(@Param("tenantId") long tenantId,
                     @Param("storeId") long storeId,
                     @Param("statuses") List<String> statuses,
                     @Param("salesConsultantId") Long salesConsultantId,
                     @Param("orderMode") String orderMode,
                     @Param("paymentMethod") String paymentMethod,
                     @Param("likeKeyword") String likeKeyword,
                     @Param("customerIds") Collection<Long> customerIds,
                     @Param("createdStart") LocalDateTime createdStart,
                     @Param("createdEnd") LocalDateTime createdEnd,
                     @Param("signedStart") LocalDateTime signedStart,
                     @Param("signedEnd") LocalDateTime signedEnd,
                     @Param("deliveredStart") LocalDateTime deliveredStart,
                     @Param("deliveredEnd") LocalDateTime deliveredEnd,
                     @Param("expectedDeliveryStart") LocalDate expectedDeliveryStart,
                     @Param("expectedDeliveryEnd") LocalDate expectedDeliveryEnd);

    @Select("""
            <script>
            SELECT COALESCE(SUM(vehicle_sale_price_cents), 0) AS total_amount_cents,
                   COALESCE(SUM(paid_amount_cents), 0) AS paid_amount_cents
            FROM sal_order
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
            <if test="statuses != null and statuses.size() > 0">
              AND status IN
              <foreach collection="statuses" item="status" open="(" separator="," close=")">#{status}</foreach>
            </if>
            <if test="salesConsultantId != null">AND sales_consultant_id = #{salesConsultantId}</if>
            <if test="orderMode != null">AND order_mode = #{orderMode}</if>
            <if test="paymentMethod != null">AND payment_method = #{paymentMethod}</if>
            <if test="likeKeyword != null or customerIds != null">
              AND (
                <if test="likeKeyword != null">
                  order_no LIKE #{likeKeyword} OR vin LIKE #{likeKeyword}
                </if>
                <if test="likeKeyword != null and customerIds != null">OR</if>
                <if test="customerIds != null">
                  customer_id IN
                  <foreach collection="customerIds" item="id" open="(" separator="," close=")">#{id}</foreach>
                </if>
              )
            </if>
            <if test="createdStart != null">AND created_at &gt;= #{createdStart}</if>
            <if test="createdEnd != null">AND created_at &lt; #{createdEnd}</if>
            <if test="signedStart != null">AND signed_at &gt;= #{signedStart}</if>
            <if test="signedEnd != null">AND signed_at &lt; #{signedEnd}</if>
            <if test="deliveredStart != null">AND delivered_at &gt;= #{deliveredStart}</if>
            <if test="deliveredEnd != null">AND delivered_at &lt; #{deliveredEnd}</if>
            <if test="expectedDeliveryStart != null">AND expected_delivery_date &gt;= #{expectedDeliveryStart}</if>
            <if test="expectedDeliveryEnd != null">AND expected_delivery_date &lt;= #{expectedDeliveryEnd}</if>
            </script>
            """)
    Map<String, Object> sumOrderAmounts(@Param("tenantId") long tenantId,
                                        @Param("storeId") long storeId,
                                        @Param("statuses") List<String> statuses,
                                        @Param("salesConsultantId") Long salesConsultantId,
                                        @Param("orderMode") String orderMode,
                                        @Param("paymentMethod") String paymentMethod,
                                        @Param("likeKeyword") String likeKeyword,
                                        @Param("customerIds") Collection<Long> customerIds,
                                        @Param("createdStart") LocalDateTime createdStart,
                                        @Param("createdEnd") LocalDateTime createdEnd,
                                        @Param("signedStart") LocalDateTime signedStart,
                                        @Param("signedEnd") LocalDateTime signedEnd,
                                        @Param("deliveredStart") LocalDateTime deliveredStart,
                                        @Param("deliveredEnd") LocalDateTime deliveredEnd,
                                        @Param("expectedDeliveryStart") LocalDate expectedDeliveryStart,
                                        @Param("expectedDeliveryEnd") LocalDate expectedDeliveryEnd);

    @Select("""
            <script>
            SELECT d.id, d.tenant_id, d.store_id, d.order_id, d.vehicle_unit_id, d.vin,
                   d.customer_vehicle_id, d.delivered_by, d.delivered_at,
                   d.delivery_approval_id, d.certificate_handed_over, d.accounting_period,
                   d.created_at, d.updated_at,
                   o.order_no, o.customer_id, o.vehicle_sale_price_cents, o.paid_amount_cents
            FROM sal_delivery_record d
            LEFT JOIN sal_order o ON o.id = d.order_id AND o.tenant_id = d.tenant_id
            WHERE d.tenant_id = #{tenantId} AND d.store_id = #{storeId}
            <if test="accountingPeriod != null">AND d.accounting_period = #{accountingPeriod}</if>
            <if test="likeKeyword != null or customerIds != null">
              AND (
                <if test="likeKeyword != null">
                  o.order_no LIKE #{likeKeyword} OR d.vin LIKE #{likeKeyword}
                </if>
                <if test="likeKeyword != null and customerIds != null">OR</if>
                <if test="customerIds != null">
                  o.customer_id IN
                  <foreach collection="customerIds" item="id" open="(" separator="," close=")">#{id}</foreach>
                </if>
              )
            </if>
            <if test="deliveredStart != null">AND d.delivered_at &gt;= #{deliveredStart}</if>
            <if test="deliveredEnd != null">AND d.delivered_at &lt; #{deliveredEnd}</if>
            <if test="createdStart != null">AND d.created_at &gt;= #{createdStart}</if>
            <if test="createdEnd != null">AND d.created_at &lt; #{createdEnd}</if>
            ORDER BY
            <choose>
              <when test="sortField == 'order_no'">o.order_no</when>
              <when test="sortField == 'vin'">d.vin</when>
              <when test="sortField == 'certificate_handed_over'">d.certificate_handed_over</when>
              <when test="sortField == 'accounting_period'">d.accounting_period</when>
              <otherwise>d.delivered_at</otherwise>
            </choose>
            <choose><when test="sortAsc">ASC</when><otherwise>DESC</otherwise></choose>,
            d.id <choose><when test="sortAsc">ASC</when><otherwise>DESC</otherwise></choose>
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<Map<String, Object>> listDeliveries(@Param("tenantId") long tenantId,
                                             @Param("storeId") long storeId,
                                             @Param("accountingPeriod") String accountingPeriod,
                                             @Param("likeKeyword") String likeKeyword,
                                             @Param("customerIds") Collection<Long> customerIds,
                                             @Param("deliveredStart") LocalDateTime deliveredStart,
                                             @Param("deliveredEnd") LocalDateTime deliveredEnd,
                                             @Param("createdStart") LocalDateTime createdStart,
                                             @Param("createdEnd") LocalDateTime createdEnd,
                                             @Param("limit") int limit,
                                             @Param("offset") long offset,
                                             @Param("sortField") String sortField,
                                             @Param("sortAsc") boolean sortAsc);

    @Select("""
            <script>
            SELECT COUNT(*)
            FROM sal_delivery_record d
            LEFT JOIN sal_order o ON o.id = d.order_id AND o.tenant_id = d.tenant_id
            WHERE d.tenant_id = #{tenantId} AND d.store_id = #{storeId}
            <if test="accountingPeriod != null">AND d.accounting_period = #{accountingPeriod}</if>
            <if test="likeKeyword != null or customerIds != null">
              AND (
                <if test="likeKeyword != null">
                  o.order_no LIKE #{likeKeyword} OR d.vin LIKE #{likeKeyword}
                </if>
                <if test="likeKeyword != null and customerIds != null">OR</if>
                <if test="customerIds != null">
                  o.customer_id IN
                  <foreach collection="customerIds" item="id" open="(" separator="," close=")">#{id}</foreach>
                </if>
              )
            </if>
            <if test="deliveredStart != null">AND d.delivered_at &gt;= #{deliveredStart}</if>
            <if test="deliveredEnd != null">AND d.delivered_at &lt; #{deliveredEnd}</if>
            <if test="createdStart != null">AND d.created_at &gt;= #{createdStart}</if>
            <if test="createdEnd != null">AND d.created_at &lt; #{createdEnd}</if>
            </script>
            """)
    Long countDeliveries(@Param("tenantId") long tenantId,
                         @Param("storeId") long storeId,
                         @Param("accountingPeriod") String accountingPeriod,
                         @Param("likeKeyword") String likeKeyword,
                         @Param("customerIds") Collection<Long> customerIds,
                         @Param("deliveredStart") LocalDateTime deliveredStart,
                         @Param("deliveredEnd") LocalDateTime deliveredEnd,
                         @Param("createdStart") LocalDateTime createdStart,
                         @Param("createdEnd") LocalDateTime createdEnd);
}
