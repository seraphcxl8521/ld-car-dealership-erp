package com.ld.cardealer.aftersales.infrastructure;

import com.ld.cardealer.aftersales.domain.AftPartStock;
import com.ld.cardealer.aftersales.domain.AftPartStockBatch;
import com.ld.cardealer.aftersales.domain.AftPartStockTxn;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;

@Mapper
public interface AftersalesQueryMapper {

    @Select("""
            SELECT s.id, s.warehouse_id, s.part_sku_id, s.on_hand_qty, s.available_qty,
                   s.total_cost_cents
            FROM aft_part_stock s
            WHERE s.tenant_id = #{tenantId} AND s.store_id = #{storeId}
            ORDER BY s.part_sku_id
            """)
    List<Map<String, Object>> listStockView(@Param("tenantId") long tenantId,
                                            @Param("storeId") long storeId);

    @Select("""
            SELECT id, batch_no, remaining_qty, unit_cost_cents, source_type, received_at
            FROM aft_part_stock_batch
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
              AND part_sku_id = #{partSkuId} AND remaining_qty > 0
            ORDER BY received_at ASC, id ASC
            """)
    List<Map<String, Object>> listBatchViews(@Param("tenantId") long tenantId,
                                             @Param("storeId") long storeId,
                                             @Param("partSkuId") long partSkuId);

    @Select("""
            SELECT id, batch_id, txn_type, direction, qty, unit_cost_cents, total_cost_cents,
                   balance_after_qty, biz_line_id, ref_txn_id, biz_no, created_at
            FROM aft_part_stock_txn
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
              AND biz_type = 'WORK_ORDER' AND biz_id = #{woId}
            ORDER BY created_at ASC, id ASC
            """)
    List<Map<String, Object>> listWorkOrderTxns(@Param("tenantId") long tenantId,
                                                @Param("storeId") long storeId,
                                                @Param("woId") long woId);

    @Select("""
            SELECT * FROM aft_part_stock
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND part_sku_id = #{partSkuId}
            ORDER BY id
            FOR UPDATE
            """)
    List<AftPartStock> lockStocksForSku(@Param("tenantId") long tenantId,
                                        @Param("storeId") long storeId,
                                        @Param("partSkuId") long partSkuId);

    @Select("""
            SELECT * FROM aft_part_stock_batch
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
              AND warehouse_id = #{warehouseId} AND part_sku_id = #{partSkuId}
              AND remaining_qty > 0
            ORDER BY received_at ASC, id ASC
            FOR UPDATE
            """)
    List<AftPartStockBatch> lockBatchesForFifo(@Param("tenantId") long tenantId,
                                               @Param("storeId") long storeId,
                                               @Param("warehouseId") long warehouseId,
                                               @Param("partSkuId") long partSkuId);

    @Select("""
            SELECT * FROM aft_part_stock_txn
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
              AND biz_type = 'WORK_ORDER' AND biz_id = #{woId}
              AND biz_line_id = #{partLineId} AND txn_type = #{txnType}
            ORDER BY created_at DESC, id DESC
            """)
    List<AftPartStockTxn> listWorkOrderLineTxns(@Param("tenantId") long tenantId,
                                                @Param("storeId") long storeId,
                                                @Param("woId") long woId,
                                                @Param("partLineId") long partLineId,
                                                @Param("txnType") String txnType);

    @Select("""
            SELECT * FROM aft_part_stock
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND part_sku_id = #{partSkuId}
            ORDER BY id LIMIT 1
            FOR UPDATE
            """)
    AftPartStock lockFirstStockForSku(@Param("tenantId") long tenantId,
                                      @Param("storeId") long storeId,
                                      @Param("partSkuId") long partSkuId);

    @Select("""
            SELECT * FROM aft_part_stock
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
              AND warehouse_id = #{warehouseId} AND part_sku_id = #{partSkuId}
            FOR UPDATE
            """)
    AftPartStock lockStock(@Param("tenantId") long tenantId,
                           @Param("storeId") long storeId,
                           @Param("warehouseId") long warehouseId,
                           @Param("partSkuId") long partSkuId);

    @Select("""
            SELECT * FROM aft_part_stock_batch
            WHERE tenant_id = #{tenantId} AND id = #{id} AND store_id = #{storeId}
            FOR UPDATE
            """)
    AftPartStockBatch lockBatch(@Param("tenantId") long tenantId,
                                @Param("id") long id,
                                @Param("storeId") long storeId);

    @Select("""
            SELECT * FROM aft_part_stock_batch
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
              AND warehouse_id = #{warehouseId} AND part_sku_id = #{partSkuId}
            ORDER BY received_at DESC, id DESC LIMIT 1
            """)
    Map<String, Object> latestBatchUnitCost(@Param("tenantId") long tenantId,
                                            @Param("storeId") long storeId,
                                            @Param("warehouseId") long warehouseId,
                                            @Param("partSkuId") long partSkuId);

