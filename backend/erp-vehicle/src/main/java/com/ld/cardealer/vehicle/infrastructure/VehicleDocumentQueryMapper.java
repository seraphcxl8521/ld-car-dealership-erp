package com.ld.cardealer.vehicle.infrastructure;

import com.ld.cardealer.vehicle.domain.PurchaseOrder;
import com.ld.cardealer.vehicle.domain.StocktakeOrder;
import com.ld.cardealer.vehicle.domain.TransferOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface VehicleDocumentQueryMapper {

    @Select("""
            <script>
            SELECT * FROM veh_purchase_order
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
            <if test="statuses != null and statuses.size() > 0">
              AND status IN
              <foreach collection="statuses" item="status" open="(" separator="," close=")">#{status}</foreach>
            </if>
            <if test="likeKeyword != null">
              AND (po_no LIKE #{likeKeyword} OR supplier_name LIKE #{likeKeyword})
            </if>
            <if test="createdStart != null">AND created_at &gt;= #{createdStart}</if>
            <if test="createdEnd != null">AND created_at &lt; #{createdEnd}</if>
            <if test="approvedStart != null">AND approved_at &gt;= #{approvedStart}</if>
            <if test="approvedEnd != null">AND approved_at &lt; #{approvedEnd}</if>
            <if test="expectedArrivalStart != null">AND expected_arrival_date &gt;= #{expectedArrivalStart}</if>
            <if test="expectedArrivalEnd != null">AND expected_arrival_date &lt;= #{expectedArrivalEnd}</if>
            <if test="completedStart != null">AND completed_at &gt;= #{completedStart}</if>
            <if test="completedEnd != null">AND completed_at &lt; #{completedEnd}</if>
            ORDER BY
            <choose>
              <when test="sortField == 'poNo'">po_no</when>
              <when test="sortField == 'supplierName'">supplier_name</when>
              <when test="sortField == 'totalAmountCents'">total_amount_cents</when>
              <when test="sortField == 'status'">status</when>
              <otherwise>created_at</otherwise>
            </choose>
            <choose><when test="sortAsc">ASC</when><otherwise>DESC</otherwise></choose>,
            id <choose><when test="sortAsc">ASC</when><otherwise>DESC</otherwise></choose>
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<PurchaseOrder> listPurchases(@Param("tenantId") long tenantId,
                                      @Param("storeId") long storeId,
                                      @Param("statuses") List<String> statuses,
                                      @Param("likeKeyword") String likeKeyword,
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
            SELECT COUNT(*) FROM veh_purchase_order
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
            <if test="statuses != null and statuses.size() > 0">
              AND status IN
              <foreach collection="statuses" item="status" open="(" separator="," close=")">#{status}</foreach>
            </if>
            <if test="likeKeyword != null">
              AND (po_no LIKE #{likeKeyword} OR supplier_name LIKE #{likeKeyword})
            </if>
            <if test="createdStart != null">AND created_at &gt;= #{createdStart}</if>
            <if test="createdEnd != null">AND created_at &lt; #{createdEnd}</if>
            <if test="approvedStart != null">AND approved_at &gt;= #{approvedStart}</if>
            <if test="approvedEnd != null">AND approved_at &lt; #{approvedEnd}</if>
            <if test="expectedArrivalStart != null">AND expected_arrival_date &gt;= #{expectedArrivalStart}</if>
            <if test="expectedArrivalEnd != null">AND expected_arrival_date &lt;= #{expectedArrivalEnd}</if>
            <if test="completedStart != null">AND completed_at &gt;= #{completedStart}</if>
            <if test="completedEnd != null">AND completed_at &lt; #{completedEnd}</if>
            </script>
            """)
    Long countPurchases(@Param("tenantId") long tenantId,
                        @Param("storeId") long storeId,
                        @Param("statuses") List<String> statuses,
                        @Param("likeKeyword") String likeKeyword,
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
            SELECT COALESCE(SUM(total_amount_cents), 0) FROM veh_purchase_order
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
            <if test="statuses != null and statuses.size() > 0">
              AND status IN
              <foreach collection="statuses" item="status" open="(" separator="," close=")">#{status}</foreach>
            </if>
            <if test="likeKeyword != null">
              AND (po_no LIKE #{likeKeyword} OR supplier_name LIKE #{likeKeyword})
            </if>
            <if test="createdStart != null">AND created_at &gt;= #{createdStart}</if>
            <if test="createdEnd != null">AND created_at &lt; #{createdEnd}</if>
            <if test="approvedStart != null">AND approved_at &gt;= #{approvedStart}</if>
            <if test="approvedEnd != null">AND approved_at &lt; #{approvedEnd}</if>
            <if test="expectedArrivalStart != null">AND expected_arrival_date &gt;= #{expectedArrivalStart}</if>
            <if test="expectedArrivalEnd != null">AND expected_arrival_date &lt;= #{expectedArrivalEnd}</if>
            <if test="completedStart != null">AND completed_at &gt;= #{completedStart}</if>
            <if test="completedEnd != null">AND completed_at &lt; #{completedEnd}</if>
            </script>
            """)
    Long sumPurchaseAmount(@Param("tenantId") long tenantId,
                           @Param("storeId") long storeId,
                           @Param("statuses") List<String> statuses,
                           @Param("likeKeyword") String likeKeyword,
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
            SELECT * FROM veh_transfer_order o
            WHERE o.tenant_id = #{tenantId}
              AND (o.from_store_id = #{storeId} OR o.to_store_id = #{storeId})
            <if test="statuses != null and statuses.size() > 0">
              AND o.status IN
              <foreach collection="statuses" item="status" open="(" separator="," close=")">#{status}</foreach>
            </if>
            <if test="direction == 'OUT'">AND o.from_store_id = #{storeId}</if>
            <if test="direction == 'IN'">AND o.to_store_id = #{storeId}</if>
            <if test="likeKeyword != null">
              AND (o.transfer_no LIKE #{likeKeyword} OR EXISTS (
                SELECT 1 FROM veh_transfer_order_item i
                WHERE i.tenant_id = o.tenant_id AND i.transfer_order_id = o.id
                  AND i.vin LIKE #{likeKeyword}
              ))
            </if>
            <if test="createdStart != null">AND o.created_at &gt;= #{createdStart}</if>
            <if test="createdEnd != null">AND o.created_at &lt; #{createdEnd}</if>
            <if test="shippedStart != null">AND o.shipped_at &gt;= #{shippedStart}</if>
            <if test="shippedEnd != null">AND o.shipped_at &lt; #{shippedEnd}</if>
            <if test="receivedStart != null">AND o.received_at &gt;= #{receivedStart}</if>
            <if test="receivedEnd != null">AND o.received_at &lt; #{receivedEnd}</if>
            ORDER BY
            <choose>
              <when test="sortField == 'transferNo'">o.transfer_no</when>
              <when test="sortField == 'fromStoreId'">o.from_store_id</when>
              <when test="sortField == 'toStoreId'">o.to_store_id</when>
              <when test="sortField == 'totalCostCents'">o.total_cost_cents</when>
              <when test="sortField == 'status'">o.status</when>
              <otherwise>o.created_at</otherwise>
            </choose>
            <choose><when test="sortAsc">ASC</when><otherwise>DESC</otherwise></choose>,
            o.id <choose><when test="sortAsc">ASC</when><otherwise>DESC</otherwise></choose>
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<TransferOrder> listTransfers(@Param("tenantId") long tenantId,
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
            SELECT COUNT(*) FROM veh_transfer_order o
            WHERE o.tenant_id = #{tenantId}
              AND (o.from_store_id = #{storeId} OR o.to_store_id = #{storeId})
            <if test="statuses != null and statuses.size() > 0">
              AND o.status IN
              <foreach collection="statuses" item="status" open="(" separator="," close=")">#{status}</foreach>
            </if>
            <if test="direction == 'OUT'">AND o.from_store_id = #{storeId}</if>
            <if test="direction == 'IN'">AND o.to_store_id = #{storeId}</if>
            <if test="likeKeyword != null">
              AND (o.transfer_no LIKE #{likeKeyword} OR EXISTS (
                SELECT 1 FROM veh_transfer_order_item i
                WHERE i.tenant_id = o.tenant_id AND i.transfer_order_id = o.id
                  AND i.vin LIKE #{likeKeyword}
              ))
            </if>
            <if test="createdStart != null">AND o.created_at &gt;= #{createdStart}</if>
            <if test="createdEnd != null">AND o.created_at &lt; #{createdEnd}</if>
            <if test="shippedStart != null">AND o.shipped_at &gt;= #{shippedStart}</if>
            <if test="shippedEnd != null">AND o.shipped_at &lt; #{shippedEnd}</if>
            <if test="receivedStart != null">AND o.received_at &gt;= #{receivedStart}</if>
            <if test="receivedEnd != null">AND o.received_at &lt; #{receivedEnd}</if>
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
            SELECT COALESCE(SUM(o.total_cost_cents), 0) FROM veh_transfer_order o
            WHERE o.tenant_id = #{tenantId}
              AND (o.from_store_id = #{storeId} OR o.to_store_id = #{storeId})
            <if test="statuses != null and statuses.size() > 0">
              AND o.status IN
              <foreach collection="statuses" item="status" open="(" separator="," close=")">#{status}</foreach>
            </if>
            <if test="direction == 'OUT'">AND o.from_store_id = #{storeId}</if>
            <if test="direction == 'IN'">AND o.to_store_id = #{storeId}</if>
            <if test="likeKeyword != null">
              AND (o.transfer_no LIKE #{likeKeyword} OR EXISTS (
                SELECT 1 FROM veh_transfer_order_item i
                WHERE i.tenant_id = o.tenant_id AND i.transfer_order_id = o.id
                  AND i.vin LIKE #{likeKeyword}
              ))
            </if>
            <if test="createdStart != null">AND o.created_at &gt;= #{createdStart}</if>
            <if test="createdEnd != null">AND o.created_at &lt; #{createdEnd}</if>
            <if test="shippedStart != null">AND o.shipped_at &gt;= #{shippedStart}</if>
            <if test="shippedEnd != null">AND o.shipped_at &lt; #{shippedEnd}</if>
            <if test="receivedStart != null">AND o.received_at &gt;= #{receivedStart}</if>
            <if test="receivedEnd != null">AND o.received_at &lt; #{receivedEnd}</if>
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
            SELECT * FROM veh_stocktake_order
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
              <when test="sortField == 'stocktakeNo'">stocktake_no</when>
              <when test="sortField == 'isBlind'">is_blind</when>
              <when test="sortField == 'bookCount'">book_count</when>
              <when test="sortField == 'countedCount'">counted_count</when>
              <when test="sortField == 'gainCount'">gain_count</when>
              <when test="sortField == 'lossCount'">loss_count</when>
              <when test="sortField == 'status'">status</when>
              <when test="sortField == 'stocktakeDate'">stocktake_date</when>
              <otherwise>created_at</otherwise>
            </choose>
            <choose><when test="sortAsc">ASC</when><otherwise>DESC</otherwise></choose>,
            id <choose><when test="sortAsc">ASC</when><otherwise>DESC</otherwise></choose>
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<StocktakeOrder> listStocktakes(@Param("tenantId") long tenantId,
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
            SELECT COUNT(*) FROM veh_stocktake_order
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
}
