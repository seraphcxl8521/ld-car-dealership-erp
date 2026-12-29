package com.ld.cardealer.aftersales.infrastructure;

import com.ld.cardealer.aftersales.domain.AftReception;
import com.ld.cardealer.aftersales.domain.AftWorkOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;

@Mapper
public interface AftersalesDocumentQueryMapper {

    @Select("""
            <script>
            SELECT w.* FROM aft_work_order w
            WHERE w.tenant_id = #{tenantId} AND w.store_id = #{storeId}
            <if test="statuses != null and statuses.size() > 0">
              AND status IN
              <foreach collection="statuses" item="status" open="(" separator="," close=")">#{status}</foreach>
            </if>
            <if test="advisorId != null">AND service_advisor_id = #{advisorId}</if>
            <if test="orderType != null">AND repair_type = #{orderType}</if>
            <if test="likeKeyword != null or customerIds != null">
              AND (
                <if test="likeKeyword != null">
                  wo_no LIKE #{likeKeyword} OR vin LIKE #{likeKeyword} OR plate_no LIKE #{likeKeyword}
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
            <if test="settledStart != null">AND settled_at &gt;= #{settledStart}</if>
            <if test="settledEnd != null">AND settled_at &lt; #{settledEnd}</if>
            <if test="closedStart != null">AND closed_at &gt;= #{closedStart}</if>
            <if test="closedEnd != null">AND closed_at &lt; #{closedEnd}</if>
            <if test="promisedStart != null">AND w.promised_finish_at &gt;= #{promisedStart}</if>
            <if test="promisedEnd != null">AND w.promised_finish_at &lt; #{promisedEnd}</if>
            ORDER BY
            <choose>
              <when test="sortField == 'woNo'">w.wo_no</when>
              <when test="sortField == 'vin'">w.vin</when>
              <when test="sortField == 'plateNo'">w.plate_no</when>
              <when test="sortField == 'repairType'">w.repair_type</when>
              <when test="sortField == 'receivableTotalCents'">w.receivable_total_cents</when>
              <when test="sortField == 'paidTotalCents'">w.paid_total_cents</when>
              <when test="sortField == 'status'">w.status</when>
              <otherwise>w.created_at</otherwise>
            </choose>
            <choose><when test="sortAsc">ASC</when><otherwise>DESC</otherwise></choose>,
            w.id <choose><when test="sortAsc">ASC</when><otherwise>DESC</otherwise></choose>
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<AftWorkOrder> listWorkOrders(@Param("tenantId") long tenantId,
                                      @Param("storeId") long storeId,
                                      @Param("statuses") List<String> statuses,
                                      @Param("advisorId") Long advisorId,
                                      @Param("orderType") String orderType,
                                      @Param("likeKeyword") String likeKeyword,
                                      @Param("customerIds") Collection<Long> customerIds,
                                      @Param("createdStart") LocalDateTime createdStart,
                                      @Param("createdEnd") LocalDateTime createdEnd,
                                      @Param("settledStart") LocalDateTime settledStart,
                                      @Param("settledEnd") LocalDateTime settledEnd,
                                      @Param("closedStart") LocalDateTime closedStart,
                                      @Param("closedEnd") LocalDateTime closedEnd,
                                      @Param("promisedStart") LocalDateTime promisedStart,
                                      @Param("promisedEnd") LocalDateTime promisedEnd,
                                      @Param("limit") int limit,
                                      @Param("offset") long offset,
                                      @Param("sortField") String sortField,
                                      @Param("sortAsc") boolean sortAsc);

    @Select("""
            <script>
            SELECT COUNT(*) FROM aft_work_order
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
            <if test="statuses != null and statuses.size() > 0">
              AND status IN
              <foreach collection="statuses" item="status" open="(" separator="," close=")">#{status}</foreach>
            </if>
            <if test="advisorId != null">AND service_advisor_id = #{advisorId}</if>
            <if test="orderType != null">AND repair_type = #{orderType}</if>
            <if test="likeKeyword != null or customerIds != null">
              AND (
                <if test="likeKeyword != null">
                  wo_no LIKE #{likeKeyword} OR vin LIKE #{likeKeyword} OR plate_no LIKE #{likeKeyword}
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
            <if test="settledStart != null">AND settled_at &gt;= #{settledStart}</if>
            <if test="settledEnd != null">AND settled_at &lt; #{settledEnd}</if>
            <if test="closedStart != null">AND closed_at &gt;= #{closedStart}</if>
            <if test="closedEnd != null">AND closed_at &lt; #{closedEnd}</if>
            <if test="promisedStart != null">AND promised_finish_at &gt;= #{promisedStart}</if>
            <if test="promisedEnd != null">AND promised_finish_at &lt; #{promisedEnd}</if>
            </script>
            """)
    Long countWorkOrders(@Param("tenantId") long tenantId,
                         @Param("storeId") long storeId,
                         @Param("statuses") List<String> statuses,
                         @Param("advisorId") Long advisorId,
                         @Param("orderType") String orderType,
                         @Param("likeKeyword") String likeKeyword,
                         @Param("customerIds") Collection<Long> customerIds,
                         @Param("createdStart") LocalDateTime createdStart,
                         @Param("createdEnd") LocalDateTime createdEnd,
                         @Param("settledStart") LocalDateTime settledStart,
                         @Param("settledEnd") LocalDateTime settledEnd,
                         @Param("closedStart") LocalDateTime closedStart,
                         @Param("closedEnd") LocalDateTime closedEnd,
                         @Param("promisedStart") LocalDateTime promisedStart,
                         @Param("promisedEnd") LocalDateTime promisedEnd);

    @Select("""
            <script>
            SELECT COALESCE(SUM(receivable_total_cents), 0) AS receivable_total_cents,
                   COALESCE(SUM(paid_total_cents), 0) AS paid_total_cents
            FROM aft_work_order
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
            <if test="statuses != null and statuses.size() > 0">
              AND status IN
              <foreach collection="statuses" item="status" open="(" separator="," close=")">#{status}</foreach>
            </if>
            <if test="advisorId != null">AND service_advisor_id = #{advisorId}</if>
            <if test="orderType != null">AND repair_type = #{orderType}</if>
            <if test="likeKeyword != null or customerIds != null">
              AND (
                <if test="likeKeyword != null">
                  wo_no LIKE #{likeKeyword} OR vin LIKE #{likeKeyword} OR plate_no LIKE #{likeKeyword}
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
            <if test="settledStart != null">AND settled_at &gt;= #{settledStart}</if>
            <if test="settledEnd != null">AND settled_at &lt; #{settledEnd}</if>
            <if test="closedStart != null">AND closed_at &gt;= #{closedStart}</if>
            <if test="closedEnd != null">AND closed_at &lt; #{closedEnd}</if>
            <if test="promisedStart != null">AND promised_finish_at &gt;= #{promisedStart}</if>
            <if test="promisedEnd != null">AND promised_finish_at &lt; #{promisedEnd}</if>
            </script>
            """)
    Map<String, Object> summarizeWorkOrders(@Param("tenantId") long tenantId,
                                            @Param("storeId") long storeId,
                                            @Param("statuses") List<String> statuses,
                                            @Param("advisorId") Long advisorId,
                                            @Param("orderType") String orderType,
                                            @Param("likeKeyword") String likeKeyword,
                                            @Param("customerIds") Collection<Long> customerIds,
                                            @Param("createdStart") LocalDateTime createdStart,
                                            @Param("createdEnd") LocalDateTime createdEnd,
                                            @Param("settledStart") LocalDateTime settledStart,
                                            @Param("settledEnd") LocalDateTime settledEnd,
                                            @Param("closedStart") LocalDateTime closedStart,
                                            @Param("closedEnd") LocalDateTime closedEnd,
                                            @Param("promisedStart") LocalDateTime promisedStart,
                                            @Param("promisedEnd") LocalDateTime promisedEnd);

    @Select("""
            <script>
            SELECT * FROM aft_reception
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
            <if test="statuses != null and statuses.size() > 0">
              AND status IN
              <foreach collection="statuses" item="status" open="(" separator="," close=")">#{status}</foreach>
            </if>
            <if test="likeKeyword != null">
              AND (reception_no LIKE #{likeKeyword} OR vin LIKE #{likeKeyword} OR plate_no LIKE #{likeKeyword})
            </if>
            <if test="createdStart != null">AND created_at &gt;= #{createdStart}</if>
            <if test="createdEnd != null">AND created_at &lt; #{createdEnd}</if>
            <if test="arrivedStart != null">AND arrived_at &gt;= #{arrivedStart}</if>
            <if test="arrivedEnd != null">AND arrived_at &lt; #{arrivedEnd}</if>
            ORDER BY
            <choose>
              <when test="sortField == 'receptionNo'">reception_no</when>
              <when test="sortField == 'vin'">vin</when>
              <when test="sortField == 'plateNo'">plate_no</when>
              <when test="sortField == 'mileageKm'">mileage_km</when>
              <when test="sortField == 'customerComplaint'">customer_complaint</when>
              <when test="sortField == 'status'">status</when>
              <when test="sortField == 'arrivedAt'">arrived_at</when>
              <otherwise>created_at</otherwise>
            </choose>
            <choose><when test="sortAsc">ASC</when><otherwise>DESC</otherwise></choose>,
            id <choose><when test="sortAsc">ASC</when><otherwise>DESC</otherwise></choose>
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<AftReception> listReceptions(@Param("tenantId") long tenantId,
                                      @Param("storeId") long storeId,
                                      @Param("statuses") List<String> statuses,
                                      @Param("likeKeyword") String likeKeyword,
                                      @Param("createdStart") LocalDateTime createdStart,
                                      @Param("createdEnd") LocalDateTime createdEnd,
                                      @Param("arrivedStart") LocalDateTime arrivedStart,
                                      @Param("arrivedEnd") LocalDateTime arrivedEnd,
                                      @Param("limit") int limit,
                                      @Param("offset") long offset,
                                      @Param("sortField") String sortField,
                                      @Param("sortAsc") boolean sortAsc);

    @Select("""
            <script>
            SELECT COUNT(*) FROM aft_reception
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
            <if test="statuses != null and statuses.size() > 0">
              AND status IN
              <foreach collection="statuses" item="status" open="(" separator="," close=")">#{status}</foreach>
            </if>
            <if test="likeKeyword != null">
              AND (reception_no LIKE #{likeKeyword} OR vin LIKE #{likeKeyword} OR plate_no LIKE #{likeKeyword})
            </if>
            <if test="createdStart != null">AND created_at &gt;= #{createdStart}</if>
            <if test="createdEnd != null">AND created_at &lt; #{createdEnd}</if>
            <if test="arrivedStart != null">AND arrived_at &gt;= #{arrivedStart}</if>
            <if test="arrivedEnd != null">AND arrived_at &lt; #{arrivedEnd}</if>
            </script>
            """)
    Long countReceptions(@Param("tenantId") long tenantId,
                         @Param("storeId") long storeId,
                         @Param("statuses") List<String> statuses,
                         @Param("likeKeyword") String likeKeyword,
                         @Param("createdStart") LocalDateTime createdStart,
                         @Param("createdEnd") LocalDateTime createdEnd,
                         @Param("arrivedStart") LocalDateTime arrivedStart,
                         @Param("arrivedEnd") LocalDateTime arrivedEnd);

    @Select("""
            <script>
            SELECT o.*,
                   (SELECT COALESCE(SUM(i.received_qty), 0) FROM aft_part_purchase_order_item i
                    WHERE i.po_id = o.id AND i.tenant_id = o.tenant_id) AS received_qty,
                   (SELECT COALESCE(SUM(i.qty), 0) FROM aft_part_purchase_order_item i
                    WHERE i.po_id = o.id AND i.tenant_id = o.tenant_id) AS ordered_qty
            FROM aft_part_purchase_order o
            WHERE o.tenant_id = #{tenantId}
              AND (o.store_id = #{storeId} OR o.target_store_id = #{storeId})
            <if test="statuses != null and statuses.size() > 0">
              AND o.status IN
              <foreach collection="statuses" item="status" open="(" separator="," close=")">#{status}</foreach>
            </if>
            <if test="supplierId != null">AND o.supplier_id = #{supplierId}</if>
            <if test="likeKeyword != null or supplierIds != null">
              AND (
                <if test="likeKeyword != null">o.po_no LIKE #{likeKeyword}</if>
                <if test="likeKeyword != null and supplierIds != null">OR</if>
                <if test="supplierIds != null">
                  o.supplier_id IN
                  <foreach collection="supplierIds" item="id" open="(" separator="," close=")">#{id}</foreach>
                </if>
              )
            </if>
            <if test="createdStart != null">AND o.created_at &gt;= #{createdStart}</if>
            <if test="createdEnd != null">AND o.created_at &lt; #{createdEnd}</if>
            <if test="approvedStart != null">AND o.approved_at &gt;= #{approvedStart}</if>
            <if test="approvedEnd != null">AND o.approved_at &lt; #{approvedEnd}</if>
            <if test="expectedArrivalStart != null">AND o.expected_arrival_date &gt;= #{expectedArrivalStart}</if>
            <if test="expectedArrivalEnd != null">AND o.expected_arrival_date &lt;= #{expectedArrivalEnd}</if>
            <if test="completedStart != null">AND o.completed_at &gt;= #{completedStart}</if>
            <if test="completedEnd != null">AND o.completed_at &lt; #{completedEnd}</if>
            ORDER BY
            <choose>
              <when test="sortField == 'po_no'">o.po_no</when>
              <when test="sortField == 'purchase_scope'">o.purchase_scope</when>
              <when test="sortField == 'tax_included_total_cents'">o.tax_included_total_cents</when>
              <when test="sortField == 'freight_cents'">o.freight_cents</when>
              <when test="sortField == 'received_qty'">received_qty</when>
              <when test="sortField == 'settlement_owner'">o.settlement_owner</when>
              <when test="sortField == 'status'">o.status</when>
              <otherwise>o.created_at</otherwise>
            </choose>
            <choose><when test="sortAsc">ASC</when><otherwise>DESC</otherwise></choose>,
            o.id <choose><when test="sortAsc">ASC</when><otherwise>DESC</otherwise></choose>
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<Map<String, Object>> listPurchaseOrders(@Param("tenantId") long tenantId,
                                                 @Param("storeId") long storeId,
                                                 @Param("statuses") List<String> statuses,
                                                 @Param("supplierId") Long supplierId,
                                                 @Param("likeKeyword") String likeKeyword,
                                                 @Param("supplierIds") Collection<Long> supplierIds,
                                                 @Param("createdStart") LocalDateTime createdStart,
                                                 @Param("createdEnd") LocalDateTime createdEnd,
                                                 @Param("approvedStart") LocalDateTime approvedStart,
                                                 @Param("approvedEnd") LocalDateTime approvedEnd,
                                                 @Param("expectedArrivalStart") LocalDate expectedArrivalStart,
                                                 @Param("expectedArrivalEnd") LocalDate expectedArrivalEnd,
                                                 @Param("completedStart") LocalDateTime completedStart,
                                                 @Param("completedEnd") LocalDateTime completedEnd,
                                                 @Param("limit") int limit,
                                                 @Param("offset") long offset,
                                                 @Param("sortField") String sortField,
                                                 @Param("sortAsc") boolean sortAsc);

    @Select("""
            <script>
            SELECT COUNT(*)
            FROM aft_part_purchase_order o
            WHERE o.tenant_id = #{tenantId}
              AND (o.store_id = #{storeId} OR o.target_store_id = #{storeId})
            <if test="statuses != null and statuses.size() > 0">
              AND o.status IN
              <foreach collection="statuses" item="status" open="(" separator="," close=")">#{status}</foreach>
            </if>
            <if test="supplierId != null">AND o.supplier_id = #{supplierId}</if>
            <if test="likeKeyword != null or supplierIds != null">
              AND (
                <if test="likeKeyword != null">o.po_no LIKE #{likeKeyword}</if>
                <if test="likeKeyword != null and supplierIds != null">OR</if>
                <if test="supplierIds != null">
                  o.supplier_id IN
                  <foreach collection="supplierIds" item="id" open="(" separator="," close=")">#{id}</foreach>
                </if>
              )
            </if>
            <if test="createdStart != null">AND o.created_at &gt;= #{createdStart}</if>
            <if test="createdEnd != null">AND o.created_at &lt; #{createdEnd}</if>
            <if test="approvedStart != null">AND o.approved_at &gt;= #{approvedStart}</if>
            <if test="approvedEnd != null">AND o.approved_at &lt; #{approvedEnd}</if>
            <if test="expectedArrivalStart != null">AND o.expected_arrival_date &gt;= #{expectedArrivalStart}</if>
            <if test="expectedArrivalEnd != null">AND o.expected_arrival_date &lt;= #{expectedArrivalEnd}</if>
            <if test="completedStart != null">AND o.completed_at &gt;= #{completedStart}</if>
            <if test="completedEnd != null">AND o.completed_at &lt; #{completedEnd}</if>
            </script>
            """)
    Long countPurchaseOrders(@Param("tenantId") long tenantId,
                             @Param("storeId") long storeId,
                             @Param("statuses") List<String> statuses,
                             @Param("supplierId") Long supplierId,
                             @Param("likeKeyword") String likeKeyword,
                             @Param("supplierIds") Collection<Long> supplierIds,
                             @Param("createdStart") LocalDateTime createdStart,
                             @Param("createdEnd") LocalDateTime createdEnd,
                             @Param("approvedStart") LocalDateTime approvedStart,
                             @Param("approvedEnd") LocalDateTime approvedEnd,
                             @Param("expectedArrivalStart") LocalDate expectedArrivalStart,
                             @Param("expectedArrivalEnd") LocalDate expectedArrivalEnd,
                             @Param("completedStart") LocalDateTime completedStart,
                             @Param("completedEnd") LocalDateTime completedEnd);

    @Select("""
            <script>
            SELECT COALESCE(SUM(o.tax_included_total_cents), 0) AS total_amount_cents
            FROM aft_part_purchase_order o
            WHERE o.tenant_id = #{tenantId}
              AND (o.store_id = #{storeId} OR o.target_store_id = #{storeId})
            <if test="statuses != null and statuses.size() > 0">
              AND o.status IN
              <foreach collection="statuses" item="status" open="(" separator="," close=")">#{status}</foreach>
            </if>
            <if test="supplierId != null">AND o.supplier_id = #{supplierId}</if>
            <if test="likeKeyword != null or supplierIds != null">
              AND (
                <if test="likeKeyword != null">o.po_no LIKE #{likeKeyword}</if>
                <if test="likeKeyword != null and supplierIds != null">OR</if>
                <if test="supplierIds != null">
                  o.supplier_id IN
                  <foreach collection="supplierIds" item="id" open="(" separator="," close=")">#{id}</foreach>
                </if>
              )
            </if>
            <if test="createdStart != null">AND o.created_at &gt;= #{createdStart}</if>
            <if test="createdEnd != null">AND o.created_at &lt; #{createdEnd}</if>
            <if test="approvedStart != null">AND o.approved_at &gt;= #{approvedStart}</if>
            <if test="approvedEnd != null">AND o.approved_at &lt; #{approvedEnd}</if>
            <if test="expectedArrivalStart != null">AND o.expected_arrival_date &gt;= #{expectedArrivalStart}</if>
            <if test="expectedArrivalEnd != null">AND o.expected_arrival_date &lt;= #{expectedArrivalEnd}</if>
            <if test="completedStart != null">AND o.completed_at &gt;= #{completedStart}</if>
            <if test="completedEnd != null">AND o.completed_at &lt; #{completedEnd}</if>
            </script>
            """)
    Long sumPurchaseAmount(@Param("tenantId") long tenantId,
                           @Param("storeId") long storeId,
                           @Param("statuses") List<String> statuses,
                           @Param("supplierId") Long supplierId,
                           @Param("likeKeyword") String likeKeyword,
                           @Param("supplierIds") Collection<Long> supplierIds,
                           @Param("createdStart") LocalDateTime createdStart,
                           @Param("createdEnd") LocalDateTime createdEnd,
                           @Param("approvedStart") LocalDateTime approvedStart,
                           @Param("approvedEnd") LocalDateTime approvedEnd,
                           @Param("expectedArrivalStart") LocalDate expectedArrivalStart,
                           @Param("expectedArrivalEnd") LocalDate expectedArrivalEnd,
                           @Param("completedStart") LocalDateTime completedStart,
                           @Param("completedEnd") LocalDateTime completedEnd);

    @Select("""
            <script>
            SELECT * FROM aft_part_transfer_order
            WHERE tenant_id = #{tenantId} AND (from_store_id = #{storeId} OR to_store_id = #{storeId})
            <if test="statuses != null and statuses.size() > 0">
              AND status IN
              <foreach collection="statuses" item="status" open="(" separator="," close=")">#{status}</foreach>
            </if>
            <if test="direction == 'OUT'">AND from_store_id = #{storeId}</if>
            <if test="direction == 'IN'">AND to_store_id = #{storeId}</if>
            <if test="likeKeyword != null">AND transfer_no LIKE #{likeKeyword}</if>
            <if test="createdStart != null">AND created_at &gt;= #{createdStart}</if>
            <if test="createdEnd != null">AND created_at &lt; #{createdEnd}</if>
            <if test="shippedStart != null">AND shipped_at &gt;= #{shippedStart}</if>
            <if test="shippedEnd != null">AND shipped_at &lt; #{shippedEnd}</if>
            <if test="receivedStart != null">AND received_at &gt;= #{receivedStart}</if>
            <if test="receivedEnd != null">AND received_at &lt; #{receivedEnd}</if>
            ORDER BY
            <choose>
              <when test="sortField == 'transfer_no'">transfer_no</when>
              <when test="sortField == 'from_store_id'">from_store_id</when>
              <when test="sortField == 'to_store_id'">to_store_id</when>
              <when test="sortField == 'total_cost_cents'">total_cost_cents</when>
              <when test="sortField == 'status'">status</when>
              <otherwise>created_at</otherwise>
            </choose>
            <choose><when test="sortAsc">ASC</when><otherwise>DESC</otherwise></choose>,
            id <choose><when test="sortAsc">ASC</when><otherwise>DESC</otherwise></choose>
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<Map<String, Object>> listTransfers(@Param("tenantId") long tenantId,
                                            @Param("storeId") long storeId,
                                            @Param("statuses") List<String> statuses,
                                            @Param("direction") String direction,
                                            @Param("likeKeyword") String likeKeyword,
                                            @Param("createdStart") LocalDateTime createdStart,
                                            @Param("createdEnd") LocalDateTime createdEnd,
                                            @Param("shippedStart") LocalDateTime shippedStart,
                                            @Param("shippedEnd") LocalDateTime shippedEnd,
                                            @Param("receivedStart") LocalDateTime receivedStart,
                                            @Param("receivedEnd") LocalDateTime receivedEnd,
                                            @Param("limit") int limit,
                                            @Param("offset") long offset,
                                            @Param("sortField") String sortField,
                                            @Param("sortAsc") boolean sortAsc);

    @Select("""
            <script>
            SELECT COUNT(*) FROM aft_part_transfer_order
            WHERE tenant_id = #{tenantId} AND (from_store_id = #{storeId} OR to_store_id = #{storeId})
            <if test="statuses != null and statuses.size() > 0">
              AND status IN
              <foreach collection="statuses" item="status" open="(" separator="," close=")">#{status}</foreach>
            </if>
            <if test="direction == 'OUT'">AND from_store_id = #{storeId}</if>
            <if test="direction == 'IN'">AND to_store_id = #{storeId}</if>
            <if test="likeKeyword != null">AND transfer_no LIKE #{likeKeyword}</if>
            <if test="createdStart != null">AND created_at &gt;= #{createdStart}</if>
            <if test="createdEnd != null">AND created_at &lt; #{createdEnd}</if>
            <if test="shippedStart != null">AND shipped_at &gt;= #{shippedStart}</if>
            <if test="shippedEnd != null">AND shipped_at &lt; #{shippedEnd}</if>
            <if test="receivedStart != null">AND received_at &gt;= #{receivedStart}</if>
            <if test="receivedEnd != null">AND received_at &lt; #{receivedEnd}</if>
            </script>
            """)
    Long countTransfers(@Param("tenantId") long tenantId,
                        @Param("storeId") long storeId,
                        @Param("statuses") List<String> statuses,
                        @Param("direction") String direction,
                        @Param("likeKeyword") String likeKeyword,
                        @Param("createdStart") LocalDateTime createdStart,
                        @Param("createdEnd") LocalDateTime createdEnd,
                        @Param("shippedStart") LocalDateTime shippedStart,
                        @Param("shippedEnd") LocalDateTime shippedEnd,
                        @Param("receivedStart") LocalDateTime receivedStart,
                        @Param("receivedEnd") LocalDateTime receivedEnd);

    @Select("""
            <script>
            SELECT COALESCE(SUM(total_cost_cents), 0) FROM aft_part_transfer_order
            WHERE tenant_id = #{tenantId} AND (from_store_id = #{storeId} OR to_store_id = #{storeId})
            <if test="statuses != null and statuses.size() > 0">
              AND status IN
              <foreach collection="statuses" item="status" open="(" separator="," close=")">#{status}</foreach>
            </if>
            <if test="direction == 'OUT'">AND from_store_id = #{storeId}</if>
            <if test="direction == 'IN'">AND to_store_id = #{storeId}</if>
            <if test="likeKeyword != null">AND transfer_no LIKE #{likeKeyword}</if>
            <if test="createdStart != null">AND created_at &gt;= #{createdStart}</if>
            <if test="createdEnd != null">AND created_at &lt; #{createdEnd}</if>
            <if test="shippedStart != null">AND shipped_at &gt;= #{shippedStart}</if>
            <if test="shippedEnd != null">AND shipped_at &lt; #{shippedEnd}</if>
            <if test="receivedStart != null">AND received_at &gt;= #{receivedStart}</if>
            <if test="receivedEnd != null">AND received_at &lt; #{receivedEnd}</if>
            </script>
            """)
    Long sumTransferCost(@Param("tenantId") long tenantId,
                         @Param("storeId") long storeId,
                         @Param("statuses") List<String> statuses,
                         @Param("direction") String direction,
                         @Param("likeKeyword") String likeKeyword,
                         @Param("createdStart") LocalDateTime createdStart,
                         @Param("createdEnd") LocalDateTime createdEnd,
                         @Param("shippedStart") LocalDateTime shippedStart,
                         @Param("shippedEnd") LocalDateTime shippedEnd,
                         @Param("receivedStart") LocalDateTime receivedStart,
                         @Param("receivedEnd") LocalDateTime receivedEnd);

    @Select("""
            <script>
            SELECT * FROM aft_part_stocktake_order
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
            <if test="statuses != null and statuses.size() > 0">
              AND status IN
              <foreach collection="statuses" item="status" open="(" separator="," close=")">#{status}</foreach>
            </if>
            <if test="likeKeyword != null">AND stocktake_no LIKE #{likeKeyword}</if>
            <if test="createdStart != null">AND created_at &gt;= #{createdStart}</if>
            <if test="createdEnd != null">AND created_at &lt; #{createdEnd}</if>
            <if test="stocktakeDateStart != null">AND stocktake_date &gt;= #{stocktakeDateStart}</if>
            <if test="stocktakeDateEnd != null">AND stocktake_date &lt;= #{stocktakeDateEnd}</if>
            <if test="completedStart != null">AND completed_at &gt;= #{completedStart}</if>
            <if test="completedEnd != null">AND completed_at &lt; #{completedEnd}</if>
            ORDER BY
            <choose>
              <when test="sortField == 'stocktake_no'">stocktake_no</when>
              <when test="sortField == 'scope_type'">scope_type</when>
              <when test="sortField == 'warehouse_id'">warehouse_id</when>
              <when test="sortField == 'total_diff_cost_cents'">total_diff_cost_cents</when>
              <when test="sortField == 'status'">status</when>
              <otherwise>created_at</otherwise>
            </choose>
            <choose><when test="sortAsc">ASC</when><otherwise>DESC</otherwise></choose>,
            id <choose><when test="sortAsc">ASC</when><otherwise>DESC</otherwise></choose>
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<Map<String, Object>> listStocktakes(@Param("tenantId") long tenantId,
                                             @Param("storeId") long storeId,
                                             @Param("statuses") List<String> statuses,
                                             @Param("likeKeyword") String likeKeyword,
                                             @Param("createdStart") LocalDateTime createdStart,
                                             @Param("createdEnd") LocalDateTime createdEnd,
                                             @Param("stocktakeDateStart") LocalDate stocktakeDateStart,
                                             @Param("stocktakeDateEnd") LocalDate stocktakeDateEnd,
                                             @Param("completedStart") LocalDateTime completedStart,
                                             @Param("completedEnd") LocalDateTime completedEnd,
                                             @Param("limit") int limit,
                                             @Param("offset") long offset,
                                             @Param("sortField") String sortField,
                                             @Param("sortAsc") boolean sortAsc);

    @Select("""
            <script>
            SELECT COUNT(*) FROM aft_part_stocktake_order
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
            <if test="statuses != null and statuses.size() > 0">
              AND status IN
              <foreach collection="statuses" item="status" open="(" separator="," close=")">#{status}</foreach>
            </if>
            <if test="likeKeyword != null">AND stocktake_no LIKE #{likeKeyword}</if>
            <if test="createdStart != null">AND created_at &gt;= #{createdStart}</if>
            <if test="createdEnd != null">AND created_at &lt; #{createdEnd}</if>
            <if test="stocktakeDateStart != null">AND stocktake_date &gt;= #{stocktakeDateStart}</if>
            <if test="stocktakeDateEnd != null">AND stocktake_date &lt;= #{stocktakeDateEnd}</if>
            <if test="completedStart != null">AND completed_at &gt;= #{completedStart}</if>
            <if test="completedEnd != null">AND completed_at &lt; #{completedEnd}</if>
            </script>
            """)
    Long countStocktakes(@Param("tenantId") long tenantId,
                         @Param("storeId") long storeId,
                         @Param("statuses") List<String> statuses,
                         @Param("likeKeyword") String likeKeyword,
                         @Param("createdStart") LocalDateTime createdStart,
                         @Param("createdEnd") LocalDateTime createdEnd,
                         @Param("stocktakeDateStart") LocalDate stocktakeDateStart,
                         @Param("stocktakeDateEnd") LocalDate stocktakeDateEnd,
                         @Param("completedStart") LocalDateTime completedStart,
                         @Param("completedEnd") LocalDateTime completedEnd);

    @Select("""
            <script>
            SELECT wo_id, COALESCE(SUM(fifo_cost_total_cents), 0) AS cost_total_cents
            FROM aft_work_order_part
            WHERE tenant_id = #{tenantId} AND wo_id IN
            <foreach collection="woIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            GROUP BY wo_id
            </script>
            """)
    List<Map<String, Object>> sumWorkOrderPartCosts(@Param("tenantId") long tenantId,
                                                    @Param("woIds") Collection<Long> woIds);

    @Select("""
            <script>
            SELECT po_id, COALESCE(SUM(qty * tax_excluded_price_cents), 0) AS cost_total_cents
            FROM aft_part_purchase_order_item
            WHERE tenant_id = #{tenantId} AND po_id IN
            <foreach collection="poIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            GROUP BY po_id
            </script>
            """)
    List<Map<String, Object>> sumPurchaseCosts(@Param("tenantId") long tenantId,
                                               @Param("poIds") Collection<Long> poIds);
}
