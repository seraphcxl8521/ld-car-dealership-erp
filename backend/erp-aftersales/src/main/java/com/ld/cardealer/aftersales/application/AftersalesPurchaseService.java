package com.ld.cardealer.aftersales.application;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.approval.api.ApprovalCompletedEvent;
import com.ld.cardealer.approval.api.ApprovalFacade;
import com.ld.cardealer.aftersales.domain.AftPartStock;
import com.ld.cardealer.aftersales.domain.AftPartStockBatch;
import com.ld.cardealer.aftersales.domain.AftPartStockTxn;
import com.ld.cardealer.aftersales.infrastructure.AftPartStockBatchMapper;
import com.ld.cardealer.aftersales.infrastructure.AftPartStockMapper;
import com.ld.cardealer.aftersales.infrastructure.AftPartStockTxnMapper;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.Money;
import com.ld.cardealer.finance.api.PayableFacade;
import com.ld.cardealer.finance.domain.Payable;
import com.ld.cardealer.finance.application.FinancePeriodGuard;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.master.api.SupplierFacade;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class AftersalesPurchaseService {

    public record CreateLine(long partSkuId, int qty, BigDecimal taxRate,
                             long taxIncludedPriceCents, long taxExcludedPriceCents) {
    }

    public record CreatePurchaseRequest(String purchaseScope, Long targetStoreId,
                                        String settlementOwner, long supplierId, long warehouseId,
                                        long freightCents, List<CreateLine> items) {
    }

    public record ReceiveLine(long poItemId, int qty, Long freightAllocatedCents) {
    }

    public record ReceiveRequest(List<ReceiveLine> items) {
    }

    public record ReturnLine(long batchId, int qty) {
    }

    public record ReturnRequest(String reason, List<ReturnLine> items) {
    }

    public record PurchaseView(Map<String, Object> order, List<Map<String, Object>> items) {
    }

    private final JdbcTemplate jdbcTemplate;
    private final AftPartStockMapper stockMapper;
    private final AftPartStockBatchMapper batchMapper;
    private final AftPartStockTxnMapper txnMapper;
    private final ApprovalFacade approvalFacade;
    private final PayableFacade payableFacade;
    private final SupplierFacade supplierFacade;
    private final FinancePeriodGuard financePeriodGuard;
    private final AuditService auditService;

    public AftersalesPurchaseService(JdbcTemplate jdbcTemplate, AftPartStockMapper stockMapper,
                                     AftPartStockBatchMapper batchMapper,
                                     AftPartStockTxnMapper txnMapper, ApprovalFacade approvalFacade,
                                     PayableFacade payableFacade, SupplierFacade supplierFacade,
                                     FinancePeriodGuard financePeriodGuard,
                                     AuditService auditService) {
        this.jdbcTemplate = jdbcTemplate;
        this.stockMapper = stockMapper;
        this.batchMapper = batchMapper;
        this.txnMapper = txnMapper;
        this.approvalFacade = approvalFacade;
        this.payableFacade = payableFacade;
        this.supplierFacade = supplierFacade;
        this.financePeriodGuard = financePeriodGuard;
        this.auditService = auditService;
    }

    public List<Map<String, Object>> list() {
        TenantContext.CurrentUser current = TenantContext.require();
        return jdbcTemplate.queryForList("""
                SELECT o.*, s.supplier_name,
                       (SELECT COALESCE(SUM(i.received_qty), 0) FROM aft_part_purchase_order_item i
                        WHERE i.po_id = o.id AND i.tenant_id = o.tenant_id) AS received_qty,
                       (SELECT COALESCE(SUM(i.qty), 0) FROM aft_part_purchase_order_item i
                        WHERE i.po_id = o.id AND i.tenant_id = o.tenant_id) AS ordered_qty
                FROM aft_part_purchase_order o
                LEFT JOIN mst_supplier s ON s.id = o.supplier_id AND s.tenant_id = o.tenant_id
                WHERE o.tenant_id = ? AND (o.store_id = ? OR o.target_store_id = ?)
                ORDER BY o.created_at DESC, o.id DESC
                """, current.tenantId(), current.currentStoreId(), current.currentStoreId());
    }

    public PurchaseView detail(long id) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> order = requireVisibleOrder(current, id);
        List<Map<String, Object>> items = jdbcTemplate.queryForList("""
                SELECT i.*, k.sku_code, k.sku_name
                FROM aft_part_purchase_order_item i
                LEFT JOIN mst_part_sku k ON k.id = i.part_sku_id AND k.tenant_id = i.tenant_id
                WHERE i.tenant_id = ? AND i.po_id = ? ORDER BY i.id
                """, current.tenantId(), id);
        return new PurchaseView(order, items);
    }

    public List<Map<String, Object>> receipts(long poId) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireVisibleOrder(current, poId);
        return jdbcTemplate.queryForList("""
                SELECT r.id, r.receipt_no, r.goods_tax_included_cents, r.freight_allocated_cents,
                       r.payable_cents, r.received_at, ri.po_item_id, ri.part_sku_id, ri.qty,
                       ri.freight_allocated_cents AS item_freight_cents, ri.unit_cost_cents,
                       ri.batch_id, b.batch_no, b.remaining_qty, b.unit_cost_cents AS batch_unit_cost_cents,
                       k.sku_name
                FROM aft_part_purchase_receipt r
                JOIN aft_part_purchase_receipt_item ri ON ri.receipt_id = r.id AND ri.tenant_id = r.tenant_id
                LEFT JOIN aft_part_stock_batch b ON b.id = ri.batch_id AND b.tenant_id = ri.tenant_id
                LEFT JOIN mst_part_sku k ON k.id = ri.part_sku_id AND k.tenant_id = ri.tenant_id
                WHERE r.tenant_id = ? AND r.po_id = ?
                ORDER BY r.created_at DESC, ri.id
                """, current.tenantId(), poId);
    }

    public List<Map<String, Object>> returns(long poId) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireVisibleOrder(current, poId);
        return jdbcTemplate.queryForList("""
                SELECT rt.id, rt.return_no, rt.reason, rt.total_payable_reduction_cents, rt.created_at,
                       ri.batch_id, ri.qty, ri.freight_per_unit_cents, ri.payable_reduction_cents,
                       b.batch_no, k.sku_name
                FROM aft_part_purchase_return rt
                JOIN aft_part_purchase_return_item ri ON ri.return_id = rt.id AND ri.tenant_id = rt.tenant_id
                LEFT JOIN aft_part_stock_batch b ON b.id = ri.batch_id AND b.tenant_id = ri.tenant_id
                LEFT JOIN mst_part_sku k ON k.id = ri.part_sku_id AND k.tenant_id = ri.tenant_id
                WHERE rt.tenant_id = ? AND rt.po_id = ?
                ORDER BY rt.created_at DESC, ri.id
                """, current.tenantId(), poId);
    }

    @Transactional
    public PurchaseView create(CreatePurchaseRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "AFTERSALES_MANAGER", "WAREHOUSE_KEEPER");
        String scope = request.purchaseScope() == null ? "STORE" : request.purchaseScope();
        if (!List.of("STORE", "GROUP_CENTRAL").contains(scope)) {
            throw BizException.badRequest("purchaseScope must be STORE or GROUP_CENTRAL");
        }
        long targetStoreId = request.targetStoreId() == null
                ? current.currentStoreId() : request.targetStoreId();
        if ("STORE".equals(scope) && targetStoreId != current.currentStoreId()) {
            throw BizException.badRequest("Store purchase target must be the current store");
        }
        String settlementOwner = request.settlementOwner() == null || request.settlementOwner().isBlank()
                ? "TARGET_STORE" : request.settlementOwner();
        if (!List.of("GROUP", "TARGET_STORE").contains(settlementOwner)) {
            throw BizException.badRequest("settlementOwner must be GROUP or TARGET_STORE");
        }
        if ("STORE".equals(scope) && !"TARGET_STORE".equals(settlementOwner)) {
            throw BizException.badRequest("Store purchase must settle to the target store");
        }
        if ("GROUP_CENTRAL".equals(scope) && !current.hasRole("GROUP_ADMIN")) {
            throw BizException.forbidden("Only GROUP_ADMIN can create a group central purchase");
        }
        supplierFacade.requireActive(current.tenantId(), request.supplierId());
        requireWarehouse(current.tenantId(), targetStoreId, request.warehouseId());
        if (request.freightCents() < 0) {
            throw BizException.badRequest("freightCents cannot be negative");
        }
        if (request.items() == null || request.items().isEmpty()) {
            throw BizException.badRequest("At least one purchase item is required");
        }
        java.util.Set<Long> skuIds = new java.util.HashSet<>();
        for (CreateLine line : request.items()) {
            if (!skuIds.add(line.partSkuId())) {
                throw BizException.badRequest("Duplicate part SKU lines are not allowed");
            }
        }
        long poId = IdWorker.getId();
        LocalDateTime now = LocalDateTime.now();
        long total = 0;
        List<PreparedLine> prepared = new ArrayList<>();
        for (CreateLine line : request.items()) {
            if (line.qty() <= 0) {
                throw BizException.badRequest("Purchase quantity must be positive");
            }
            Money.requirePositive(line.taxIncludedPriceCents(), "taxIncludedPriceCents");
            Money.requirePositive(line.taxExcludedPriceCents(), "taxExcludedPriceCents");
            if (line.taxRate() == null || line.taxRate().signum() < 0
                    || line.taxRate().compareTo(BigDecimal.ONE) >= 0) {
                throw BizException.badRequest("taxRate must be between 0 and 1");
            }
            requireAuthorizedSku(current.tenantId(), targetStoreId, line.partSkuId());
            long lineTotal = line.qty() * line.taxIncludedPriceCents();
            total += lineTotal;
            prepared.add(new PreparedLine(line.partSkuId(), line.qty(), line.taxRate(),
                    line.taxIncludedPriceCents(), line.taxExcludedPriceCents(), lineTotal));
        }
        jdbcTemplate.update("""
                        INSERT INTO aft_part_purchase_order
                        (id, tenant_id, store_id, purchase_scope, target_store_id, source_wo_id,
                         po_no, supplier_id, warehouse_id, tax_included_total_cents, freight_cents,
                         status, settlement_owner, approval_instance_id, created_by,
                         freight_allocated_cents, created_at, updated_at)
                        VALUES (?, ?, ?, ?, ?, NULL, ?, ?, ?, ?, ?, 'DRAFT', ?, NULL, ?, 0, ?, ?)
                        """,
                poId, current.tenantId(), current.currentStoreId(), scope, targetStoreId,
                "PO-" + poId, request.supplierId(), request.warehouseId(), total,
                request.freightCents(), settlementOwner, current.userId(), now, now);
        for (PreparedLine line : prepared) {
            jdbcTemplate.update("""
                            INSERT INTO aft_part_purchase_order_item
                            (id, tenant_id, store_id, po_id, part_sku_id, qty, received_qty,
                             tax_rate, tax_included_price_cents, tax_excluded_price_cents)
                            VALUES (?, ?, ?, ?, ?, ?, 0, ?, ?, ?)
                            """,
                    IdWorker.getId(), current.tenantId(), current.currentStoreId(), poId,
                    line.partSkuId(), line.qty(), line.taxRate(), line.taxIncludedPriceCents(),
                    line.taxExcludedPriceCents());
        }
        auditService.record("WRITE", "AFT_PURCHASE_CREATED", "AFT_PURCHASE", poId,
                "PO-" + poId, null, "Created part purchase order", "SUCCESS");
        return detail(poId);
    }

    @Transactional
    public PurchaseView submit(long id) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> order = requireVisibleOrder(current, id);
        requireInitiator(current, order);
        if (!"DRAFT".equals(order.get("status"))) {
            throw BizException.conflict("Purchase order must be DRAFT before submission");
        }
        requireOrderEntitiesActive(current.tenantId(), order);
        long total = ((Number) order.get("tax_included_total_cents")).longValue()
                + ((Number) order.get("freight_cents")).longValue();
        ApprovalFacade.ApprovalResult approval = approvalFacade.request(
                new ApprovalFacade.ApprovalRequest(
                        "PART_PURCHASE", id, String.valueOf(order.get("po_no")),
                        "配件采购 " + order.get("po_no"),
                        "{\"po_id\":" + id + ",\"amount_cents\":" + total + "}",
                        Map.of("amount_cents", total, "purchase_scope",
                                String.valueOf(order.get("purchase_scope")),
                                "settlement_owner", String.valueOf(order.get("settlement_owner"))),
                        "REJECT_PENDING", current.currentStoreId()));
        jdbcTemplate.update("""
                UPDATE aft_part_purchase_order
                SET status = 'PENDING_APPROVAL', approval_instance_id = ?, updated_at = ?
                WHERE tenant_id = ? AND id = ?
                """, approval.instanceId(), LocalDateTime.now(), current.tenantId(), id);
        auditService.record("WRITE", "AFT_PURCHASE_SUBMITTED", "AFT_PURCHASE", id,
                String.valueOf(order.get("po_no")), null,
                "Purchase submitted for approval " + approval.instanceId(), "SUCCESS");
        return detail(id);
    }

    @Transactional
    public PurchaseView cancel(long id, String reason) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> order = requireVisibleOrder(current, id);
        if (!current.hasRole("GROUP_ADMIN") && current.currentStoreId()
                != ((Number) order.get("store_id")).longValue()) {
            throw BizException.forbidden("Only the initiating store or GROUP_ADMIN can cancel");
        }
        if (!List.of("DRAFT", "PENDING_APPROVAL", "APPROVED").contains(order.get("status"))) {
            throw BizException.conflict("Purchase order cannot be cancelled from " + order.get("status"));
        }
        if ("APPROVED".equals(order.get("status"))
                && ((Number) order.get("freight_allocated_cents")).longValue() > 0) {
            throw BizException.conflict("Purchase order already has receipts and cannot be cancelled");
        }
        jdbcTemplate.update("""
                UPDATE aft_part_purchase_order SET status = 'CANCELLED', updated_at = ?
                WHERE tenant_id = ? AND id = ?
                """, LocalDateTime.now(), current.tenantId(), id);
        if (order.get("approval_instance_id") != null) {
            try {
                approvalFacade.cancel(((Number) order.get("approval_instance_id")).longValue(), reason);
            } catch (BizException ignored) {
                // approval may already be finished; purchase cancellation remains authoritative
            }
        }
        auditService.record("WRITE", "AFT_PURCHASE_CANCELLED", "AFT_PURCHASE", id,
                String.valueOf(order.get("po_no")), null,
                "Purchase cancelled: " + (reason == null ? "" : reason), "SUCCESS");
        return detail(id);
    }

    @Transactional
    public Map<String, Object> receive(long poId, ReceiveRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "WAREHOUSE_KEEPER", "AFTERSALES_MANAGER");
        Map<String, Object> order = requireVisibleOrder(current, poId);
        long targetStoreId = ((Number) order.get("target_store_id")).longValue();
        if (current.currentStoreId() != targetStoreId) {
            throw BizException.forbidden("Only the target store can receive this purchase order");
        }
        if (!List.of("APPROVED", "PARTIAL_RECEIVED").contains(order.get("status"))) {
            throw BizException.conflict("Purchase order is not ready for receiving");
        }
        if (request.items() == null || request.items().isEmpty()) {
            throw BizException.badRequest("At least one receipt item is required");
        }
        List<Map<String, Object>> poItems = jdbcTemplate.queryForList("""
                SELECT * FROM aft_part_purchase_order_item
                WHERE tenant_id = ? AND po_id = ? ORDER BY id FOR UPDATE
                """, current.tenantId(), poId);
        Map<Long, Map<String, Object>> byId = new LinkedHashMap<>();
        for (Map<String, Object> item : poItems) {
            byId.put(((Number) item.get("id")).longValue(), item);
        }
        int remainingQty = 0;
        for (Map<String, Object> item : poItems) {
            int qty = ((Number) item.get("qty")).intValue();
            int received = ((Number) item.get("received_qty")).intValue();
            remainingQty += qty - received;
        }
        int thisQty = 0;
        long thisGoods = 0;
        Map<Long, Integer> requestedQty = new LinkedHashMap<>();
        for (ReceiveLine line : request.items()) {
            if (line.qty() <= 0) {
                throw BizException.badRequest("Received quantity must be positive");
            }
            Map<String, Object> item = byId.get(line.poItemId());
            if (item == null) {
                throw BizException.notFound("Purchase order item not found");
            }
            if (requestedQty.merge(line.poItemId(), line.qty(), Integer::sum)
                    + ((Number) item.get("received_qty")).intValue()
                    > ((Number) item.get("qty")).intValue()) {
                throw BizException.badRequest("Received quantity exceeds ordered quantity");
            }
            int received = ((Number) item.get("received_qty")).intValue();
            int ordered = ((Number) item.get("qty")).intValue();
            if (received + line.qty() > ordered) {
                throw BizException.badRequest("Received quantity exceeds ordered quantity");
            }
            thisQty += line.qty();
            thisGoods += (long) line.qty()
                    * ((Number) item.get("tax_included_price_cents")).longValue();
        }
        if (thisQty == 0) {
            throw BizException.badRequest("At least one unit must be received");
        }
        long totalFreight = ((Number) order.get("freight_cents")).longValue();
        long alreadyFreight = ((Number) order.get("freight_allocated_cents")).longValue();
        long remainingFreight = totalFreight - alreadyFreight;
        boolean finalReceipt = thisQty == remainingQty;
        long thisFreight = finalReceipt ? remainingFreight
                : BigDecimal.valueOf(remainingFreight)
                .multiply(BigDecimal.valueOf(thisQty))
                .divide(BigDecimal.valueOf(remainingQty), 0, RoundingMode.HALF_UP).longValueExact();
        Map<Long, Long> allocated = allocateFreight(request.items(), thisFreight, finalReceipt);
        long receiptId = IdWorker.getId();
        LocalDateTime now = LocalDateTime.now();
        jdbcTemplate.update("""
                        INSERT INTO aft_part_purchase_receipt
                        (id, tenant_id, store_id, po_id, receipt_no, goods_tax_included_cents,
                         freight_allocated_cents, payable_cents, received_by, received_at, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                receiptId, current.tenantId(), current.currentStoreId(), poId, "PR-" + receiptId,
                thisGoods, thisFreight, thisGoods + thisFreight, current.userId(), now, now);
        for (ReceiveLine line : request.items()) {
            Map<String, Object> item = byId.get(line.poItemId());
            long freight = allocated.get(line.poItemId());
            long unitCost = ((Number) item.get("tax_excluded_price_cents")).longValue()
                    + freight / line.qty();
            long batchId = IdWorker.getId();
            String batchNo = "B-PO-" + poId + "-" + receiptId + "-" + line.poItemId();
            AftPartStockBatch batch = new AftPartStockBatch();
            batch.setId(batchId);
            batch.setTenantId(current.tenantId());
            batch.setStoreId(current.currentStoreId());
            batch.setWarehouseId(((Number) order.get("warehouse_id")).longValue());
            batch.setPartSkuId(((Number) item.get("part_sku_id")).longValue());
            batch.setBatchNo(batchNo);
            batch.setSourceType("PURCHASE_IN");
            batch.setSourceBizId(receiptId);
            batch.setInitialQty(line.qty());
            batch.setRemainingQty(line.qty());
            batch.setUnitCostCents(unitCost);
            batch.setReceivedAt(now);
            batch.setCreatedAt(now);
            batchMapper.insert(batch);
            updateStockForReceive(current, ((Number) order.get("warehouse_id")).longValue(),
                    ((Number) item.get("part_sku_id")).longValue(), line.qty(), unitCost, batchId,
                    line.qty(), poId, String.valueOf(order.get("po_no")), now);
            jdbcTemplate.update("""
                            INSERT INTO aft_part_purchase_receipt_item
                            (id, tenant_id, store_id, receipt_id, po_item_id, part_sku_id, qty,
                             freight_allocated_cents, unit_cost_cents, batch_id, created_at)
                            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                            """,
                    IdWorker.getId(), current.tenantId(), current.currentStoreId(), receiptId,
                    line.poItemId(), item.get("part_sku_id"), line.qty(), freight, unitCost, batchId, now);
            jdbcTemplate.update("""
                    UPDATE aft_part_purchase_order_item
                    SET received_qty = received_qty + ? WHERE tenant_id = ? AND id = ?
                    """, line.qty(), current.tenantId(), line.poItemId());
        }
        long payableStoreId = "GROUP".equals(order.get("settlement_owner"))
                ? ((Number) order.get("store_id")).longValue() : targetStoreId;
        requireOpenPeriod(targetStoreId);
        requireOpenPeriod(payableStoreId);
        Payable payable = payableFacade.createForPurchaseReceipt(current.tenantId(), payableStoreId,
                ((Number) order.get("supplier_id")).longValue(), receiptId, thisGoods + thisFreight);
        int newReceived = jdbcTemplate.queryForObject("""
                SELECT COALESCE(SUM(received_qty), 0) FROM aft_part_purchase_order_item
                WHERE tenant_id = ? AND po_id = ?
                """, Integer.class, current.tenantId(), poId);
        int totalOrdered = poItems.stream().mapToInt(item -> ((Number) item.get("qty")).intValue()).sum();
        jdbcTemplate.update("""
                UPDATE aft_part_purchase_order
                SET status = ?, freight_allocated_cents = freight_allocated_cents + ?, updated_at = ?
                WHERE tenant_id = ? AND id = ?
                """, newReceived >= totalOrdered ? "COMPLETED" : "PARTIAL_RECEIVED",
                thisFreight, now, current.tenantId(), poId);
        auditService.record("WRITE", "AFT_PURCHASE_RECEIVED", "AFT_PURCHASE", poId,
                String.valueOf(order.get("po_no")), null,
                "Received " + thisQty + " unit(s), payable " + payable.getId(), "SUCCESS");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("receiptId", receiptId);
        result.put("payableId", payable.getId());
        result.put("payableCents", thisGoods + thisFreight);
        result.put("freightAllocatedCents", thisFreight);
        result.put("status", newReceived >= totalOrdered ? "COMPLETED" : "PARTIAL_RECEIVED");
        return result;
    }

    @Transactional
    public Map<String, Object> returnParts(long poId, ReturnRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "WAREHOUSE_KEEPER", "AFTERSALES_MANAGER");
        Map<String, Object> order = requireVisibleOrder(current, poId);
        long targetStore = ((Number) order.get("target_store_id")).longValue();
        if (current.currentStoreId() != targetStore && current.currentStoreId()
                != ((Number) order.get("store_id")).longValue()) {
            throw BizException.forbidden("Current store cannot return this purchase order");
        }
        if (!List.of("PARTIAL_RECEIVED", "COMPLETED").contains(order.get("status"))) {
            throw BizException.conflict("Purchase order has no received stock to return");
        }
        if (request.reason() == null || request.reason().isBlank()
                || request.items() == null || request.items().isEmpty()) {
            throw BizException.badRequest("Return reason and at least one item are required");
        }
        Map<Long, Integer> requestedReturnQty = new LinkedHashMap<>();
        for (ReturnLine line : request.items()) {
            if (line.qty() <= 0) {
                throw BizException.badRequest("Return quantity must be positive");
            }
            if (requestedReturnQty.merge(line.batchId(), line.qty(), Integer::sum) <= 0) {
                throw BizException.badRequest("Return quantity must be positive");
            }
        }
        long returnId = IdWorker.getId();
        LocalDateTime now = LocalDateTime.now();
        long totalReduction = 0;
        List<Map<String, Object>> prepared = new ArrayList<>();
        for (ReturnLine line : request.items()) {
            if (line.qty() <= 0) {
                throw BizException.badRequest("Return quantity must be positive");
            }
            Map<String, Object> batch = jdbcTemplate.queryForMap("""
                    SELECT * FROM aft_part_stock_batch
                    WHERE tenant_id = ? AND id = ? AND store_id = ? FOR UPDATE
                    """, current.tenantId(), line.batchId(), targetStore);
            if (!"PURCHASE_IN".equals(batch.get("source_type"))
                    || ((Number) batch.get("source_biz_id")).longValue() == 0) {
                throw BizException.badRequest("Batch is not a purchase receipt batch");
            }
            long receiptId = ((Number) batch.get("source_biz_id")).longValue();
            Long receiptPoId = jdbcTemplate.queryForObject("""
                    SELECT po_id FROM aft_part_purchase_receipt WHERE tenant_id = ? AND id = ?
                    """, Long.class, current.tenantId(), receiptId);
            if (receiptPoId == null || receiptPoId != poId) {
                throw BizException.badRequest("Batch does not belong to this purchase order");
            }
            List<Map<String, Object>> receiptItems = jdbcTemplate.queryForList("""
                    SELECT ri.*, oi.tax_included_price_cents, oi.part_sku_id
                    FROM aft_part_purchase_receipt_item ri
                    JOIN aft_part_purchase_order_item oi ON oi.id = ri.po_item_id
                    WHERE ri.tenant_id = ? AND ri.receipt_id = ? AND ri.batch_id = ?
                    """, current.tenantId(), receiptId, line.batchId());
            if (receiptItems.isEmpty()) {
                throw BizException.conflict("Receipt item not found for batch");
            }
            Map<String, Object> receiptItem = receiptItems.getFirst();
            int remaining = ((Number) batch.get("remaining_qty")).intValue();
            if (requestedReturnQty.get(line.batchId()) > remaining) {
                throw BizException.conflict("Return quantity exceeds batch remaining quantity");
            }
            long freightPerUnit = ((Number) receiptItem.get("freight_allocated_cents")).longValue()
                    / ((Number) receiptItem.get("qty")).intValue();
            long unitReduction = ((Number) receiptItem.get("tax_included_price_cents")).longValue()
                    + freightPerUnit;
            long reduction = unitReduction * line.qty();
            totalReduction += reduction;
            prepared.add(Map.of("batch", batch, "receiptId", receiptId, "receiptItem", receiptItem,
                    "qty", line.qty(), "freightPerUnit", freightPerUnit, "reduction", reduction));
        }
        Map<Long, Long> reductionByReceipt = new LinkedHashMap<>();
        for (Map<String, Object> row : prepared) {
            reductionByReceipt.merge(((Number) row.get("receiptId")).longValue(),
                    ((Number) row.get("reduction")).longValue(), Long::sum);
        }
        for (Map.Entry<Long, Long> entry : reductionByReceipt.entrySet()) {
            payableFacade.reduceUnpaid(current.tenantId(), entry.getKey(), entry.getValue());
        }
        long settlementStore = "GROUP".equals(order.get("settlement_owner"))
                ? ((Number) order.get("store_id")).longValue() : targetStore;
        requireOpenPeriod(targetStore);
        requireOpenPeriod(settlementStore);
        long firstReceiptId = ((Number) prepared.getFirst().get("receiptId")).longValue();
        jdbcTemplate.update("""
                        INSERT INTO aft_part_purchase_return
                        (id, tenant_id, store_id, po_id, receipt_id, supplier_id, return_no, reason,
                         total_payable_reduction_cents, created_by, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                returnId, current.tenantId(), current.currentStoreId(), poId,
                firstReceiptId,
                ((Number) order.get("supplier_id")).longValue(), "RT-" + returnId,
                request.reason(), totalReduction, current.userId(), now);
        for (Map<String, Object> row : prepared) {
            Map<String, Object> batch = castMap(row.get("batch"));
            Map<String, Object> receiptItem = castMap(row.get("receiptItem"));
            int qty = ((Number) row.get("qty")).intValue();
            int balance = ((Number) batch.get("remaining_qty")).intValue() - qty;
            jdbcTemplate.update("""
                    UPDATE aft_part_stock_batch SET remaining_qty = ? WHERE tenant_id = ? AND id = ?
                    """, balance, current.tenantId(), batch.get("id"));
            long skuId = ((Number) batch.get("part_sku_id")).longValue();
            AftPartStock stock = requireStockForUpdate(current, targetStore,
                    ((Number) batch.get("warehouse_id")).longValue(), skuId);
            if (Boolean.TRUE.equals(stock.getIsFrozen())) {
                throw BizException.conflict("Stock is frozen for stocktake");
            }
            long unitCost = ((Number) batch.get("unit_cost_cents")).longValue();
            long cost = unitCost * qty;
            stock.setOnHandQty(stock.getOnHandQty() - qty);
            stock.setAvailableQty(stock.getAvailableQty() - qty);
            stock.setTotalCostCents(stock.getTotalCostCents() - cost);
            stock.setVersion(stock.getVersion() + 1);
            stockMapper.updateById(stock);
            AftPartStockTxn txn = new AftPartStockTxn();
            txn.setId(IdWorker.getId());
            txn.setTenantId(current.tenantId());
            txn.setStoreId(targetStore);
            txn.setWarehouseId(stock.getWarehouseId());
            txn.setPartSkuId(skuId);
            txn.setBatchId(((Number) batch.get("id")).longValue());
            txn.setTxnType("PURCHASE_RETURN");
            txn.setDirection("OUT");
            txn.setQty(qty);
            txn.setUnitCostCents(unitCost);
            txn.setTotalCostCents(cost);
            txn.setBalanceAfterQty(balance);
            txn.setBizType("PART_PURCHASE_RETURN");
            txn.setBizId(returnId);
            txn.setBizLineId(((Number) receiptItem.get("po_item_id")).longValue());
            txn.setBizNo("RT-" + returnId);
            txn.setCreatedAt(now);
            txnMapper.insert(txn);
            jdbcTemplate.update("""
                            INSERT INTO aft_part_purchase_return_item
                            (id, tenant_id, store_id, return_id, receipt_item_id, po_item_id, batch_id,
                             part_sku_id, qty, freight_per_unit_cents, payable_reduction_cents, created_at)
                            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                            """,
                    IdWorker.getId(), current.tenantId(), current.currentStoreId(), returnId,
                    receiptItem.get("id"), receiptItem.get("po_item_id"), batch.get("id"),
                    skuId, qty, row.get("freightPerUnit"), row.get("reduction"), now);
        }
        auditService.record("WRITE", "AFT_PURCHASE_RETURNED", "AFT_PURCHASE", poId,
                String.valueOf(order.get("po_no")), null,
                "Purchase return " + returnId + " reduced payable " + totalReduction, "SUCCESS");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("returnId", returnId);
        result.put("payableReductionCents", totalReduction);
        return result;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onApprovalCompleted(ApprovalCompletedEvent event) {
        if (!"PART_PURCHASE".equals(event.bizType())) {
            return;
        }
        TenantContext.CurrentUser previous = TenantContext.peek();
        TenantContext.set(new TenantContext.CurrentUser(event.tenantId(), 0L, "SYSTEM",
                event.storeId(), List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                    SELECT * FROM aft_part_purchase_order WHERE tenant_id = ? AND id = ?
                    """, event.tenantId(), event.bizId());
            if (rows.isEmpty()) {
                return;
            }
            Map<String, Object> order = rows.getFirst();
            String status = String.valueOf(order.get("status"));
            if (event.approved()) {
                if (!"PENDING_APPROVAL".equals(status)) {
                    return;
                }
                jdbcTemplate.update("""
                        UPDATE aft_part_purchase_order SET status = 'APPROVED', updated_at = ?
                        WHERE tenant_id = ? AND id = ?
                        """, LocalDateTime.now(), event.tenantId(), event.bizId());
                auditService.record("APPROVAL", "AFT_PURCHASE_APPROVED", "AFT_PURCHASE", event.bizId(),
                        String.valueOf(order.get("po_no")), null,
                        "Purchase approved via instance " + event.instanceId(), "SUCCESS");
            } else {
                if (!List.of("PENDING_APPROVAL", "APPROVED").contains(status)) {
                    return;
                }
                String next = "APPROVED".equals(status) ? "CANCELLED" : "DRAFT";
                jdbcTemplate.update("""
                        UPDATE aft_part_purchase_order SET status = ?, updated_at = ?
                        WHERE tenant_id = ? AND id = ?
                        """, next, LocalDateTime.now(), event.tenantId(), event.bizId());
            }
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }

    private void updateStockForReceive(TenantContext.CurrentUser current, long warehouseId, long skuId,
                                       int qty, long unitCost, long batchId, int batchQty, long poId,
                                       String poNo, LocalDateTime now) {
        List<AftPartStock> stocks = jdbcTemplate.query("""
                SELECT * FROM aft_part_stock
                WHERE tenant_id = ? AND store_id = ? AND warehouse_id = ? AND part_sku_id = ?
                FOR UPDATE
                """, (rs, rowNum) -> mapStock(rs), current.tenantId(), current.currentStoreId(),
                warehouseId, skuId);
        AftPartStock stock;
        if (stocks.isEmpty()) {
            stock = new AftPartStock();
            stock.setId(IdWorker.getId());
            stock.setTenantId(current.tenantId());
            stock.setStoreId(current.currentStoreId());
            stock.setWarehouseId(warehouseId);
            stock.setPartSkuId(skuId);
            stock.setOnHandQty(qty);
            stock.setReservedQty(0);
            stock.setAvailableQty(qty);
            stock.setTotalCostCents(unitCost * qty);
            stock.setMinSafetyQty(0);
            stock.setMaxSafetyQty(0);
            stock.setIsFrozen(false);
            stock.setVersion(0);
            stock.setCreatedAt(now);
            stockMapper.insert(stock);
        } else {
            stock = stocks.getFirst();
            if (Boolean.TRUE.equals(stock.getIsFrozen())) {
                throw BizException.conflict("Stock is frozen for stocktake");
            }
            stock.setOnHandQty(stock.getOnHandQty() + qty);
            stock.setAvailableQty(stock.getAvailableQty() + qty);
            stock.setTotalCostCents(stock.getTotalCostCents() + unitCost * qty);
            stock.setVersion(stock.getVersion() + 1);
            stockMapper.updateById(stock);
        }
        AftPartStockTxn txn = new AftPartStockTxn();
        txn.setId(IdWorker.getId());
        txn.setTenantId(current.tenantId());
        txn.setStoreId(current.currentStoreId());
        txn.setWarehouseId(warehouseId);
        txn.setPartSkuId(skuId);
        txn.setBatchId(batchId);
        txn.setTxnType("PURCHASE_IN");
        txn.setDirection("IN");
        txn.setQty(qty);
        txn.setUnitCostCents(unitCost);
        txn.setTotalCostCents(unitCost * qty);
        txn.setBalanceAfterQty(batchQty);
        txn.setBizType("PART_PURCHASE");
        txn.setBizId(poId);
        txn.setBizNo(poNo);
        txn.setCreatedAt(now);
        txnMapper.insert(txn);
    }

    private Map<Long, Long> allocateFreight(List<ReceiveLine> lines, long totalFreight, boolean finalReceipt) {
        Map<Long, Long> result = new LinkedHashMap<>();
        long remaining = totalFreight;
        int totalQty = Math.max(1, lines.stream().mapToInt(ReceiveLine::qty).sum());
        List<Integer> autoIndexes = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            ReceiveLine line = lines.get(i);
            if (line.freightAllocatedCents() == null) {
                autoIndexes.add(i);
                continue;
            }
            long allocated = line.freightAllocatedCents();
            if (allocated < 0 || allocated > remaining) {
                throw BizException.badRequest("Freight allocation must be non-negative and within receipt freight");
            }
            result.put(line.poItemId(), allocated);
            remaining -= allocated;
        }
        for (int idx = 0; idx < autoIndexes.size(); idx++) {
            int i = autoIndexes.get(idx);
            ReceiveLine line = lines.get(i);
            long allocated;
            if (idx == autoIndexes.size() - 1) {
                allocated = remaining;
            } else {
                allocated = totalFreight * line.qty() / totalQty;
                if (allocated > remaining) {
                    allocated = remaining;
                }
            }
            if (allocated < 0) {
                throw BizException.badRequest("Freight allocation must be non-negative");
            }
            result.put(line.poItemId(), allocated);
            remaining -= allocated;
        }
        if (remaining != 0) {
            throw BizException.badRequest("Freight allocation must equal the current receipt freight");
        }
        return result;
    }

    private void requireAuthorizedSku(long tenantId, long storeId, long skuId) {
        Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM mst_part_sku k
                JOIN mst_part_spu p ON p.id = k.spu_id AND p.tenant_id = k.tenant_id
                JOIN sys_store_brand b ON b.brand_id = p.brand_id AND b.tenant_id = k.tenant_id
                WHERE k.tenant_id = ? AND k.id = ? AND k.status = 'ACTIVE'
                  AND p.status = 'ACTIVE' AND b.store_id = ? AND b.status = 'ACTIVE'
                """, Long.class, tenantId, skuId, storeId);
        if (count == null || count == 0) {
            throw BizException.forbidden("Store is not authorized for this part brand or SKU is inactive");
        }
    }

    private void requireWarehouse(long tenantId, long storeId, long warehouseId) {
        Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM mst_warehouse
                WHERE tenant_id = ? AND store_id = ? AND id = ? AND status = 'ACTIVE'
                  AND warehouse_type = 'PART'
                """, Long.class, tenantId, storeId, warehouseId);
        if (count == null || count == 0) {
            throw BizException.notFound("Part warehouse not found in the target store");
        }
    }

    private void requireOrderEntitiesActive(long tenantId, Map<String, Object> order) {
        supplierFacade.requireActive(tenantId, ((Number) order.get("supplier_id")).longValue());
        long targetStore = ((Number) order.get("target_store_id")).longValue();
        requireWarehouse(tenantId, targetStore, ((Number) order.get("warehouse_id")).longValue());
        List<Long> skus = jdbcTemplate.queryForList("""
                SELECT part_sku_id FROM aft_part_purchase_order_item WHERE tenant_id = ? AND po_id = ?
                """, Long.class, tenantId, order.get("id"));
        for (Long sku : skus) {
            requireAuthorizedSku(tenantId, targetStore, sku);
        }
    }

    private void requireInitiator(TenantContext.CurrentUser current, Map<String, Object> order) {
        if (!current.hasRole("GROUP_ADMIN") && current.currentStoreId()
                != ((Number) order.get("store_id")).longValue()) {
            throw BizException.forbidden("Only the initiating store can submit this purchase order");
        }
    }

    private Map<String, Object> requireVisibleOrder(TenantContext.CurrentUser current, long id) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT * FROM aft_part_purchase_order WHERE tenant_id = ? AND id = ?
                """, current.tenantId(), id);
        if (rows.isEmpty()) {
            throw BizException.notFound("Purchase order not found");
        }
        Map<String, Object> order = rows.getFirst();
        long storeId = ((Number) order.get("store_id")).longValue();
        long target = order.get("target_store_id") == null ? storeId
                : ((Number) order.get("target_store_id")).longValue();
        if (!current.hasAllTenantScope() && current.currentStoreId() != storeId
                && current.currentStoreId() != target) {
            throw BizException.notFound("Purchase order is not visible in the current store");
        }
        return order;
    }

    private AftPartStock requireStockForUpdate(TenantContext.CurrentUser current, long storeId,
                                                long warehouseId, long skuId) {
        List<AftPartStock> rows = jdbcTemplate.query("""
                SELECT * FROM aft_part_stock
                WHERE tenant_id = ? AND store_id = ? AND warehouse_id = ? AND part_sku_id = ?
                FOR UPDATE
                """, (rs, rowNum) -> mapStock(rs), current.tenantId(), storeId, warehouseId, skuId);
        if (rows.isEmpty()) {
            throw BizException.notFound("Stock not found for return");
        }
        return rows.getFirst();
    }

    private AftPartStock mapStock(java.sql.ResultSet rs) throws java.sql.SQLException {
        AftPartStock stock = new AftPartStock();
        stock.setId(rs.getLong("id"));
        stock.setTenantId(rs.getLong("tenant_id"));
        stock.setStoreId(rs.getLong("store_id"));
        stock.setWarehouseId(rs.getLong("warehouse_id"));
        stock.setPartSkuId(rs.getLong("part_sku_id"));
        stock.setOnHandQty(rs.getInt("on_hand_qty"));
        stock.setReservedQty(rs.getInt("reserved_qty"));
        stock.setAvailableQty(rs.getInt("available_qty"));
        stock.setTotalCostCents(rs.getLong("total_cost_cents"));
        stock.setMinSafetyQty(rs.getInt("min_safety_qty"));
        stock.setMaxSafetyQty(rs.getInt("max_safety_qty"));
        stock.setIsFrozen(rs.getBoolean("is_frozen"));
        stock.setVersion(rs.getInt("version"));
        return stock;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> castMap(Object value) {
        return (Map<String, Object>) value;
    }

    private void requireRole(TenantContext.CurrentUser current, String... roles) {
        if (!current.hasAnyRole(roles)) {
            throw BizException.forbidden("Current role cannot perform this purchase action");
        }
    }

    private void requireOpenPeriod(long storeId) {
        financePeriodGuard.requireOpen(storeId, YearMonth.now().toString());
    }

    private record PreparedLine(long partSkuId, int qty, BigDecimal taxRate,
                                long taxIncludedPriceCents, long taxExcludedPriceCents, long total) {
    }
}