    @Select("""
            SELECT * FROM aft_part_stock
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND warehouse_id = #{warehouseId}
            ORDER BY part_sku_id
            FOR UPDATE
            """)
    List<AftPartStock> lockStocksForWarehouse(@Param("tenantId") long tenantId,
                                              @Param("storeId") long storeId,
                                              @Param("warehouseId") long warehouseId);

    @Update("""
            UPDATE aft_part_stock SET is_frozen = TRUE, version = version + 1
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int freezeStock(@Param("tenantId") long tenantId, @Param("id") long id);

    @Update("""
            UPDATE aft_part_stock SET is_frozen = FALSE, version = version + 1
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND warehouse_id = #{warehouseId}
            """)
    int unfreezeWarehouseStock(@Param("tenantId") long tenantId,
                               @Param("storeId") long storeId,
                               @Param("warehouseId") long warehouseId);

    @Select("""
            SELECT COUNT(*) FROM aft_part_stocktake_item
            WHERE tenant_id = #{tenantId} AND stocktake_id = #{stocktakeId} AND counted_qty IS NULL
            """)
    Long countUncounted(@Param("tenantId") long tenantId, @Param("stocktakeId") long stocktakeId);

    @Select("""
            SELECT COALESCE(SUM(diff_cost_cents), 0) FROM aft_part_stocktake_item
            WHERE tenant_id = #{tenantId} AND stocktake_id = #{stocktakeId}
            """)
    Long sumDiffCost(@Param("tenantId") long tenantId, @Param("stocktakeId") long stocktakeId);

    @Select("""
            SELECT COUNT(*) FROM aft_part_stocktake_item
            WHERE tenant_id = #{tenantId} AND stocktake_id = #{stocktakeId}
              AND COALESCE(diff_qty, 0) <> 0
            """)
    Long countStocktakeDiffs(@Param("tenantId") long tenantId, @Param("stocktakeId") long stocktakeId);

    @Select("""
            SELECT * FROM aft_part_purchase_order WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    Map<String, Object> findPurchaseOrder(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("""
            SELECT o.*,
                   (SELECT COALESCE(SUM(i.received_qty), 0) FROM aft_part_purchase_order_item i
                    WHERE i.po_id = o.id AND i.tenant_id = o.tenant_id) AS received_qty,
                   (SELECT COALESCE(SUM(i.qty), 0) FROM aft_part_purchase_order_item i
                    WHERE i.po_id = o.id AND i.tenant_id = o.tenant_id) AS ordered_qty
            FROM aft_part_purchase_order o
            WHERE o.tenant_id = #{tenantId}
              AND (o.store_id = #{storeId} OR o.target_store_id = #{storeId})
            ORDER BY o.created_at DESC, o.id DESC
            """)
    List<Map<String, Object>> listPurchaseOrders(@Param("tenantId") long tenantId,
                                                 @Param("storeId") long storeId);

    @Select("""
            SELECT i.*
            FROM aft_part_purchase_order_item i
            WHERE i.tenant_id = #{tenantId} AND i.po_id = #{poId} ORDER BY i.id
            """)
    List<Map<String, Object>> listPurchaseItems(@Param("tenantId") long tenantId,
                                                @Param("poId") long poId);

    @Select("""
            SELECT r.id, r.receipt_no, r.goods_tax_included_cents, r.freight_allocated_cents,
                   r.payable_cents, r.received_at, r.created_at,
                   ri.po_item_id, ri.part_sku_id, ri.qty,
                   ri.freight_allocated_cents AS item_freight_cents, ri.unit_cost_cents,
                   ri.batch_id, b.batch_no, b.remaining_qty, b.unit_cost_cents AS batch_unit_cost_cents
            FROM aft_part_purchase_receipt r
            JOIN aft_part_purchase_receipt_item ri ON ri.receipt_id = r.id AND ri.tenant_id = r.tenant_id
            LEFT JOIN aft_part_stock_batch b ON b.id = ri.batch_id AND b.tenant_id = ri.tenant_id
            WHERE r.tenant_id = #{tenantId} AND r.po_id = #{poId}
            ORDER BY r.created_at DESC, ri.id
            """)
    List<Map<String, Object>> listPurchaseReceipts(@Param("tenantId") long tenantId,
                                                   @Param("poId") long poId);

    @Select("""
            SELECT rt.id, rt.return_no, rt.reason, rt.total_payable_reduction_cents,
                   rt.returned_at, rt.created_at,
                   ri.batch_id, ri.qty, ri.freight_per_unit_cents, ri.payable_reduction_cents,
                   ri.part_sku_id, b.batch_no
            FROM aft_part_purchase_return rt
            JOIN aft_part_purchase_return_item ri ON ri.return_id = rt.id AND ri.tenant_id = rt.tenant_id
            LEFT JOIN aft_part_stock_batch b ON b.id = ri.batch_id AND b.tenant_id = ri.tenant_id
            WHERE rt.tenant_id = #{tenantId} AND rt.po_id = #{poId}
            ORDER BY rt.created_at DESC, ri.id
            """)
    List<Map<String, Object>> listPurchaseReturns(@Param("tenantId") long tenantId,
                                                  @Param("poId") long poId);

    @Select("""
            SELECT * FROM aft_part_purchase_order_item
            WHERE tenant_id = #{tenantId} AND po_id = #{poId} ORDER BY id FOR UPDATE
            """)
    List<Map<String, Object>> lockPurchaseItems(@Param("tenantId") long tenantId,
                                                @Param("poId") long poId);

    @Select("""
            SELECT * FROM aft_part_purchase_order_item
            WHERE tenant_id = #{tenantId} AND po_id = #{poId} ORDER BY id
            """)
    List<Map<String, Object>> listPurchaseItemRows(@Param("tenantId") long tenantId,
                                                   @Param("poId") long poId);

    @Select("""
            SELECT COALESCE(SUM(received_qty), 0) FROM aft_part_purchase_order_item
            WHERE tenant_id = #{tenantId} AND po_id = #{poId}
            """)
    Integer sumReceivedQty(@Param("tenantId") long tenantId, @Param("poId") long poId);

    @Select("""
            SELECT part_sku_id FROM aft_part_purchase_order_item
            WHERE tenant_id = #{tenantId} AND po_id = #{poId}
            """)
    List<Long> listPurchaseSkuIds(@Param("tenantId") long tenantId, @Param("poId") long poId);

    @Select("""
            SELECT po_id FROM aft_part_purchase_receipt
            WHERE tenant_id = #{tenantId} AND id = #{receiptId}
            """)
    Long findReceiptPoId(@Param("tenantId") long tenantId, @Param("receiptId") long receiptId);

    @Select("""
            SELECT store_id FROM aft_part_purchase_receipt
            WHERE tenant_id = #{tenantId} AND id = #{receiptId}
            """)
    Long findReceiptStoreId(@Param("tenantId") long tenantId, @Param("receiptId") long receiptId);

    @Select("""
            SELECT ri.*, oi.tax_included_price_cents, oi.part_sku_id
            FROM aft_part_purchase_receipt_item ri
            JOIN aft_part_purchase_order_item oi ON oi.id = ri.po_item_id AND oi.tenant_id = ri.tenant_id
            WHERE ri.tenant_id = #{tenantId} AND ri.receipt_id = #{receiptId}
              AND ri.batch_id = #{batchId}
            """)
    List<Map<String, Object>> listReceiptItemsForBatch(@Param("tenantId") long tenantId,
                                                       @Param("receiptId") long receiptId,
                                                       @Param("batchId") long batchId);

    @Select("""
            <script>
            SELECT r.id, r.receipt_no, r.po_id, r.received_at,
                   o.po_no, o.purchase_scope, o.target_store_id, o.supplier_id
            FROM aft_part_purchase_receipt r
            LEFT JOIN aft_part_purchase_order o ON o.id = r.po_id AND o.tenant_id = r.tenant_id
            WHERE r.tenant_id = #{tenantId} AND r.id IN
            <foreach collection="receiptIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    List<Map<String, Object>> resolvePayableReceipts(@Param("tenantId") long tenantId,
                                                     @Param("receiptIds") Collection<Long> receiptIds);

    @Select("""
            SELECT * FROM aft_part_purchase_order WHERE tenant_id = #{tenantId} AND id = #{id} FOR UPDATE
            """)
    Map<String, Object> lockPurchaseOrder(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("""
            SELECT unit_cost_cents FROM aft_part_stock_batch
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
              AND warehouse_id = #{warehouseId} AND part_sku_id = #{skuId}
            ORDER BY received_at DESC, id DESC LIMIT 1
            """)
    List<Map<String, Object>> latestBatchCost(@Param("tenantId") long tenantId,
                                              @Param("storeId") long storeId,
                                              @Param("warehouseId") long warehouseId,
                                              @Param("skuId") long skuId);

    @Select("""
            SELECT COUNT(*) FROM aft_work_order
            WHERE tenant_id = #{tenantId} AND service_advisor_id = #{userId}
              AND status IN ('SETTLED', 'CLOSED')
              AND COALESCE(closed_at, settled_at) >= #{from} AND COALESCE(closed_at, settled_at) < #{to}
            """)
    Long countCompletedWorkOrders(@Param("tenantId") long tenantId,
                                  @Param("userId") long userId,
                                  @Param("from") LocalDateTime from,
                                  @Param("to") LocalDateTime to);

    @Select("""
            SELECT COALESCE(SUM(receivable_total_cents), 0) FROM aft_work_order
            WHERE tenant_id = #{tenantId} AND service_advisor_id = #{userId}
              AND status IN ('SETTLED', 'CLOSED')
              AND COALESCE(closed_at, settled_at) >= #{from} AND COALESCE(closed_at, settled_at) < #{to}
            """)
    Long sumSettledRevenue(@Param("tenantId") long tenantId,
                           @Param("userId") long userId,
                           @Param("from") LocalDateTime from,
                           @Param("to") LocalDateTime to);

    @Select("""
            SELECT COUNT(*) FROM aft_work_order
            WHERE tenant_id = #{tenantId} AND service_advisor_id = #{userId}
              AND status IN ('SETTLED', 'CLOSED') AND orig_wo_id IS NOT NULL
              AND COALESCE(closed_at, settled_at) >= #{from} AND COALESCE(closed_at, settled_at) < #{to}
            """)
    Long countReworkWorkOrders(@Param("tenantId") long tenantId,
                               @Param("userId") long userId,
                               @Param("from") LocalDateTime from,
                               @Param("to") LocalDateTime to);

    @Select("""
            SELECT * FROM aft_work_order_reversal WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    Map<String, Object> findReversal(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("""
            SELECT * FROM aft_work_order_reversal
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND wo_id = #{woId}
            ORDER BY created_at DESC, id DESC
            """)
    List<Map<String, Object>> listWorkOrderReversals(@Param("tenantId") long tenantId,
                                                     @Param("storeId") long storeId,
                                                     @Param("woId") long woId);

    @Select("""
            SELECT COUNT(*) FROM aft_work_order_reversal
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND wo_id = #{woId}
              AND status = 'COMPLETED' AND new_receivable_cents = #{newReceivable}
            """)
    Long countCompletedReversalsWithTotal(@Param("tenantId") long tenantId,
                                          @Param("storeId") long storeId,
                                          @Param("woId") long woId,
                                          @Param("newReceivable") long newReceivable);

    @Insert("""
            INSERT INTO aft_part_transfer_order
            (id, tenant_id, store_id, transfer_no, from_store_id, from_warehouse_id,
             to_store_id, to_warehouse_id, status, total_cost_cents, created_at)
            VALUES (#{id}, #{tenantId}, #{storeId}, #{transferNo}, #{fromStoreId}, #{fromWarehouseId},
                    #{toStoreId}, #{toWarehouseId}, 'DRAFT', #{totalCostCents}, #{createdAt})
            """)
    int insertTransferOrder(@Param("id") long id, @Param("tenantId") long tenantId,
                            @Param("storeId") long storeId, @Param("transferNo") String transferNo,
                            @Param("fromStoreId") long fromStoreId,
                            @Param("fromWarehouseId") long fromWarehouseId,
                            @Param("toStoreId") long toStoreId,
                            @Param("toWarehouseId") long toWarehouseId,
                            @Param("totalCostCents") long totalCostCents,
                            @Param("createdAt") LocalDateTime createdAt);

    @Insert("""
            INSERT INTO aft_part_transfer_order_item
            (id, tenant_id, store_id, transfer_order_id, part_sku_id, qty,
             shipped_qty, received_qty, unit_cost_cents, total_cost_cents, from_batch_id, created_at)
            VALUES (#{id}, #{tenantId}, #{storeId}, #{transferOrderId}, #{partSkuId}, #{qty},
                    0, 0, #{unitCostCents}, #{totalCostCents}, #{fromBatchId}, #{createdAt})
            """)
    int insertTransferItem(@Param("id") long id, @Param("tenantId") long tenantId,
                           @Param("storeId") long storeId, @Param("transferOrderId") long transferOrderId,
                           @Param("partSkuId") long partSkuId, @Param("qty") int qty,
                           @Param("unitCostCents") long unitCostCents,
                           @Param("totalCostCents") long totalCostCents,
                           @Param("fromBatchId") long fromBatchId,
                           @Param("createdAt") LocalDateTime createdAt);

    @Select("""
            SELECT * FROM aft_part_transfer_order
            WHERE tenant_id = #{tenantId} AND (from_store_id = #{storeId} OR to_store_id = #{storeId})
            ORDER BY created_at DESC, id DESC
            """)
    List<Map<String, Object>> listTransferOrders(@Param("tenantId") long tenantId,
                                                 @Param("storeId") long storeId);

    @Select("""
            SELECT * FROM aft_part_transfer_order_item
            WHERE tenant_id = #{tenantId} AND transfer_order_id = #{transferOrderId} ORDER BY id
            """)
    List<Map<String, Object>> listTransferItems(@Param("tenantId") long tenantId,
                                                @Param("transferOrderId") long transferOrderId);

    @Select("""
            SELECT * FROM aft_part_transfer_order WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    Map<String, Object> findTransferOrder(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("""
            SELECT * FROM aft_part_stock
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
              AND warehouse_id = #{warehouseId} AND part_sku_id = #{partSkuId}
            """)
    List<AftPartStock> findStockRows(@Param("tenantId") long tenantId, @Param("storeId") long storeId,
                                     @Param("warehouseId") long warehouseId,
                                     @Param("partSkuId") long partSkuId);

    @Select("""
            SELECT * FROM aft_part_stock_batch
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
              AND warehouse_id = #{warehouseId} AND part_sku_id = #{partSkuId}
              AND remaining_qty > 0
            ORDER BY received_at ASC, id ASC
            """)
    List<AftPartStockBatch> findFifoBatches(@Param("tenantId") long tenantId,
                                            @Param("storeId") long storeId,
                                            @Param("warehouseId") long warehouseId,
                                            @Param("partSkuId") long partSkuId);

    @Select("""
            SELECT * FROM aft_part_stock_batch
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
              AND warehouse_id = #{warehouseId} AND part_sku_id = #{partSkuId}
              AND remaining_qty > 0
            ORDER BY received_at ASC, id ASC
            FOR UPDATE
            """)
    List<AftPartStockBatch> lockFifoBatches(@Param("tenantId") long tenantId,
                                            @Param("storeId") long storeId,
                                            @Param("warehouseId") long warehouseId,
                                            @Param("partSkuId") long partSkuId);

    @Update("""
            UPDATE aft_part_transfer_order
            SET status = #{status},
                approved_at = CASE WHEN #{status} = 'APPROVED' THEN #{now} ELSE approved_at END,
                shipped_at = CASE WHEN #{status} = 'SHIPPED' THEN #{now} ELSE shipped_at END,
                received_at = CASE WHEN #{status} = 'RECEIVED' THEN #{now} ELSE received_at END,
                cancelled_at = CASE WHEN #{status} = 'CANCELLED' THEN #{now} ELSE cancelled_at END,
                updated_at = #{now}
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int updateTransferStatus(@Param("tenantId") long tenantId, @Param("id") long id,
                             @Param("status") String status, @Param("now") LocalDateTime now);

    @Update("""
            UPDATE aft_part_transfer_order
            SET status = #{status},
                approved_at = CASE WHEN #{status} = 'APPROVED' THEN #{now} ELSE approved_at END,
                cancelled_at = CASE WHEN #{status} = 'CANCELLED' THEN #{now} ELSE cancelled_at END,
                updated_at = #{now}
            WHERE tenant_id = #{tenantId} AND id = #{id} AND status = 'DRAFT'
            """)
    int updateTransferStatusFromDraft(@Param("tenantId") long tenantId, @Param("id") long id,
                                      @Param("status") String status, @Param("now") LocalDateTime now);

    @Update("""
            UPDATE aft_part_transfer_order_item SET shipped_qty = qty
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int markTransferItemShipped(@Param("tenantId") long tenantId, @Param("id") long id);

    @Update("""
            UPDATE aft_part_transfer_order_item SET received_qty = qty
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int markTransferItemReceived(@Param("tenantId") long tenantId, @Param("id") long id);

    @Insert("""
            INSERT INTO aft_part_purchase_order
            (id, tenant_id, store_id, purchase_scope, target_store_id, source_wo_id,
             po_no, supplier_id, warehouse_id, tax_included_total_cents, freight_cents,
             status, settlement_owner, approval_instance_id, created_by,
             freight_allocated_cents, expected_arrival_date, created_at, updated_at)
            VALUES (#{id}, #{tenantId}, #{storeId}, #{scope}, #{targetStoreId}, NULL,
                    #{poNo}, #{supplierId}, #{warehouseId}, #{total}, #{freightCents},
                    'DRAFT', #{settlementOwner}, NULL, #{createdBy}, 0, #{expectedArrivalDate}, #{now}, #{now})
            """)
    int insertPurchaseOrder(@Param("id") long id, @Param("tenantId") long tenantId,
                            @Param("storeId") long storeId, @Param("scope") String scope,
                            @Param("targetStoreId") long targetStoreId,
                            @Param("poNo") String poNo, @Param("supplierId") long supplierId,
                            @Param("warehouseId") long warehouseId, @Param("total") long total,
                            @Param("freightCents") long freightCents,
                            @Param("settlementOwner") String settlementOwner,
                            @Param("createdBy") long createdBy,
                            @Param("expectedArrivalDate") LocalDate expectedArrivalDate,
                            @Param("now") LocalDateTime now);

    @Insert("""
            INSERT INTO aft_part_purchase_order_item
            (id, tenant_id, store_id, po_id, part_sku_id, qty, received_qty,
             tax_rate, tax_included_price_cents, tax_excluded_price_cents)
            VALUES (#{id}, #{tenantId}, #{storeId}, #{poId}, #{partSkuId}, #{qty}, 0,
                    #{taxRate}, #{taxIncluded}, #{taxExcluded})
            """)
    int insertPurchaseItem(@Param("id") long id, @Param("tenantId") long tenantId,
                           @Param("storeId") long storeId, @Param("poId") long poId,
                           @Param("partSkuId") long partSkuId, @Param("qty") int qty,
                           @Param("taxRate") java.math.BigDecimal taxRate,
                           @Param("taxIncluded") long taxIncluded,
                           @Param("taxExcluded") long taxExcluded);

    @Update("""
            UPDATE aft_part_purchase_order
            SET status = 'PENDING_APPROVAL', approval_instance_id = #{instanceId}, updated_at = #{now}
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int submitPurchaseOrder(@Param("tenantId") long tenantId, @Param("id") long id,
                            @Param("instanceId") long instanceId,
                            @Param("now") LocalDateTime now);

    @Update("""
            UPDATE aft_part_purchase_order
            SET status = #{status},
                approved_at = CASE WHEN #{status} = 'APPROVED' THEN #{now} ELSE approved_at END,
                completed_at = CASE WHEN #{status} = 'COMPLETED' THEN #{now} ELSE completed_at END,
                cancelled_at = CASE WHEN #{status} = 'CANCELLED' THEN #{now} ELSE cancelled_at END,
                updated_at = #{now}
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int updatePurchaseStatus(@Param("tenantId") long tenantId, @Param("id") long id,
                             @Param("status") String status, @Param("now") LocalDateTime now);

    @Update("""
            UPDATE aft_part_purchase_order
            SET status = #{status}, freight_allocated_cents = freight_allocated_cents + #{freight},
                completed_at = CASE WHEN #{status} = 'COMPLETED' THEN #{now} ELSE completed_at END,
                updated_at = #{now}
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int updatePurchaseReceiptStatus(@Param("tenantId") long tenantId, @Param("id") long id,
                                    @Param("status") String status, @Param("freight") long freight,
                                    @Param("now") LocalDateTime now);

    @Insert("""
            INSERT INTO aft_part_purchase_receipt
            (id, tenant_id, store_id, po_id, receipt_no, goods_tax_included_cents,
             freight_allocated_cents, payable_cents, received_by, received_at, created_at)
            VALUES (#{id}, #{tenantId}, #{storeId}, #{poId}, #{receiptNo}, #{goods},
                    #{freight}, #{payable}, #{receivedBy}, #{now}, #{now})
            """)
    int insertPurchaseReceipt(@Param("id") long id, @Param("tenantId") long tenantId,
                              @Param("storeId") long storeId, @Param("poId") long poId,
                              @Param("receiptNo") String receiptNo, @Param("goods") long goods,
                              @Param("freight") long freight, @Param("payable") long payable,
                              @Param("receivedBy") long receivedBy,
                              @Param("now") LocalDateTime now);

    @Insert("""
            INSERT INTO aft_part_purchase_receipt_item
            (id, tenant_id, store_id, receipt_id, po_item_id, part_sku_id, qty,
             freight_allocated_cents, unit_cost_cents, batch_id, created_at)
            VALUES (#{id}, #{tenantId}, #{storeId}, #{receiptId}, #{poItemId}, #{partSkuId}, #{qty},
                    #{freight}, #{unitCost}, #{batchId}, #{now})
            """)
    int insertPurchaseReceiptItem(@Param("id") long id, @Param("tenantId") long tenantId,
                                  @Param("storeId") long storeId, @Param("receiptId") long receiptId,
                                  @Param("poItemId") long poItemId, @Param("partSkuId") long partSkuId,
                                  @Param("qty") int qty, @Param("freight") long freight,
                                  @Param("unitCost") long unitCost, @Param("batchId") long batchId,
                                  @Param("now") LocalDateTime now);

    @Update("""
            UPDATE aft_part_purchase_order_item
            SET received_qty = received_qty + #{qty}
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int incrementPurchaseItemReceived(@Param("tenantId") long tenantId, @Param("id") long id,
                                      @Param("qty") int qty);

    @Insert("""
            INSERT INTO aft_part_purchase_return
            (id, tenant_id, store_id, po_id, receipt_id, supplier_id, return_no, reason,
             total_payable_reduction_cents, returned_at, created_by, created_at)
            VALUES (#{id}, #{tenantId}, #{storeId}, #{poId}, #{receiptId}, #{supplierId}, #{returnNo},
                    #{reason}, #{totalReduction}, #{now}, #{createdBy}, #{now})
            """)
    int insertPurchaseReturn(@Param("id") long id, @Param("tenantId") long tenantId,
                             @Param("storeId") long storeId, @Param("poId") long poId,
                             @Param("receiptId") long receiptId, @Param("supplierId") long supplierId,
                             @Param("returnNo") String returnNo, @Param("reason") String reason,
                             @Param("totalReduction") long totalReduction,
                             @Param("createdBy") long createdBy, @Param("now") LocalDateTime now);

    @Insert("""
            INSERT INTO aft_part_purchase_return_item
            (id, tenant_id, store_id, return_id, receipt_item_id, po_item_id, batch_id,
             part_sku_id, qty, freight_per_unit_cents, payable_reduction_cents, created_at)
            VALUES (#{id}, #{tenantId}, #{storeId}, #{returnId}, #{receiptItemId}, #{poItemId},
                    #{batchId}, #{partSkuId}, #{qty}, #{freightPerUnit}, #{reduction}, #{now})
            """)
    int insertPurchaseReturnItem(@Param("id") long id, @Param("tenantId") long tenantId,
                                 @Param("storeId") long storeId, @Param("returnId") long returnId,
                                 @Param("receiptItemId") long receiptItemId,
                                 @Param("poItemId") long poItemId, @Param("batchId") long batchId,
                                 @Param("partSkuId") long partSkuId, @Param("qty") int qty,
                                 @Param("freightPerUnit") long freightPerUnit,
                                 @Param("reduction") long reduction,
                                 @Param("now") LocalDateTime now);

    @Update("""
            UPDATE aft_part_stock_batch SET remaining_qty = #{remainingQty}
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int updateBatchRemaining(@Param("tenantId") long tenantId, @Param("id") long id,
                             @Param("remainingQty") int remainingQty);

    @Insert("""
            INSERT INTO aft_part_stocktake_order
            (id, tenant_id, store_id, stocktake_no, warehouse_id, scope_type, is_blind,
             total_diff_cost_cents, approval_instance_id, status, stocktake_date, created_at)
            VALUES (#{id}, #{tenantId}, #{storeId}, #{stocktakeNo}, #{warehouseId}, #{scopeType},
                    #{blind}, 0, NULL, 'IN_PROGRESS', #{stocktakeDate}, #{now})
            """)
    int insertStocktakeOrder(@Param("id") long id, @Param("tenantId") long tenantId,
                             @Param("storeId") long storeId, @Param("stocktakeNo") String stocktakeNo,
                             @Param("warehouseId") long warehouseId, @Param("scopeType") String scopeType,
                             @Param("blind") boolean blind,
                             @Param("stocktakeDate") LocalDate stocktakeDate,
                             @Param("now") LocalDateTime now);

    @Insert("""
            INSERT INTO aft_part_stocktake_item
            (id, tenant_id, store_id, stocktake_id, part_sku_id, book_qty,
             counted_qty, diff_qty, diff_cost_cents, remark)
            VALUES (#{id}, #{tenantId}, #{storeId}, #{stocktakeId}, #{partSkuId}, #{bookQty},
                    NULL, NULL, NULL, NULL)
            """)
    int insertStocktakeItem(@Param("id") long id, @Param("tenantId") long tenantId,
                            @Param("storeId") long storeId, @Param("stocktakeId") long stocktakeId,
                            @Param("partSkuId") long partSkuId, @Param("bookQty") int bookQty);

    @Select("""
            SELECT * FROM aft_part_stocktake_order WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    Map<String, Object> findStocktakeOrder(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("""
            SELECT * FROM aft_part_stocktake_order
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId}
            ORDER BY created_at DESC, id DESC
            """)
    List<Map<String, Object>> listStocktakeOrders(@Param("tenantId") long tenantId,
                                                  @Param("storeId") long storeId);

    @Select("""
            SELECT * FROM aft_part_stocktake_item
            WHERE tenant_id = #{tenantId} AND stocktake_id = #{stocktakeId} ORDER BY id
            """)
    List<Map<String, Object>> listStocktakeItems(@Param("tenantId") long tenantId,
                                                 @Param("stocktakeId") long stocktakeId);

    @Select("""
            SELECT * FROM aft_part_stocktake_item
            WHERE tenant_id = #{tenantId} AND stocktake_id = #{stocktakeId} AND id = #{id}
            """)
    Map<String, Object> findStocktakeItem(@Param("tenantId") long tenantId,
                                          @Param("stocktakeId") long stocktakeId,
                                          @Param("id") long id);

    @Update("""
            UPDATE aft_part_stocktake_item
            SET counted_qty = #{countedQty}, diff_qty = #{diffQty},
                diff_cost_cents = #{diffCost}, remark = #{remark}
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int updateStocktakeCount(@Param("tenantId") long tenantId, @Param("id") long id,
                             @Param("countedQty") int countedQty, @Param("diffQty") int diffQty,
                             @Param("diffCost") long diffCost, @Param("remark") String remark);

    @Update("""
            UPDATE aft_part_stocktake_item SET diff_cost_cents = #{diffCost}
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int updateStocktakeDiffCost(@Param("tenantId") long tenantId, @Param("id") long id,
                                @Param("diffCost") long diffCost);

    @Update("""
            UPDATE aft_part_stocktake_order
            SET status = 'PENDING_APPROVAL', approval_instance_id = #{instanceId},
                total_diff_cost_cents = #{totalDiff}
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int submitStocktake(@Param("tenantId") long tenantId, @Param("id") long id,
                        @Param("instanceId") long instanceId,
                        @Param("totalDiff") long totalDiff);

    @Update("""
            UPDATE aft_part_stocktake_order
            SET status = #{status},
                cancelled_at = CASE WHEN #{status} = 'CANCELLED' THEN #{now} ELSE cancelled_at END,
                updated_at = #{now}
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int updateStocktakeStatus(@Param("tenantId") long tenantId, @Param("id") long id,
                              @Param("status") String status, @Param("now") LocalDateTime now);

    @Update("""
            UPDATE aft_part_stocktake_order
            SET status = 'COMPLETED', total_diff_cost_cents = #{totalDiff},
                completed_at = #{now}, approved_at = #{now}, updated_at = #{now}
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int completeStocktake(@Param("tenantId") long tenantId, @Param("id") long id,
                          @Param("totalDiff") long totalDiff, @Param("now") LocalDateTime now);

    @Insert("""
            INSERT INTO aft_work_order_reversal
            (id, tenant_id, store_id, wo_id, approval_instance_id, reason, status,
             original_receivable_cents, new_receivable_cents, refund_cents,
             supplement_cents, invoice_red_flush_note, created_at)
            VALUES (#{id}, #{tenantId}, #{storeId}, #{woId}, NULL, #{reason}, 'PENDING',
                    #{originalTotal}, #{newTotal}, #{refund}, #{supplement}, NULL, #{now})
            """)
    int insertReversal(@Param("id") long id, @Param("tenantId") long tenantId,
                       @Param("storeId") long storeId, @Param("woId") long woId,
                       @Param("reason") String reason, @Param("originalTotal") long originalTotal,
                       @Param("newTotal") long newTotal, @Param("refund") long refund,
                       @Param("supplement") long supplement, @Param("now") LocalDateTime now);

    @Update("""
            UPDATE aft_work_order_reversal SET approval_instance_id = #{instanceId}
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int updateReversalApproval(@Param("tenantId") long tenantId, @Param("id") long id,
                               @Param("instanceId") long instanceId);

    @Update("""
            UPDATE aft_work_order_reversal SET invoice_red_flush_note = #{note}
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int updateReversalInvoiceNote(@Param("tenantId") long tenantId, @Param("id") long id,
                                  @Param("note") String note);

    @Update("""
            UPDATE aft_work_order_reversal
            SET status = #{status},
                approved_at = CASE WHEN #{status} = 'APPROVED' THEN #{now} ELSE approved_at END,
                cancelled_at = CASE WHEN #{status} IN ('REJECTED', 'CANCELLED') THEN #{now} ELSE cancelled_at END,
                updated_at = #{now}
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int updateReversalStatus(@Param("tenantId") long tenantId, @Param("id") long id,
                             @Param("status") String status, @Param("now") LocalDateTime now);

    @Update("""
            UPDATE aft_work_order_reversal
            SET approved_at = #{now}, updated_at = #{now}
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int markReversalApproved(@Param("tenantId") long tenantId, @Param("id") long id,
                             @Param("now") LocalDateTime now);

    @Update("""
            UPDATE aft_work_order_reversal
            SET status = 'COMPLETED', new_receivable_cents = #{newTotal}, refund_cents = #{refund},
                supplement_cents = #{supplement}, completed_at = #{now}, updated_at = #{now}
            WHERE tenant_id = #{tenantId} AND id = #{id}
            """)
    int completeReversal(@Param("tenantId") long tenantId, @Param("id") long id,
                         @Param("newTotal") long newTotal, @Param("refund") long refund,
                         @Param("supplement") long supplement, @Param("now") LocalDateTime now);

    @Select("""
            SELECT * FROM aft_work_order_reversal
            WHERE tenant_id = #{tenantId} AND store_id = #{storeId} AND wo_id = #{woId}
            ORDER BY created_at DESC, id DESC
            """)
    List<Map<String, Object>> listReversalsForWorkOrder(@Param("tenantId") long tenantId,
                                                        @Param("storeId") long storeId,
                                                        @Param("woId") long woId);

    @Select("""
            SELECT COUNT(*) FROM aft_work_order_reversal
            WHERE tenant_id = #{tenantId} AND wo_id = #{woId} AND status = 'PENDING'
            """)
    Long countPendingReversals(@Param("tenantId") long tenantId, @Param("woId") long woId);

    @Select("""
            SELECT * FROM aft_part_stock_batch
            WHERE tenant_id = #{tenantId} AND id = #{id} AND store_id = #{storeId}
            """)
    AftPartStockBatch findBatchById(@Param("tenantId") long tenantId,
                                    @Param("id") long id,
                                    @Param("storeId") long storeId);

    @Select("""
            SELECT part_sku_id FROM aft_part_purchase_order_item
            WHERE tenant_id = #{tenantId} AND po_id = #{poId}
            """)
    List<Long> listPurchaseSkuIdsForOrder(@Param("tenantId") long tenantId, @Param("poId") long poId);
}
