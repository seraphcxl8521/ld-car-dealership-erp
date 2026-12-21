package com.ld.cardealer.aftersales.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.aftersales.domain.AftPartStock;
import com.ld.cardealer.aftersales.domain.AftPartStockBatch;
import com.ld.cardealer.aftersales.domain.AftPartStockTxn;
import com.ld.cardealer.aftersales.domain.AftWorkOrder;
import com.ld.cardealer.aftersales.domain.AftWorkOrderPart;
import com.ld.cardealer.aftersales.infrastructure.AftPartStockBatchMapper;
import com.ld.cardealer.aftersales.infrastructure.AftPartStockMapper;
import com.ld.cardealer.aftersales.infrastructure.AftPartStockTxnMapper;
import com.ld.cardealer.aftersales.infrastructure.AftWorkOrderMapper;
import com.ld.cardealer.aftersales.infrastructure.AftWorkOrderPartMapper;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.finance.application.FinancePeriodGuard;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.security.DistributedLock;
import com.ld.cardealer.infra.security.LockKeys;
import com.ld.cardealer.infra.security.LockSupport;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class AftersalesInventoryService {

    public record StockView(long stockId, long warehouseId, long partSkuId, int onHandQty,
                           int availableQty, Long totalCostCents, String partCode, String partName) {
    }

    public record BatchView(long batchId, String batchNo, int remainingQty, Long unitCostCents,
                            String sourceType, LocalDateTime receivedAt) {
    }

    public record IssueLine(long partLineId, int qty) {
    }

    public record ReturnLine(long partLineId, int qty) {
    }

    private final AftPartStockMapper stockMapper;
    private final AftPartStockBatchMapper batchMapper;
    private final AftPartStockTxnMapper txnMapper;
    private final AftWorkOrderMapper workOrderMapper;
    private final AftWorkOrderPartMapper partMapper;
    private final JdbcTemplate jdbcTemplate;
    private final AuditService auditService;
    private final DistributedLock distributedLock;
    private final FinancePeriodGuard financePeriodGuard;

    public AftersalesInventoryService(AftPartStockMapper stockMapper, AftPartStockBatchMapper batchMapper,
                                      AftPartStockTxnMapper txnMapper, AftWorkOrderMapper workOrderMapper,
                                      AftWorkOrderPartMapper partMapper, JdbcTemplate jdbcTemplate,
                                      AuditService auditService, DistributedLock distributedLock,
                                      FinancePeriodGuard financePeriodGuard) {
        this.stockMapper = stockMapper;
        this.batchMapper = batchMapper;
        this.txnMapper = txnMapper;
        this.workOrderMapper = workOrderMapper;
        this.partMapper = partMapper;
        this.jdbcTemplate = jdbcTemplate;
        this.auditService = auditService;
        this.distributedLock = distributedLock;
        this.financePeriodGuard = financePeriodGuard;
    }

    public List<StockView> listStock() {
        TenantContext.CurrentUser current = TenantContext.require();
        boolean canViewCost = current.canViewPartCost();
        return jdbcTemplate.query("""
                        SELECT s.id, s.warehouse_id, s.part_sku_id, s.on_hand_qty, s.available_qty,
                               s.total_cost_cents, k.sku_code, k.sku_name
                        FROM aft_part_stock s
                        JOIN mst_part_sku k ON k.id = s.part_sku_id AND k.tenant_id = s.tenant_id
                        WHERE s.tenant_id = ? AND s.store_id = ?
                        ORDER BY s.part_sku_id
                        """,
                (rs, rowNum) -> new StockView(
                        rs.getLong("id"), rs.getLong("warehouse_id"), rs.getLong("part_sku_id"),
                        rs.getInt("on_hand_qty"), rs.getInt("available_qty"),
                        canViewCost ? rs.getLong("total_cost_cents") : null,
                        rs.getString("sku_code"), rs.getString("sku_name")),
                current.tenantId(), current.currentStoreId());
    }

    public List<BatchView> listBatches(long partSkuId) {
        TenantContext.CurrentUser current = TenantContext.require();
        boolean canViewCost = current.canViewPartCost();
        return jdbcTemplate.query("""
                        SELECT id, batch_no, remaining_qty, unit_cost_cents, source_type, received_at
                        FROM aft_part_stock_batch
                        WHERE tenant_id = ? AND store_id = ? AND part_sku_id = ? AND remaining_qty > 0
                        ORDER BY received_at ASC, id ASC
                        """,
                (rs, rowNum) -> new BatchView(
                        rs.getLong("id"), rs.getString("batch_no"), rs.getInt("remaining_qty"),
                        canViewCost ? rs.getLong("unit_cost_cents") : null,
                        rs.getString("source_type"),
                        rs.getTimestamp("received_at").toLocalDateTime()),
                current.tenantId(), current.currentStoreId(), partSkuId);
    }

    public List<Map<String, Object>> listTxn(long woId) {
        TenantContext.CurrentUser current = TenantContext.require();
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT id, batch_id, txn_type, direction, qty, unit_cost_cents, total_cost_cents,
                       balance_after_qty, biz_line_id, ref_txn_id, biz_no, created_at
                FROM aft_part_stock_txn
                WHERE tenant_id = ? AND store_id = ? AND biz_type = 'WORK_ORDER' AND biz_id = ?
                ORDER BY created_at ASC, id ASC
                """, current.tenantId(), current.currentStoreId(), woId);
        if (!current.canViewPartCost()) {
            for (Map<String, Object> row : rows) {
                row.put("unit_cost_cents", null);
                row.put("total_cost_cents", null);
            }
        }
        return rows;
    }

    @Transactional
    public void issue(long woId, List<IssueLine> lines) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "WAREHOUSE_KEEPER")) {
            throw BizException.forbidden("Current role cannot issue parts");
        }
        if (lines == null || lines.isEmpty()) {
            throw BizException.badRequest("At least one issue line is required");
        }
        financePeriodGuard.requireOpen(current.currentStoreId(), YearMonth.now().toString());
        AftWorkOrder wo = requireWorkOrder(current, woId);
        if (!List.of("DISPATCHED", "IN_REPAIR").contains(wo.getStatus())) {
            throw BizException.conflict("Parts can only be issued for DISPATCHED or IN_REPAIR work orders");
        }
        List<DistributedLock.LockHandle> locks = LockSupport.acquireAll(distributedLock,
                lines.stream().map(line -> {
                    AftWorkOrderPart part = partMapper.selectById(line.partLineId());
                    if (part == null || !part.getWoId().equals(woId)
                            || !part.getTenantId().equals(current.tenantId())) {
                        throw BizException.notFound("Work order part line not found");
                    }
                    return LockKeys.partStockBySku(current.tenantId(), current.currentStoreId(),
                            part.getPartSkuId());
                }).toList(), Duration.ofSeconds(15));
        LockSupport.releaseAllAfterTransaction(locks);
        for (IssueLine line : lines) {
            if (line.qty() <= 0) {
                throw BizException.badRequest("Issue quantity must be positive");
            }
            AftWorkOrderPart part = partMapper.selectById(line.partLineId());
            if (part == null || !part.getWoId().equals(woId)
                    || !part.getTenantId().equals(current.tenantId())) {
                throw BizException.notFound("Work order part line not found");
            }
            if (Boolean.TRUE.equals(part.getIsAddendum()) && !Boolean.TRUE.equals(part.getAddendumConfirmed())) {
                throw BizException.conflict("Addendum parts require customer confirmation before issue");
            }
            int outstanding = part.getReqQty() - part.getIssuedQty() + part.getReturnedQty();
            if (line.qty() > outstanding) {
                throw BizException.badRequest("Issue quantity exceeds requested quantity");
            }
            requireAuthorizedPart(current, part.getPartSkuId());
            fifoIssue(current, wo, part, line.qty());
        }
        auditService.record("WRITE", "WO_PARTS_ISSUED", "WORK_ORDER", woId, wo.getWoNo(), wo.getVin(),
                "Issued " + lines.size() + " part line(s)", "SUCCESS");
    }

    private void fifoIssue(TenantContext.CurrentUser current, AftWorkOrder wo,
                           AftWorkOrderPart part, int qty) {
        List<AftPartStock> stocks = jdbcTemplate.query("""
                        SELECT * FROM aft_part_stock
                        WHERE tenant_id = ? AND store_id = ? AND part_sku_id = ?
                        ORDER BY id
                        FOR UPDATE
                        """,
                (rs, rowNum) -> mapStock(rs),
                current.tenantId(), current.currentStoreId(), part.getPartSkuId());
        AftPartStock stock = stocks.stream().filter(s -> s.getAvailableQty() >= qty)
                .findFirst().orElseThrow(() -> BizException.conflict(
                        "Insufficient part stock for SKU " + part.getPartSkuId() + ": no negative stock allowed"));
        if (Boolean.TRUE.equals(stock.getIsFrozen())) {
            throw BizException.conflict("Stock is frozen for stocktake");
        }
        List<AftPartStockBatch> batches = jdbcTemplate.query("""
                        SELECT * FROM aft_part_stock_batch
                        WHERE tenant_id = ? AND store_id = ? AND warehouse_id = ? AND part_sku_id = ?
                          AND remaining_qty > 0
                        ORDER BY received_at ASC, id ASC
                        FOR UPDATE
                        """,
                (rs, rowNum) -> mapBatch(rs),
                current.tenantId(), current.currentStoreId(), stock.getWarehouseId(), part.getPartSkuId());
        int availableInBatches = batches.stream().mapToInt(AftPartStockBatch::getRemainingQty).sum();
        if (availableInBatches < qty) {
            throw BizException.conflict("Insufficient FIFO batch quantity: no negative stock allowed");
        }
        int remaining = qty;
        long cost = 0;
        String bizNo = wo.getWoNo();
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
            AftPartStockTxn txn = new AftPartStockTxn();
            txn.setId(IdWorker.getId());
            txn.setTenantId(current.tenantId());
            txn.setStoreId(current.currentStoreId());
            txn.setWarehouseId(stock.getWarehouseId());
            txn.setPartSkuId(part.getPartSkuId());
            txn.setBatchId(batch.getId());
            txn.setTxnType("WO_ISSUE");
            txn.setDirection("OUT");
            txn.setQty(take);
            txn.setUnitCostCents(batch.getUnitCostCents());
            txn.setTotalCostCents(lineCost);
            txn.setBalanceAfterQty(balance);
            txn.setBizType("WORK_ORDER");
            txn.setBizId(wo.getId());
            txn.setBizLineId(part.getId());
            txn.setBizNo(bizNo);
            txn.setCreatedAt(LocalDateTime.now());
            txnMapper.insert(txn);
            remaining -= take;
        }
        int newOnHand = stock.getOnHandQty() - qty;
        int newAvailable = stock.getAvailableQty() - qty;
        stock.setOnHandQty(newOnHand);
        stock.setAvailableQty(newAvailable);
        stock.setTotalCostCents(stock.getTotalCostCents() - cost);
        stock.setLastOutboundAt(LocalDateTime.now());
        stock.setVersion(stock.getVersion() + 1);
        stockMapper.updateById(stock);
        part.setIssuedQty(part.getIssuedQty() + qty);
        part.setFifoCostTotalCents((part.getFifoCostTotalCents() == null ? 0 : part.getFifoCostTotalCents()) + cost);
        partMapper.updateById(part);
    }

    @Transactional
    public void returnParts(long woId, List<ReturnLine> lines) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "WAREHOUSE_KEEPER")) {
            throw BizException.forbidden("Current role cannot return parts");
        }
        if (lines == null || lines.isEmpty()) {
            throw BizException.badRequest("At least one return line is required");
        }
        financePeriodGuard.requireOpen(current.currentStoreId(), YearMonth.now().toString());
        AftWorkOrder wo = requireWorkOrder(current, woId);
        if (!List.of("DISPATCHED", "IN_REPAIR", "QC_PASSED").contains(wo.getStatus())) {
            throw BizException.conflict("Parts can only be returned before settlement");
        }
        List<DistributedLock.LockHandle> locks = LockSupport.acquireAll(distributedLock,
                lines.stream().map(line -> {
                    AftWorkOrderPart part = partMapper.selectById(line.partLineId());
                    if (part == null || !part.getWoId().equals(woId)
                            || !part.getTenantId().equals(current.tenantId())) {
                        throw BizException.notFound("Work order part line not found");
                    }
                    return LockKeys.partStockBySku(current.tenantId(), current.currentStoreId(),
                            part.getPartSkuId());
                }).toList(), Duration.ofSeconds(15));
        LockSupport.releaseAllAfterTransaction(locks);
        for (ReturnLine line : lines) {
            if (line.qty() <= 0) {
                throw BizException.badRequest("Return quantity must be positive");
            }
            AftWorkOrderPart part = partMapper.selectById(line.partLineId());
            if (part == null || !part.getWoId().equals(woId)
                    || !part.getTenantId().equals(current.tenantId())) {
                throw BizException.notFound("Work order part line not found");
            }
            int outstanding = part.getIssuedQty() - part.getReturnedQty();
            if (line.qty() > outstanding) {
                throw BizException.badRequest("Return quantity exceeds issued quantity");
            }
            returnFifo(current, wo, part, line.qty());
        }
        auditService.record("WRITE", "WO_PARTS_RETURNED", "WORK_ORDER", woId, wo.getWoNo(), wo.getVin(),
                "Returned " + lines.size() + " part line(s)", "SUCCESS");
    }

    private void returnFifo(TenantContext.CurrentUser current, AftWorkOrder wo,
                            AftWorkOrderPart part, int qty) {
        List<AftPartStockTxn> issueTxns = jdbcTemplate.query("""
                        SELECT * FROM aft_part_stock_txn
                        WHERE tenant_id = ? AND store_id = ? AND biz_type = 'WORK_ORDER' AND biz_id = ?
                          AND biz_line_id = ? AND txn_type = 'WO_ISSUE'
                        ORDER BY created_at DESC, id DESC
                        """,
                (rs, rowNum) -> mapTxn(rs),
                current.tenantId(), current.currentStoreId(), wo.getId(), part.getId());
        Map<Long, Integer> remainingByTxn = new LinkedHashMap<>();
        for (AftPartStockTxn txn : issueTxns) {
            remainingByTxn.put(txn.getId(), txn.getQty());
        }
        List<AftPartStockTxn> existingReturns = jdbcTemplate.query("""
                        SELECT * FROM aft_part_stock_txn
                        WHERE tenant_id = ? AND store_id = ? AND biz_type = 'WORK_ORDER' AND biz_id = ?
                          AND biz_line_id = ? AND txn_type = 'WO_RETURN'
                        ORDER BY created_at DESC, id DESC
                        """,
                (rs, rowNum) -> mapTxn(rs),
                current.tenantId(), current.currentStoreId(), wo.getId(), part.getId());
        for (AftPartStockTxn ret : existingReturns) {
            if (ret.getRefTxnId() != null && remainingByTxn.containsKey(ret.getRefTxnId())) {
                remainingByTxn.put(ret.getRefTxnId(),
                        remainingByTxn.get(ret.getRefTxnId()) - ret.getQty());
            }
        }
        AftPartStock stock = jdbcTemplate.queryForObject("""
                        SELECT * FROM aft_part_stock
                        WHERE tenant_id = ? AND store_id = ? AND part_sku_id = ?
                        ORDER BY id LIMIT 1
                        FOR UPDATE
                        """,
                (rs, rowNum) -> mapStock(rs),
                current.tenantId(), current.currentStoreId(), part.getPartSkuId());
        int toReturn = qty;
        long cost = 0;
        for (AftPartStockTxn txn : issueTxns) {
            if (toReturn == 0) {
                break;
            }
            int available = remainingByTxn.getOrDefault(txn.getId(), 0);
            if (available <= 0) {
                continue;
            }
            int take = Math.min(toReturn, available);
            AftPartStockBatch batch = batchMapper.selectById(txn.getBatchId());
            if (batch == null || !batch.getTenantId().equals(current.tenantId())) {
                throw BizException.conflict("Original FIFO batch not found");
            }
            int balance = batch.getRemainingQty() + take;
            batch.setRemainingQty(balance);
            batchMapper.updateById(batch);
            long lineCost = take * txn.getUnitCostCents();
            cost += lineCost;
            AftPartStockTxn ret = new AftPartStockTxn();
            ret.setId(IdWorker.getId());
            ret.setTenantId(current.tenantId());
            ret.setStoreId(current.currentStoreId());
            ret.setWarehouseId(stock.getWarehouseId());
            ret.setPartSkuId(part.getPartSkuId());
            ret.setBatchId(batch.getId());
            ret.setTxnType("WO_RETURN");
            ret.setDirection("IN");
            ret.setQty(take);
            ret.setUnitCostCents(txn.getUnitCostCents());
            ret.setTotalCostCents(lineCost);
            ret.setBalanceAfterQty(balance);
            ret.setBizType("WORK_ORDER");
            ret.setBizId(wo.getId());
            ret.setBizLineId(part.getId());
            ret.setRefTxnId(txn.getId());
            ret.setBizNo(wo.getWoNo());
            ret.setCreatedAt(LocalDateTime.now());
            txnMapper.insert(ret);
            remainingByTxn.put(txn.getId(), available - take);
            toReturn -= take;
        }
        if (toReturn > 0) {
            throw BizException.conflict("Return exceeds remaining issued quantities");
        }
        stock.setOnHandQty(stock.getOnHandQty() + qty);
        stock.setAvailableQty(stock.getAvailableQty() + qty);
        stock.setTotalCostCents(stock.getTotalCostCents() + cost);
        stock.setVersion(stock.getVersion() + 1);
        stockMapper.updateById(stock);
        part.setReturnedQty(part.getReturnedQty() + qty);
        part.setFifoCostTotalCents(part.getFifoCostTotalCents() - cost);
        partMapper.updateById(part);
    }

    private void requireAuthorizedPart(TenantContext.CurrentUser current, long partSkuId) {
        Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM mst_part_sku k
                JOIN mst_part_spu p ON p.id = k.spu_id AND p.tenant_id = k.tenant_id
                JOIN sys_store_brand b ON b.brand_id = p.brand_id AND b.tenant_id = k.tenant_id
                WHERE k.tenant_id = ? AND k.id = ? AND b.store_id = ? AND b.status = 'ACTIVE'
                """, Long.class, current.tenantId(), partSkuId, current.currentStoreId());
        if (count == null || count == 0) {
            throw BizException.forbidden("Store is not authorized for this part brand");
        }
    }

    private AftWorkOrder requireWorkOrder(TenantContext.CurrentUser current, long woId) {
        AftWorkOrder wo = workOrderMapper.selectById(woId);
        if (wo == null || !wo.getTenantId().equals(current.tenantId())
                || !wo.getStoreId().equals(current.currentStoreId())) {
            throw BizException.notFound("Work order not found in the current store");
        }
        return wo;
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

    private AftPartStockBatch mapBatch(java.sql.ResultSet rs) throws java.sql.SQLException {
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
    }

    private AftPartStockTxn mapTxn(java.sql.ResultSet rs) throws java.sql.SQLException {
        AftPartStockTxn txn = new AftPartStockTxn();
        txn.setId(rs.getLong("id"));
        txn.setTenantId(rs.getLong("tenant_id"));
        txn.setStoreId(rs.getLong("store_id"));
        txn.setWarehouseId(rs.getLong("warehouse_id"));
        txn.setPartSkuId(rs.getLong("part_sku_id"));
        txn.setBatchId(rs.getLong("batch_id"));
        txn.setTxnType(rs.getString("txn_type"));
        txn.setDirection(rs.getString("direction"));
        txn.setQty(rs.getInt("qty"));
        txn.setUnitCostCents(rs.getLong("unit_cost_cents"));
        txn.setTotalCostCents(rs.getLong("total_cost_cents"));
        txn.setBalanceAfterQty(rs.getInt("balance_after_qty"));
        txn.setBizType(rs.getString("biz_type"));
        txn.setBizId(rs.getLong("biz_id"));
        txn.setBizLineId(rs.getObject("biz_line_id", Long.class));
        txn.setRefTxnId(rs.getObject("ref_txn_id", Long.class));
        txn.setBizNo(rs.getString("biz_no"));
        return txn;
    }
}
