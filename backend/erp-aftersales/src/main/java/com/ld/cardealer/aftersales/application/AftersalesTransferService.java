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
import com.ld.cardealer.finance.api.PayableFacade;
import com.ld.cardealer.finance.api.ReceivableFacade;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.period.PeriodGuard;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class AftersalesTransferService {

    public record TransferLine(long partSkuId, int qty) {
    }

    public record CreateTransferRequest(long fromStoreId, long fromWarehouseId,
                                        long toStoreId, long toWarehouseId, List<TransferLine> items) {
    }

    public record TransferView(Map<String, Object> order, List<Map<String, Object>> items) {
    }

    private final JdbcTemplate jdbcTemplate;
    private final AftPartStockMapper stockMapper;
    private final AftPartStockBatchMapper batchMapper;
    private final AftPartStockTxnMapper txnMapper;
    private final ApprovalFacade approvalFacade;
    private final AuditService auditService;
    private final ReceivableFacade receivableFacade;
    private final PayableFacade payableFacade;

    public AftersalesTransferService(JdbcTemplate jdbcTemplate, AftPartStockMapper stockMapper,
                                     AftPartStockBatchMapper batchMapper,
                                     AftPartStockTxnMapper txnMapper,
                                     ApprovalFacade approvalFacade, AuditService auditService,
                                     ReceivableFacade receivableFacade, PayableFacade payableFacade) {
        this.jdbcTemplate = jdbcTemplate;
        this.stockMapper = stockMapper;
        this.batchMapper = batchMapper;
        this.txnMapper = txnMapper;
        this.approvalFacade = approvalFacade;
        this.auditService = auditService;
        this.receivableFacade = receivableFacade;
        this.payableFacade = payableFacade;
    }

    public List<Map<String, Object>> list() {
        TenantContext.CurrentUser current = TenantContext.require();
        return jdbcTemplate.queryForList("""
                SELECT * FROM aft_part_transfer_order
                WHERE tenant_id = ? AND (from_store_id = ? OR to_store_id = ?)
                ORDER BY created_at DESC, id DESC
                """, current.tenantId(), current.currentStoreId(), current.currentStoreId());
    }

    public TransferView detail(long id) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> order = requireOrder(current, id);
        List<Map<String, Object>> items = jdbcTemplate.queryForList("""
                SELECT * FROM aft_part_transfer_order_item
                WHERE tenant_id = ? AND transfer_order_id = ? ORDER BY id
                """, current.tenantId(), id);
        return new TransferView(order, items);
    }

    @Transactional
    public TransferView create(CreateTransferRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "WAREHOUSE_KEEPER", "AFTERSALES_MANAGER");
        if (request.items() == null || request.items().isEmpty()) {
            throw BizException.badRequest("At least one transfer item is required");
        }
        if (request.fromStoreId() == request.toStoreId()) {
            throw BizException.badRequest("Transfer stores must be different");
        }
        if (request.fromStoreId() != current.currentStoreId()
                && request.toStoreId() != current.currentStoreId()) {
            throw BizException.forbidden("Current store must participate in the transfer");
        }
        requireWarehouse(current.tenantId(), request.fromStoreId(), request.fromWarehouseId());
        requireWarehouse(current.tenantId(), request.toStoreId(), request.toWarehouseId());
        long transferId = IdWorker.getId();
        LocalDateTime now = LocalDateTime.now();
        long totalCost = 0;
        List<PreparedItem> prepared = new ArrayList<>();
        for (TransferLine line : request.items()) {
            if (line.qty() <= 0) {
                throw BizException.badRequest("Transfer quantity must be positive");
            }
            Map<String, Object> stock = jdbcTemplate.queryForList("""
                    SELECT * FROM aft_part_stock
                    WHERE tenant_id = ? AND store_id = ? AND warehouse_id = ? AND part_sku_id = ?
                    """, current.tenantId(), request.fromStoreId(), request.fromWarehouseId(),
                    line.partSkuId()).stream().findFirst().orElseThrow(() ->
                    BizException.notFound("Source stock not found for SKU " + line.partSkuId()));
            if (Boolean.TRUE.equals(stock.get("is_frozen"))) {
                throw BizException.conflict("Source stock is frozen for stocktake");
            }
            int available = ((Number) stock.get("available_qty")).intValue();
            if (available < line.qty()) {
                throw BizException.conflict("Insufficient source stock for SKU " + line.partSkuId());
            }
            List<Map<String, Object>> batches = jdbcTemplate.queryForList("""
                    SELECT * FROM aft_part_stock_batch
                    WHERE tenant_id = ? AND store_id = ? AND warehouse_id = ? AND part_sku_id = ?
                      AND remaining_qty > 0
                    ORDER BY received_at ASC, id ASC
                    """, current.tenantId(), request.fromStoreId(), request.fromWarehouseId(),
                    line.partSkuId());
            int remaining = line.qty();
            long lineCost = 0;
            long firstBatchId = 0;
            for (Map<String, Object> batch : batches) {
                if (remaining == 0) {
                    break;
                }
                int take = Math.min(remaining, ((Number) batch.get("remaining_qty")).intValue());
                long unitCost = ((Number) batch.get("unit_cost_cents")).longValue();
                lineCost += take * unitCost;
                if (firstBatchId == 0) {
                    firstBatchId = ((Number) batch.get("id")).longValue();
                }
                remaining -= take;
            }
            if (remaining > 0) {
                throw BizException.conflict("Insufficient FIFO batch quantity for SKU " + line.partSkuId());
            }
            totalCost += lineCost;
            prepared.add(new PreparedItem(line.partSkuId(), line.qty(), lineCost, firstBatchId));
        }
        jdbcTemplate.update("""
                        INSERT INTO aft_part_transfer_order
                        (id, tenant_id, store_id, transfer_no, from_store_id, from_warehouse_id,
                         to_store_id, to_warehouse_id, status, total_cost_cents, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'DRAFT', ?, ?)
                        """,
                transferId, current.tenantId(), current.currentStoreId(), "TR-" + transferId,
                request.fromStoreId(), request.fromWarehouseId(), request.toStoreId(),
                request.toWarehouseId(), totalCost, now);
        for (PreparedItem item : prepared) {
            jdbcTemplate.update("""
                            INSERT INTO aft_part_transfer_order_item
                            (id, tenant_id, store_id, transfer_order_id, part_sku_id, qty,
                             shipped_qty, received_qty, unit_cost_cents, total_cost_cents,
                             from_batch_id, created_at)
                            VALUES (?, ?, ?, ?, ?, ?, 0, 0, ?, ?, ?, ?)
                            """,
                    IdWorker.getId(), current.tenantId(), current.currentStoreId(), transferId,
                    item.partSkuId(), item.qty(), item.cost() / item.qty(), item.cost(),
                    item.fromBatchId(), now);
        }
        auditService.record("WRITE", "AFT_TRANSFER_CREATED", "AFT_TRANSFER", transferId,
                "TR-" + transferId, null, "Created part transfer request", "SUCCESS");
        return detail(transferId);
    }

    @Transactional
    public TransferView approve(long id, boolean approve) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> order = requireOrder(current, id);
        if (!"DRAFT".equals(order.get("status"))) {
            throw BizException.conflict("Transfer order must be DRAFT before approval");
        }
        if (approve) {
            long toStore = ((Number) order.get("to_store_id")).longValue();
            ApprovalFacade.ApprovalResult result = approvalFacade.request(
                    new ApprovalFacade.ApprovalRequest(
                            "AFTER_TRANSFER", id, String.valueOf(order.get("transfer_no")),
                            "配件调拨 " + order.get("transfer_no"),
                            "{\"from_store_id\":" + order.get("from_store_id")
                                    + ",\"to_store_id\":" + toStore + "}",
                            Map.of("store_id", toStore),
                            "REJECT_PENDING", toStore));
            auditService.record("WRITE", "AFT_TRANSFER_SUBMITTED", "AFT_TRANSFER", id,
                    String.valueOf(order.get("transfer_no")), null,
                    "Transfer approval requested " + result.instanceId(), "SUCCESS");
        } else {
            jdbcTemplate.update("""
                    UPDATE aft_part_transfer_order SET status = 'CANCELLED' WHERE tenant_id = ? AND id = ?
                    """, current.tenantId(), id);
        }
        return detail(id);
    }

    @Transactional
    @PeriodGuard
    public TransferView ship(long id) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "WAREHOUSE_KEEPER", "AFTERSALES_MANAGER");
        Map<String, Object> order = requireOrder(current, id);
        if (current.currentStoreId() != ((Number) order.get("from_store_id")).longValue()) {
            throw BizException.forbidden("Only the from-store can ship this transfer");
        }
        if (!"APPROVED".equals(order.get("status"))) {
            throw BizException.conflict("Transfer order must be APPROVED before shipping");
        }
        List<Map<String, Object>> items = jdbcTemplate.queryForList("""
                SELECT * FROM aft_part_transfer_order_item
                WHERE tenant_id = ? AND transfer_order_id = ? ORDER BY id
                """, current.tenantId(), id);
        long fromStore = ((Number) order.get("from_store_id")).longValue();
        long fromWarehouse = ((Number) order.get("from_warehouse_id")).longValue();
        for (Map<String, Object> item : items) {
            int qty = ((Number) item.get("qty")).intValue();
            long skuId = ((Number) item.get("part_sku_id")).longValue();
            long itemCost = ((Number) item.get("total_cost_cents")).longValue();
            List<AftPartStockBatch> batches = jdbcTemplate.query("""
                    SELECT * FROM aft_part_stock_batch
                    WHERE tenant_id = ? AND store_id = ? AND warehouse_id = ? AND part_sku_id = ?
                      AND remaining_qty > 0
                    ORDER BY received_at ASC, id ASC
                    FOR UPDATE
                    """,
                    (rs, rowNum) -> {
                        AftPartStockBatch batch = new AftPartStockBatch();
                        batch.setId(rs.getLong("id"));
                        batch.setTenantId(rs.getLong("tenant_id"));
                        batch.setStoreId(rs.getLong("store_id"));
                        batch.setWarehouseId(rs.getLong("warehouse_id"));
                        batch.setPartSkuId(rs.getLong("part_sku_id"));
                        batch.setBatchNo(rs.getString("batch_no"));
                        batch.setSourceType(rs.getString("source_type"));
                        batch.setSourceBizId(rs.getObject("source_biz_id", Long.class));
                        batch.setInitialQty(rs.getInt("initial_qty"));
                        batch.setRemainingQty(rs.getInt("remaining_qty"));
                        batch.setUnitCostCents(rs.getLong("unit_cost_cents"));
                        batch.setReceivedAt(rs.getTimestamp("received_at").toLocalDateTime());
                        return batch;
                    },
                    current.tenantId(), fromStore, fromWarehouse, skuId);
            int remaining = qty;
            long computedCost = 0;
            for (AftPartStockBatch batch : batches) {
                if (remaining == 0) {
                    break;
                }
                int take = Math.min(remaining, batch.getRemainingQty());
                int balance = batch.getRemainingQty() - take;
                batch.setRemainingQty(balance);
                batchMapper.updateById(batch);
                long lineCost = take * batch.getUnitCostCents();
                computedCost += lineCost;
                AftPartStockTxn txn = new AftPartStockTxn();
                txn.setId(IdWorker.getId());
                txn.setTenantId(current.tenantId());
                txn.setStoreId(fromStore);
                txn.setWarehouseId(fromWarehouse);
                txn.setPartSkuId(skuId);
                txn.setBatchId(batch.getId());
                txn.setTxnType("TRANSFER_OUT");
                txn.setDirection("OUT");
                txn.setQty(take);
                txn.setUnitCostCents(batch.getUnitCostCents());
                txn.setTotalCostCents(lineCost);
                txn.setBalanceAfterQty(balance);
                txn.setBizType("PART_TRANSFER");
                txn.setBizId(id);
                txn.setBizNo(String.valueOf(order.get("transfer_no")));
                txn.setCreatedAt(LocalDateTime.now());
                txnMapper.insert(txn);
                remaining -= take;
            }
            if (remaining > 0) {
                throw BizException.conflict("Insufficient source FIFO batch quantity for transfer");
            }
            if (computedCost != itemCost) {
                throw BizException.conflict("Transfer source cost changed; retry");
            }
            AftPartStock stock = jdbcTemplate.queryForObject("""
                    SELECT * FROM aft_part_stock
                    WHERE tenant_id = ? AND store_id = ? AND warehouse_id = ? AND part_sku_id = ?
                    FOR UPDATE
                    """,
                    (rs, rowNum) -> {
                        AftPartStock s = new AftPartStock();
                        s.setId(rs.getLong("id"));
                        s.setTenantId(rs.getLong("tenant_id"));
                        s.setStoreId(rs.getLong("store_id"));
                        s.setWarehouseId(rs.getLong("warehouse_id"));
                        s.setPartSkuId(rs.getLong("part_sku_id"));
                        s.setOnHandQty(rs.getInt("on_hand_qty"));
                        s.setReservedQty(rs.getInt("reserved_qty"));
                        s.setAvailableQty(rs.getInt("available_qty"));
                        s.setTotalCostCents(rs.getLong("total_cost_cents"));
                        s.setIsFrozen(rs.getBoolean("is_frozen"));
                        s.setVersion(rs.getInt("version"));
                        return s;
                    },
                    current.tenantId(), fromStore, fromWarehouse, skuId);
            if (Boolean.TRUE.equals(stock.getIsFrozen())) {
                throw BizException.conflict("Source stock is frozen for stocktake");
            }
            stock.setOnHandQty(stock.getOnHandQty() - qty);
            stock.setAvailableQty(stock.getAvailableQty() - qty);
            stock.setTotalCostCents(stock.getTotalCostCents() - computedCost);
            stock.setVersion(stock.getVersion() + 1);
            stockMapper.updateById(stock);
            jdbcTemplate.update("""
                    UPDATE aft_part_transfer_order_item
                    SET shipped_qty = qty WHERE tenant_id = ? AND id = ?
                    """, current.tenantId(), item.get("id"));
        }
        jdbcTemplate.update("""
                UPDATE aft_part_transfer_order SET status = 'SHIPPED' WHERE tenant_id = ? AND id = ?
                """, current.tenantId(), id);
        auditService.record("WRITE", "AFT_TRANSFER_SHIPPED", "AFT_TRANSFER", id,
                String.valueOf(order.get("transfer_no")), null, "Transfer shipped", "SUCCESS");
        return detail(id);
    }

    @Transactional
    @PeriodGuard
    public TransferView receive(long id) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "WAREHOUSE_KEEPER", "AFTERSALES_MANAGER");
        Map<String, Object> order = requireOrder(current, id);
        if (current.currentStoreId() != ((Number) order.get("to_store_id")).longValue()) {
            throw BizException.forbidden("Only the to-store can receive this transfer");
        }
        if (!"SHIPPED".equals(order.get("status"))) {
            throw BizException.conflict("Transfer order must be SHIPPED before receiving");
        }
        long toStore = ((Number) order.get("to_store_id")).longValue();
        long toWarehouse = ((Number) order.get("to_warehouse_id")).longValue();
        List<Map<String, Object>> items = jdbcTemplate.queryForList("""
                SELECT * FROM aft_part_transfer_order_item
                WHERE tenant_id = ? AND transfer_order_id = ? ORDER BY id
                """, current.tenantId(), id);
        LocalDateTime now = LocalDateTime.now();
        for (Map<String, Object> item : items) {
            int qty = ((Number) item.get("qty")).intValue();
            long skuId = ((Number) item.get("part_sku_id")).longValue();
            long unitCost = ((Number) item.get("unit_cost_cents")).longValue();
            long lineCost = ((Number) item.get("total_cost_cents")).longValue();
            AftPartStockBatch batch = new AftPartStockBatch();
            batch.setId(IdWorker.getId());
            batch.setTenantId(current.tenantId());
            batch.setStoreId(toStore);
            batch.setWarehouseId(toWarehouse);
            batch.setPartSkuId(skuId);
            batch.setBatchNo("TR-IN-" + id + "-" + skuId);
            batch.setSourceType("TRANSFER_IN");
            batch.setSourceBizId(id);
            batch.setInitialQty(qty);
            batch.setRemainingQty(qty);
            batch.setUnitCostCents(unitCost);
            batch.setReceivedAt(now);
            batch.setCreatedAt(now);
            batchMapper.insert(batch);
            AftPartStockTxn txn = new AftPartStockTxn();
            txn.setId(IdWorker.getId());
            txn.setTenantId(current.tenantId());
            txn.setStoreId(toStore);
            txn.setWarehouseId(toWarehouse);
            txn.setPartSkuId(skuId);
            txn.setBatchId(batch.getId());
            txn.setTxnType("TRANSFER_IN");
            txn.setDirection("IN");
            txn.setQty(qty);
            txn.setUnitCostCents(unitCost);
            txn.setTotalCostCents(lineCost);
            txn.setBalanceAfterQty(qty);
            txn.setBizType("PART_TRANSFER");
            txn.setBizId(id);
            txn.setBizNo(String.valueOf(order.get("transfer_no")));
            txn.setCreatedAt(now);
            txnMapper.insert(txn);
            List<AftPartStock> stocks = jdbcTemplate.query("""
                    SELECT * FROM aft_part_stock
                    WHERE tenant_id = ? AND store_id = ? AND warehouse_id = ? AND part_sku_id = ?
                    FOR UPDATE
                    """,
                    (rs, rowNum) -> {
                        AftPartStock s = new AftPartStock();
                        s.setId(rs.getLong("id"));
                        s.setTenantId(rs.getLong("tenant_id"));
                        s.setStoreId(rs.getLong("store_id"));
                        s.setWarehouseId(rs.getLong("warehouse_id"));
                        s.setPartSkuId(rs.getLong("part_sku_id"));
                        s.setOnHandQty(rs.getInt("on_hand_qty"));
                        s.setReservedQty(rs.getInt("reserved_qty"));
                        s.setAvailableQty(rs.getInt("available_qty"));
                        s.setTotalCostCents(rs.getLong("total_cost_cents"));
                        s.setIsFrozen(rs.getBoolean("is_frozen"));
                        s.setVersion(rs.getInt("version"));
                        return s;
                    },
                    current.tenantId(), toStore, toWarehouse, skuId);
            if (stocks.isEmpty()) {
                AftPartStock stock = new AftPartStock();
                stock.setId(IdWorker.getId());
                stock.setTenantId(current.tenantId());
                stock.setStoreId(toStore);
                stock.setWarehouseId(toWarehouse);
                stock.setPartSkuId(skuId);
                stock.setOnHandQty(qty);
                stock.setReservedQty(0);
                stock.setAvailableQty(qty);
                stock.setTotalCostCents(lineCost);
                stock.setMinSafetyQty(0);
                stock.setMaxSafetyQty(0);
                stock.setIsFrozen(false);
                stock.setVersion(0);
                stock.setCreatedAt(now);
                stockMapper.insert(stock);
            } else {
                AftPartStock stock = stocks.getFirst();
                stock.setOnHandQty(stock.getOnHandQty() + qty);
                stock.setAvailableQty(stock.getAvailableQty() + qty);
                stock.setTotalCostCents(stock.getTotalCostCents() + lineCost);
                stock.setVersion(stock.getVersion() + 1);
                stockMapper.updateById(stock);
            }
            jdbcTemplate.update("""
                    UPDATE aft_part_transfer_order_item
                    SET received_qty = qty WHERE tenant_id = ? AND id = ?
                    """, current.tenantId(), item.get("id"));
        }
        long fromStore = ((Number) order.get("from_store_id")).longValue();
        long totalCost = ((Number) order.get("total_cost_cents")).longValue();
        if (totalCost > 0) {
            receivableFacade.createForTransfer(current.tenantId(), fromStore, toStore, id, totalCost);
            payableFacade.createForTransfer(current.tenantId(), toStore, fromStore, id, totalCost);
        }
        jdbcTemplate.update("""
                UPDATE aft_part_transfer_order SET status = 'RECEIVED' WHERE tenant_id = ? AND id = ?
                """, current.tenantId(), id);
        auditService.record("WRITE", "AFT_TRANSFER_RECEIVED", "AFT_TRANSFER", id,
                String.valueOf(order.get("transfer_no")), null, "Transfer received", "SUCCESS");
        return detail(id);
    }

    @Transactional
    public TransferView cancel(long id, String reason) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> order = requireOrder(current, id);
        if (!List.of("DRAFT", "APPROVED").contains(order.get("status"))) {
            throw BizException.conflict("Only DRAFT or APPROVED transfer can be cancelled");
        }
        jdbcTemplate.update("""
                UPDATE aft_part_transfer_order SET status = 'CANCELLED' WHERE tenant_id = ? AND id = ?
                """, current.tenantId(), id);
        auditService.record("WRITE", "AFT_TRANSFER_CANCELLED", "AFT_TRANSFER", id,
                String.valueOf(order.get("transfer_no")), null,
                "Transfer cancelled: " + (reason == null ? "" : reason), "SUCCESS");
        return detail(id);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onApprovalCompleted(ApprovalCompletedEvent event) {
        if (!"AFTER_TRANSFER".equals(event.bizType())) {
            return;
        }
        TenantContext.CurrentUser previous = TenantContext.peek();
        TenantContext.set(new TenantContext.CurrentUser(
                event.tenantId(), 0L, "SYSTEM", event.storeId(),
                List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
        try {
            jdbcTemplate.update("""
                    UPDATE aft_part_transfer_order SET status = ?
                    WHERE tenant_id = ? AND id = ? AND status = 'DRAFT'
                    """, event.approved() ? "APPROVED" : "CANCELLED", event.tenantId(), event.bizId());
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }

    private void requireWarehouse(long tenantId, long storeId, long warehouseId) {
        Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM mst_warehouse
                WHERE tenant_id = ? AND store_id = ? AND id = ? AND status = 'ACTIVE'
                """, Long.class, tenantId, storeId, warehouseId);
        if (count == null || count == 0) {
            throw BizException.notFound("Warehouse not found for store " + storeId);
        }
    }

    private Map<String, Object> requireOrder(TenantContext.CurrentUser current, long id) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT * FROM aft_part_transfer_order
                WHERE tenant_id = ? AND id = ?
                """, current.tenantId(), id);
        if (rows.isEmpty()) {
            throw BizException.notFound("Transfer order not found");
        }
        Map<String, Object> order = rows.getFirst();
        long from = ((Number) order.get("from_store_id")).longValue();
        long to = ((Number) order.get("to_store_id")).longValue();
        if (!current.hasAllTenantScope() && current.currentStoreId() != from && current.currentStoreId() != to) {
            throw BizException.notFound("Transfer order is not in the current store");
        }
        return order;
    }

    private void requireRole(TenantContext.CurrentUser current, String... roles) {
        if (!current.hasAnyRole(roles)) {
            throw BizException.forbidden("Current role cannot perform this action");
        }
    }

    private record PreparedItem(long partSkuId, int qty, long cost, long fromBatchId) {
    }
}
