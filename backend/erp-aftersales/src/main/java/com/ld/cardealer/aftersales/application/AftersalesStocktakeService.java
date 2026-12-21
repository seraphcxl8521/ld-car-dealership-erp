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
import com.ld.cardealer.finance.application.FinancePeriodGuard;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.audit.AuditFieldDiff;
import com.ld.cardealer.infra.security.DistributedLock;
import com.ld.cardealer.infra.security.LockKeys;
import com.ld.cardealer.infra.security.LockSupport;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class AftersalesStocktakeService {

    public record CreateStocktakeRequest(long warehouseId, String scopeType, boolean blind) {
    }

    public record CountLine(long itemId, int countedQty, String remark) {
    }

    public record CountRequest(List<CountLine> items) {
    }

    public record StocktakeView(Map<String, Object> order, List<Map<String, Object>> items) {
    }

    private final JdbcTemplate jdbcTemplate;
    private final AftPartStockMapper stockMapper;
    private final AftPartStockBatchMapper batchMapper;
    private final AftPartStockTxnMapper txnMapper;
    private final ApprovalFacade approvalFacade;
    private final AuditService auditService;
    private final DistributedLock distributedLock;
    private final FinancePeriodGuard financePeriodGuard;

    public AftersalesStocktakeService(JdbcTemplate jdbcTemplate, AftPartStockMapper stockMapper,
                                      AftPartStockBatchMapper batchMapper,
                                      AftPartStockTxnMapper txnMapper,
                                      ApprovalFacade approvalFacade, AuditService auditService,
                                      DistributedLock distributedLock,
                                      FinancePeriodGuard financePeriodGuard) {
        this.jdbcTemplate = jdbcTemplate;
        this.stockMapper = stockMapper;
        this.batchMapper = batchMapper;
        this.txnMapper = txnMapper;
        this.approvalFacade = approvalFacade;
        this.auditService = auditService;
        this.distributedLock = distributedLock;
        this.financePeriodGuard = financePeriodGuard;
    }

    public List<Map<String, Object>> list() {
        TenantContext.CurrentUser current = TenantContext.require();
        return jdbcTemplate.queryForList("""
                SELECT * FROM aft_part_stocktake_order
                WHERE tenant_id = ? AND store_id = ?
                ORDER BY created_at DESC, id DESC
                """, current.tenantId(), current.currentStoreId());
    }

    public StocktakeView detail(long id) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> order = requireOrder(current, id);
        List<Map<String, Object>> items = jdbcTemplate.queryForList("""
                SELECT * FROM aft_part_stocktake_item
                WHERE tenant_id = ? AND stocktake_id = ? ORDER BY id
                """, current.tenantId(), id);
        boolean blindInProgress = Boolean.TRUE.equals(order.get("is_blind"))
                && "IN_PROGRESS".equals(order.get("status"));
        if (blindInProgress) {
            for (Map<String, Object> item : items) {
                item.put("book_qty", null);
            }
        }
        return new StocktakeView(order, items);
    }

    @Transactional
    public StocktakeView create(CreateStocktakeRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "WAREHOUSE_KEEPER", "AFTERSALES_MANAGER");
        String scopeType = request.scopeType() == null ? "FULL" : request.scopeType();
        if (!List.of("FULL", "CATEGORY", "SPOT").contains(scopeType)) {
            throw BizException.badRequest("Unsupported scopeType");
        }
        Long warehouseCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM mst_warehouse
                WHERE tenant_id = ? AND store_id = ? AND id = ? AND status = 'ACTIVE'
                """, Long.class, current.tenantId(), current.currentStoreId(), request.warehouseId());
        if (warehouseCount == null || warehouseCount == 0) {
            throw BizException.notFound("Warehouse not found in the current store");
        }
        DistributedLock.LockHandle lockHandle = distributedLock.tryAcquire(
                LockKeys.stocktakeWarehouse(current.tenantId(), current.currentStoreId(),
                        request.warehouseId()), Duration.ofSeconds(15));
        if (lockHandle == null) {
            throw BizException.conflict("Stocktake is being created by another request; retry later");
        }
        LockSupport.releaseAfterTransaction(lockHandle);
        List<Map<String, Object>> stocks = jdbcTemplate.queryForList("""
                SELECT * FROM aft_part_stock
                WHERE tenant_id = ? AND store_id = ? AND warehouse_id = ?
                ORDER BY part_sku_id
                FOR UPDATE
                """, current.tenantId(), current.currentStoreId(), request.warehouseId());
        if (stocks.isEmpty()) {
            throw BizException.conflict("No stock to count in this warehouse");
        }
        long stocktakeId = IdWorker.getId();
        LocalDateTime now = LocalDateTime.now();
        jdbcTemplate.update("""
                        INSERT INTO aft_part_stocktake_order
                        (id, tenant_id, store_id, stocktake_no, warehouse_id, scope_type, is_blind,
                         total_diff_cost_cents, approval_instance_id, status, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, 0, NULL, 'IN_PROGRESS', ?)
                        """,
                stocktakeId, current.tenantId(), current.currentStoreId(), "ST-" + stocktakeId,
                request.warehouseId(), scopeType, request.blind(), now);
        for (Map<String, Object> stock : stocks) {
            long stockId = ((Number) stock.get("id")).longValue();
            int bookQty = ((Number) stock.get("on_hand_qty")).intValue();
            long skuId = ((Number) stock.get("part_sku_id")).longValue();
            jdbcTemplate.update("""
                            INSERT INTO aft_part_stocktake_item
                            (id, tenant_id, store_id, stocktake_id, part_sku_id, book_qty,
                             counted_qty, diff_qty, diff_cost_cents, remark)
                            VALUES (?, ?, ?, ?, ?, ?, NULL, NULL, NULL, NULL)
                            """,
                    IdWorker.getId(), current.tenantId(), current.currentStoreId(), stocktakeId,
                    skuId, bookQty);
            jdbcTemplate.update("""
                    UPDATE aft_part_stock SET is_frozen = TRUE, version = version + 1
                    WHERE tenant_id = ? AND id = ?
                    """, current.tenantId(), stockId);
        }
        auditService.record("WRITE", "AFT_STOCKTAKE_CREATED", "AFT_STOCKTAKE", stocktakeId,
                "ST-" + stocktakeId, null, "Stocktake created and stock frozen", "SUCCESS");
        return detail(stocktakeId);
    }

    @Transactional
    public StocktakeView count(long id, CountRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "WAREHOUSE_KEEPER", "AFTERSALES_MANAGER");
        Map<String, Object> order = requireOrder(current, id);
        if (!"IN_PROGRESS".equals(order.get("status"))) {
            throw BizException.conflict("Stocktake is not IN_PROGRESS");
        }
        if (request.items() == null || request.items().isEmpty()) {
            throw BizException.badRequest("At least one counted item is required");
        }
        List<AuditFieldDiff> changes = new ArrayList<>();
        for (CountLine line : request.items()) {
            if (line.countedQty() < 0) {
                throw BizException.badRequest("countedQty cannot be negative");
            }
            Map<String, Object> item = jdbcTemplate.queryForMap("""
                    SELECT * FROM aft_part_stocktake_item
                    WHERE tenant_id = ? AND stocktake_id = ? AND id = ?
                    """, current.tenantId(), id, line.itemId());
            int bookQty = ((Number) item.get("book_qty")).intValue();
            int diffQty = line.countedQty() - bookQty;
            long diffCost = estimateDiffCost(current, order, item, diffQty);
            changes.add(AuditFieldDiff.of("item." + line.itemId() + ".countedQty",
                    "盘点项 " + line.itemId() + " 实盘数量", item.get("counted_qty"), line.countedQty()));
            changes.add(AuditFieldDiff.of("item." + line.itemId() + ".diffQty",
                    "盘点项 " + line.itemId() + " 差异数量", item.get("diff_qty"), diffQty));
            jdbcTemplate.update("""
                            UPDATE aft_part_stocktake_item
                            SET counted_qty = ?, diff_qty = ?, diff_cost_cents = ?, remark = ?
                            WHERE tenant_id = ? AND id = ?
                            """,
                    line.countedQty(), diffQty, diffCost, line.remark(), current.tenantId(),
                    line.itemId());
        }
        auditService.record("WRITE", "AFT_STOCKTAKE_COUNTED", "AFT_STOCKTAKE", id,
                String.valueOf(order.get("stocktake_no")), null,
                "Stocktake counted: " + request.items().size() + " item(s)", "SUCCESS", "HIGH", changes);
        return detail(id);
    }

    @Transactional
    public StocktakeView submit(long id) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "WAREHOUSE_KEEPER", "AFTERSALES_MANAGER");
        Map<String, Object> order = requireOrder(current, id);
        if (!"IN_PROGRESS".equals(order.get("status"))) {
            throw BizException.conflict("Stocktake is not IN_PROGRESS");
        }
        Long uncounted = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM aft_part_stocktake_item
                WHERE tenant_id = ? AND stocktake_id = ? AND counted_qty IS NULL
                """, Long.class, current.tenantId(), id);
        if (uncounted != null && uncounted > 0) {
            throw BizException.conflict("All stocktake items must be counted before submission");
        }
        long totalDiffCost = jdbcTemplate.queryForObject("""
                SELECT COALESCE(SUM(diff_cost_cents), 0) FROM aft_part_stocktake_item
                WHERE tenant_id = ? AND stocktake_id = ?
                """, Long.class, current.tenantId(), id);
        ApprovalFacade.ApprovalResult result = approvalFacade.request(
                new ApprovalFacade.ApprovalRequest(
                        "AFTER_STOCKTAKE", id, String.valueOf(order.get("stocktake_no")),
                        "配件盘点 " + order.get("stocktake_no"),
                        "{\"total_diff_cost_cents\":" + totalDiffCost + "}",
                        Map.of("store_id", current.currentStoreId()),
                        "REJECT_PENDING", current.currentStoreId()));
        jdbcTemplate.update("""
                        UPDATE aft_part_stocktake_order
                        SET status = 'PENDING_APPROVAL', approval_instance_id = ?,
                            total_diff_cost_cents = ?
                        WHERE tenant_id = ? AND id = ?
                        """,
                result.instanceId(), totalDiffCost, current.tenantId(), id);
        auditService.record("WRITE", "AFT_STOCKTAKE_SUBMITTED", "AFT_STOCKTAKE", id,
                String.valueOf(order.get("stocktake_no")), null,
                "Stocktake submitted for approval " + result.instanceId(), "SUCCESS");
        return detail(id);
    }

    @Transactional
    public StocktakeView cancel(long id, String reason) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> order = requireOrder(current, id);
        if (!List.of("IN_PROGRESS", "PENDING_APPROVAL").contains(order.get("status"))) {
            throw BizException.conflict("Stocktake cannot be cancelled from " + order.get("status"));
        }
        unfreeze(current, order);
        jdbcTemplate.update("""
                UPDATE aft_part_stocktake_order SET status = 'CANCELLED' WHERE tenant_id = ? AND id = ?
                """, current.tenantId(), id);
        auditService.record("WRITE", "AFT_STOCKTAKE_CANCELLED", "AFT_STOCKTAKE", id,
                String.valueOf(order.get("stocktake_no")), null,
                "Stocktake cancelled: " + (reason == null ? "" : reason), "SUCCESS");
        return detail(id);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onApprovalCompleted(ApprovalCompletedEvent event) {
        if (!"AFTER_STOCKTAKE".equals(event.bizType())) {
            return;
        }
        TenantContext.CurrentUser previous = TenantContext.peek();
        TenantContext.set(new TenantContext.CurrentUser(
                event.tenantId(), 0L, "SYSTEM", event.storeId(),
                List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
        try {
            Map<String, Object> order = jdbcTemplate.queryForMap("""
                    SELECT * FROM aft_part_stocktake_order
                    WHERE tenant_id = ? AND id = ?
                    """, event.tenantId(), event.bizId());
            if (!"PENDING_APPROVAL".equals(order.get("status"))) {
                return;
            }
            if (!event.approved()) {
                unfreezeInternal(event.tenantId(), order);
                jdbcTemplate.update("""
                        UPDATE aft_part_stocktake_order SET status = 'IN_PROGRESS'
                        WHERE tenant_id = ? AND id = ?
                        """, event.tenantId(), event.bizId());
                return;
            }
            applyAdjustment(event.tenantId(), order);
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }

    private void applyAdjustment(long tenantId, Map<String, Object> order) {
        long stocktakeId = ((Number) order.get("id")).longValue();
        long storeId = ((Number) order.get("store_id")).longValue();
        long warehouseId = ((Number) order.get("warehouse_id")).longValue();
        List<Map<String, Object>> items = jdbcTemplate.queryForList("""
                SELECT * FROM aft_part_stocktake_item
                WHERE tenant_id = ? AND stocktake_id = ? ORDER BY id
                """, tenantId, stocktakeId);
        List<DistributedLock.LockHandle> locks = LockSupport.acquireAll(distributedLock,
                items.stream().map(item -> LockKeys.partStockBySku(tenantId, storeId,
                        ((Number) item.get("part_sku_id")).longValue())).toList(), Duration.ofSeconds(15));
        try {
            applyAdjustmentInternal(tenantId, order, items);
        } finally {
            LockSupport.releaseAll(locks);
        }
    }

    private void applyAdjustmentInternal(long tenantId, Map<String, Object> order,
                                         List<Map<String, Object>> items) {
        long stocktakeId = ((Number) order.get("id")).longValue();
        long storeId = ((Number) order.get("store_id")).longValue();
        long warehouseId = ((Number) order.get("warehouse_id")).longValue();
        long totalDiff = 0;
        LocalDateTime now = LocalDateTime.now();
        for (Map<String, Object> item : items) {
            int diffQty = item.get("diff_qty") == null ? 0 : ((Number) item.get("diff_qty")).intValue();
            long skuId = ((Number) item.get("part_sku_id")).longValue();
            AftPartStock stock = requireStock(tenantId, storeId, warehouseId, skuId);
            if (diffQty < 0) {
                int loss = -diffQty;
                long lossCost = fifoLoss(tenantId, storeId, warehouseId, skuId, loss, stocktakeId,
                        order, now);
                stock.setOnHandQty(stock.getOnHandQty() - loss);
                stock.setAvailableQty(stock.getAvailableQty() - loss);
                stock.setTotalCostCents(stock.getTotalCostCents() - lossCost);
                totalDiff += lossCost;
                jdbcTemplate.update("""
                                UPDATE aft_part_stocktake_item SET diff_cost_cents = ?
                                WHERE tenant_id = ? AND id = ?
                                """, lossCost, tenantId, item.get("id"));
            } else if (diffQty > 0) {
                long gainCost = fifoGain(tenantId, storeId, warehouseId, skuId, diffQty, stocktakeId,
                        order, now);
                stock.setOnHandQty(stock.getOnHandQty() + diffQty);
                stock.setAvailableQty(stock.getAvailableQty() + diffQty);
                stock.setTotalCostCents(stock.getTotalCostCents() + gainCost);
                totalDiff -= gainCost;
                jdbcTemplate.update("""
                                UPDATE aft_part_stocktake_item SET diff_cost_cents = ?
                                WHERE tenant_id = ? AND id = ?
                                """, gainCost, tenantId, item.get("id"));
            }
            stock.setIsFrozen(false);
            stock.setVersion(stock.getVersion() + 1);
            stockMapper.updateById(stock);
        }
        jdbcTemplate.update("""
                        UPDATE aft_part_stocktake_order
                        SET status = 'COMPLETED', total_diff_cost_cents = ?, finished_at = ?
                        WHERE tenant_id = ? AND id = ?
                        """,
                totalDiff, now, tenantId, stocktakeId);
        auditService.record("WRITE", "AFT_STOCKTAKE_COMPLETED", "AFT_STOCKTAKE", stocktakeId,
                String.valueOf(order.get("stocktake_no")), null,
                "Stocktake completed with diff cost " + totalDiff, "SUCCESS");
    }

    private long fifoLoss(long tenantId, long storeId, long warehouseId, long skuId, int qty,
                          long stocktakeId, Map<String, Object> order, LocalDateTime now) {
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
                tenantId, storeId, warehouseId, skuId);
        int remaining = qty;
        long cost = 0;
        for (AftPartStockBatch batch : batches) {
            if (remaining == 0) {
                break;
            }
            int take = Math.min(remaining, batch.getRemainingQty());
            int balance = batch.getRemainingQty() - take;
            batch.setRemainingQty(balance);
            batchMapper.updateById(batch);
            long lineCost = take * batch.getUnitCostCents();
            cost += lineCost;
            writeTxn(tenantId, storeId, warehouseId, skuId, batch.getId(), "STOCK_ADJUST", "OUT",
                    take, batch.getUnitCostCents(), lineCost, balance, stocktakeId, order, now);
            remaining -= take;
        }
        if (remaining > 0) {
            throw BizException.conflict("Insufficient FIFO batch quantity for stocktake loss");
        }
        return cost;
    }

    private long fifoGain(long tenantId, long storeId, long warehouseId, long skuId, int qty,
                          long stocktakeId, Map<String, Object> order, LocalDateTime now) {
        List<Map<String, Object>> latest = jdbcTemplate.queryForList("""
                SELECT unit_cost_cents FROM aft_part_stock_batch
                WHERE tenant_id = ? AND store_id = ? AND warehouse_id = ? AND part_sku_id = ?
                ORDER BY received_at DESC, id DESC LIMIT 1
                """, tenantId, storeId, warehouseId, skuId);
        long unitCost;
        if (latest.isEmpty()) {
            List<Long> refCosts = jdbcTemplate.queryForList("""
                    SELECT ref_cost_cents FROM mst_part_sku WHERE tenant_id = ? AND id = ?
                    """, Long.class, tenantId, skuId);
            if (refCosts.isEmpty() || refCosts.getFirst() == null) {
                throw BizException.conflict("No historical batch or reference cost for stocktake gain of SKU " + skuId);
            }
            unitCost = refCosts.getFirst();
        } else {
            unitCost = ((Number) latest.getFirst().get("unit_cost_cents")).longValue();
        }
        long totalCost = unitCost * qty;
        AftPartStockBatch batch = new AftPartStockBatch();
        batch.setId(IdWorker.getId());
        batch.setTenantId(tenantId);
        batch.setStoreId(storeId);
        batch.setWarehouseId(warehouseId);
        batch.setPartSkuId(skuId);
        batch.setBatchNo("ST-ADJ-" + stocktakeId + "-" + skuId);
        batch.setSourceType("ADJUST_IN");
        batch.setSourceBizId(stocktakeId);
        batch.setInitialQty(qty);
        batch.setRemainingQty(qty);
        batch.setUnitCostCents(unitCost);
        batch.setReceivedAt(now);
        batch.setCreatedAt(now);
        batchMapper.insert(batch);
        writeTxn(tenantId, storeId, warehouseId, skuId, batch.getId(), "STOCK_ADJUST", "IN",
                qty, unitCost, totalCost, qty, stocktakeId, order, now);
        return totalCost;
    }

    private void writeTxn(long tenantId, long storeId, long warehouseId, long skuId, long batchId,
                          String txnType, String direction, int qty, long unitCost, long totalCost,
                          int balance, long stocktakeId, Map<String, Object> order, LocalDateTime now) {
        AftPartStockTxn txn = new AftPartStockTxn();
        txn.setId(IdWorker.getId());
        txn.setTenantId(tenantId);
        txn.setStoreId(storeId);
        txn.setWarehouseId(warehouseId);
        txn.setPartSkuId(skuId);
        txn.setBatchId(batchId);
        txn.setTxnType(txnType);
        txn.setDirection(direction);
        txn.setQty(qty);
        txn.setUnitCostCents(unitCost);
        txn.setTotalCostCents(totalCost);
        txn.setBalanceAfterQty(balance);
        txn.setBizType("PART_STOCKTAKE");
        txn.setBizId(stocktakeId);
        txn.setBizNo(String.valueOf(order.get("stocktake_no")));
        txn.setCreatedAt(now);
        txnMapper.insert(txn);
    }

    private long estimateDiffCost(TenantContext.CurrentUser current, Map<String, Object> order,
                                  Map<String, Object> item, int diffQty) {
        if (diffQty == 0) {
            return 0;
        }
        long skuId = ((Number) item.get("part_sku_id")).longValue();
        long warehouseId = ((Number) order.get("warehouse_id")).longValue();
        List<Map<String, Object>> latest = jdbcTemplate.queryForList("""
                SELECT unit_cost_cents FROM aft_part_stock_batch
                WHERE tenant_id = ? AND store_id = ? AND warehouse_id = ? AND part_sku_id = ?
                ORDER BY received_at DESC, id DESC LIMIT 1
                """, current.tenantId(), current.currentStoreId(), warehouseId, skuId);
        long unitCost;
        if (latest.isEmpty()) {
            List<Long> refCosts = jdbcTemplate.queryForList("""
                    SELECT ref_cost_cents FROM mst_part_sku WHERE tenant_id = ? AND id = ?
                    """, Long.class, current.tenantId(), skuId);
            unitCost = refCosts.isEmpty() || refCosts.getFirst() == null ? 0 : refCosts.getFirst();
        } else {
            unitCost = ((Number) latest.getFirst().get("unit_cost_cents")).longValue();
        }
        return Math.abs((long) diffQty * unitCost);
    }

    private void unfreeze(TenantContext.CurrentUser current, Map<String, Object> order) {
        unfreezeInternal(current.tenantId(), order);
    }

    private void unfreezeInternal(long tenantId, Map<String, Object> order) {
        jdbcTemplate.update("""
                UPDATE aft_part_stock SET is_frozen = FALSE, version = version + 1
                WHERE tenant_id = ? AND store_id = ? AND warehouse_id = ?
                """, tenantId, order.get("store_id"), order.get("warehouse_id"));
    }

    private AftPartStock requireStock(long tenantId, long storeId, long warehouseId, long skuId) {
        return jdbcTemplate.queryForObject("""
                SELECT * FROM aft_part_stock
                WHERE tenant_id = ? AND store_id = ? AND warehouse_id = ? AND part_sku_id = ?
                FOR UPDATE
                """,
                (rs, rowNum) -> {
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
                    stock.setIsFrozen(rs.getBoolean("is_frozen"));
                    stock.setVersion(rs.getInt("version"));
                    return stock;
                },
                tenantId, storeId, warehouseId, skuId);
    }

    private Map<String, Object> requireOrder(TenantContext.CurrentUser current, long id) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT * FROM aft_part_stocktake_order
                WHERE tenant_id = ? AND id = ?
                """, current.tenantId(), id);
        if (rows.isEmpty() || (!current.hasAllTenantScope()
                && ((Number) rows.getFirst().get("store_id")).longValue() != current.currentStoreId())) {
            throw BizException.notFound("Stocktake order not found in the current store");
        }
        return rows.getFirst();
    }

    private void requireRole(TenantContext.CurrentUser current, String... roles) {
        if (!current.hasAnyRole(roles)) {
            throw BizException.forbidden("Current role cannot perform this action");
        }
    }
}
