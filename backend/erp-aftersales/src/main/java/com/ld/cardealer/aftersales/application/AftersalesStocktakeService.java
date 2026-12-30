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
import com.ld.cardealer.aftersales.infrastructure.AftersalesDocumentQueryMapper;
import com.ld.cardealer.aftersales.infrastructure.AftersalesQueryMapper;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.CsvExportWriter;
import com.ld.cardealer.common.DocumentSort;
import com.ld.cardealer.common.DocumentTimeQuery;
import com.ld.cardealer.common.PageRequest;
import com.ld.cardealer.common.PageResult;
import com.ld.cardealer.finance.application.FinancePeriodGuard;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.audit.AuditFieldDiff;
import com.ld.cardealer.infra.export.DocumentExportService;
import com.ld.cardealer.infra.port.PartCatalogQuery;
import com.ld.cardealer.infra.security.DistributedLock;
import com.ld.cardealer.infra.security.LockKeys;
import com.ld.cardealer.infra.security.LockSupport;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
public class AftersalesStocktakeService {

    public static final java.util.Map<String, DocumentTimeQuery.Field> TIME_FIELDS = java.util.Map.of(
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME),
            "stocktakeDate", new DocumentTimeQuery.Field("stocktakeDate",
                    "stocktake_date", DocumentTimeQuery.Kind.DATE),
            "completedAt", new DocumentTimeQuery.Field("completedAt", "completed_at", DocumentTimeQuery.Kind.DATETIME));
    private static final Set<String> SORT_FIELDS = Set.of(
            "stocktake_no", "scope_type", "warehouse_id", "total_diff_cost_cents", "status");
    private static final Set<String> STATUSES = Set.of(
            "IN_PROGRESS", "PENDING_APPROVAL", "COMPLETED", "CANCELLED");
    private static final List<String> EXPORT_HEADERS = List.of(
            "盘点单号", "仓库", "盘点范围", "是否盲盘", "状态", "差异成本(元)",
            "盘点基准日", "创建时间", "完成时间", "审批通过时间");

    public record CreateStocktakeRequest(long warehouseId, String scopeType, boolean blind,
                                         LocalDate stocktakeDate) {
        public CreateStocktakeRequest(long warehouseId, String scopeType, boolean blind) {
            this(warehouseId, scopeType, blind, null);
        }
    }

    public record CountLine(long itemId, int countedQty, String remark) {
    }

    public record CountRequest(List<CountLine> items) {
    }

    public record StocktakeView(Map<String, Object> order, List<Map<String, Object>> items) {
    }

    private final AftersalesQueryMapper queryMapper;
    private final AftersalesDocumentQueryMapper documentQueryMapper;
    private final DocumentExportService documentExportService;
    private final PartCatalogQuery partCatalogQuery;
    private final AftPartStockMapper stockMapper;
    private final AftPartStockBatchMapper batchMapper;
    private final AftPartStockTxnMapper txnMapper;
    private final ApprovalFacade approvalFacade;
    private final AuditService auditService;
    private final DistributedLock distributedLock;
    private final FinancePeriodGuard financePeriodGuard;

    public AftersalesStocktakeService(AftersalesQueryMapper queryMapper,
                                      AftersalesDocumentQueryMapper documentQueryMapper,
                                      DocumentExportService documentExportService,
                                      PartCatalogQuery partCatalogQuery,
                                      AftPartStockMapper stockMapper,
                                      AftPartStockBatchMapper batchMapper,
                                      AftPartStockTxnMapper txnMapper,
                                      ApprovalFacade approvalFacade, AuditService auditService,
                                      DistributedLock distributedLock,
                                      FinancePeriodGuard financePeriodGuard) {
        this.queryMapper = queryMapper;
        this.documentQueryMapper = documentQueryMapper;
        this.documentExportService = documentExportService;
        this.partCatalogQuery = partCatalogQuery;
        this.stockMapper = stockMapper;
        this.batchMapper = batchMapper;
        this.txnMapper = txnMapper;
        this.approvalFacade = approvalFacade;
        this.auditService = auditService;
        this.distributedLock = distributedLock;
        this.financePeriodGuard = financePeriodGuard;
    }

    public PageResult<Map<String, Object>> list(AftersalesDocumentQuery request) {
        TenantContext.CurrentUser current = TenantContext.require();
        List<String> statuses = PageRequest.parseStatuses(request.status(), STATUSES).stream().toList();
        AftersalesDocumentQuery.TimeWindow window = AftersalesDocumentQuery.TimeWindow.resolve(
                request.timeField(), request.startDate(), request.endDate(), TIME_FIELDS);
        String likeKeyword = request.likeKeyword();
        DocumentSort.Spec sort = DocumentSort.resolve(request.sortField(), request.sortOrder(), SORT_FIELDS);
        String sortField = DocumentSort.field(sort);
        boolean sortAsc = DocumentSort.asc(sort);
        boolean withTotal = request.withTotal() == null || request.withTotal();
        long total = withTotal
                ? Objects.requireNonNullElse(documentQueryMapper.countStocktakes(
                        current.tenantId(), current.currentStoreId(), statuses, likeKeyword,
                        window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                        window.dateStart("stocktakeDate"), window.dateEnd("stocktakeDate"),
                        window.dateTimeStart("completedAt"), window.dateTimeEnd("completedAt")), 0L)
                : 0L;
        List<Map<String, Object>> rows = documentQueryMapper.listStocktakes(
                current.tenantId(), current.currentStoreId(), statuses, likeKeyword,
                window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                window.dateStart("stocktakeDate"), window.dateEnd("stocktakeDate"),
                window.dateTimeStart("completedAt"), window.dateTimeEnd("completedAt"),
                request.page().size(), request.page().offset(), sortField, sortAsc);
        return PageResult.of(rows, total, request.page().page(), request.page().size());
    }

    public ResponseEntity<StreamingResponseBody> export(AftersalesDocumentQuery request) {
        TenantContext.CurrentUser current = TenantContext.require();
        List<String> statuses = PageRequest.parseStatuses(request.status(), STATUSES).stream().toList();
        AftersalesDocumentQuery.TimeWindow window = AftersalesDocumentQuery.TimeWindow.resolve(
                request.timeField(), request.startDate(), request.endDate(), TIME_FIELDS);
        String likeKeyword = request.likeKeyword();
        DocumentSort.Spec sort = DocumentSort.resolve(request.sortField(), request.sortOrder(), SORT_FIELDS);
        String sortField = DocumentSort.field(sort);
        boolean sortAsc = DocumentSort.asc(sort);
        Map<String, Object> filters = new LinkedHashMap<>();
        filters.put("status", request.status());
        filters.put("keyword", request.keyword());
        filters.put("timeField", request.timeField());
        filters.put("startDate", request.startDate());
        filters.put("endDate", request.endDate());
        return documentExportService.export(
                "AFTERSALES", "AFT_PART_STOCKTAKE_ORDER", "aft_stocktakes", filters, EXPORT_HEADERS,
                this::stocktakeCsvRow,
                () -> Objects.requireNonNullElse(documentQueryMapper.countStocktakes(
                        current.tenantId(), current.currentStoreId(), statuses, likeKeyword,
                        window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                        window.dateStart("stocktakeDate"), window.dateEnd("stocktakeDate"),
                        window.dateTimeStart("completedAt"), window.dateTimeEnd("completedAt")), 0L),
                (page, size) -> documentQueryMapper.listStocktakes(
                        current.tenantId(), current.currentStoreId(), statuses, likeKeyword,
                        window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                        window.dateStart("stocktakeDate"), window.dateEnd("stocktakeDate"),
                        window.dateTimeStart("completedAt"), window.dateTimeEnd("completedAt"),
                        size, (long) (page - 1) * size, sortField, sortAsc));
    }

    private List<?> stocktakeCsvRow(Map<String, Object> row) {
        List<Object> cells = new ArrayList<>();
        cells.add(nullToEmpty(row.get("stocktake_no")));
        cells.add(nullToEmpty(row.get("warehouse_id")));
        cells.add(nullToEmpty(row.get("scope_type")));
        cells.add(Boolean.TRUE.equals(row.get("is_blind")) ? "是" : "否");
        cells.add(nullToEmpty(row.get("status")));
        cells.add(CsvExportWriter.formatCents(toLongOrNull(row.get("total_diff_cost_cents"))));
        cells.add(nullToEmpty(row.get("stocktake_date")));
        cells.add(nullToEmpty(row.get("created_at")));
        cells.add(nullToEmpty(row.get("completed_at")));
        cells.add(nullToEmpty(row.get("approved_at")));
        return cells;
    }

    private static String nullToEmpty(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static Long toLongOrNull(Object value) {
        if (value == null) {
            return null;
        }
        return value instanceof Number number ? number.longValue() : Long.parseLong(String.valueOf(value));
    }

    public StocktakeView detail(long id) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> order = requireOrder(current, id);
        List<Map<String, Object>> items = queryMapper.listStocktakeItems(current.tenantId(), id);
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
        if (!partCatalogQuery.warehouseExists(
                current.tenantId(), current.currentStoreId(), request.warehouseId())) {
            throw BizException.notFound("Warehouse not found in the current store");
        }
        DistributedLock.LockHandle lockHandle = distributedLock.tryAcquire(
                LockKeys.stocktakeWarehouse(current.tenantId(), current.currentStoreId(),
                        request.warehouseId()), Duration.ofSeconds(15));
        if (lockHandle == null) {
            throw BizException.conflict("Stocktake is being created by another request; retry later");
        }
        LockSupport.releaseAfterTransaction(lockHandle);
        List<AftPartStock> stocks = queryMapper.lockStocksForWarehouse(
                current.tenantId(), current.currentStoreId(), request.warehouseId());
        if (stocks.isEmpty()) {
            throw BizException.conflict("No stock to count in this warehouse");
        }
        long stocktakeId = IdWorker.getId();
        LocalDateTime now = LocalDateTime.now();
        queryMapper.insertStocktakeOrder(stocktakeId, current.tenantId(), current.currentStoreId(),
                "ST-" + stocktakeId, request.warehouseId(), scopeType, request.blind(),
                request.stocktakeDate() == null ? LocalDate.now() : request.stocktakeDate(), now);
        for (AftPartStock stock : stocks) {
            queryMapper.insertStocktakeItem(IdWorker.getId(), current.tenantId(),
                    current.currentStoreId(), stocktakeId, stock.getPartSkuId(), stock.getOnHandQty());
            queryMapper.freezeStock(current.tenantId(), stock.getId());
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
            Map<String, Object> item = queryMapper.findStocktakeItem(current.tenantId(), id, line.itemId());
            int bookQty = ((Number) item.get("book_qty")).intValue();
            int diffQty = line.countedQty() - bookQty;
            long diffCost = estimateDiffCost(current, order, item, diffQty);
            changes.add(AuditFieldDiff.of("item." + line.itemId() + ".countedQty",
                    "盘点项 " + line.itemId() + " 实盘数量", item.get("counted_qty"), line.countedQty()));
            changes.add(AuditFieldDiff.of("item." + line.itemId() + ".diffQty",
                    "盘点项 " + line.itemId() + " 差异数量", item.get("diff_qty"), diffQty));
            queryMapper.updateStocktakeCount(current.tenantId(), line.itemId(),
                    line.countedQty(), diffQty, diffCost, line.remark());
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
        Long uncounted = queryMapper.countUncounted(current.tenantId(), id);
        if (uncounted != null && uncounted > 0) {
            throw BizException.conflict("All stocktake items must be counted before submission");
        }
        Long totalDiffValue = queryMapper.sumDiffCost(current.tenantId(), id);
        long totalDiffCost = totalDiffValue == null ? 0L : totalDiffValue;
        ApprovalFacade.ApprovalResult result = approvalFacade.request(
                new ApprovalFacade.ApprovalRequest(
                        "AFTER_STOCKTAKE", id, String.valueOf(order.get("stocktake_no")),
                        "配件盘点 " + order.get("stocktake_no"),
                        "{\"total_diff_cost_cents\":" + totalDiffCost + "}",
                        Map.of("store_id", current.currentStoreId()),
                        "REJECT_PENDING", current.currentStoreId()));
        queryMapper.submitStocktake(current.tenantId(), id, result.instanceId(), totalDiffCost);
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
        queryMapper.updateStocktakeStatus(current.tenantId(), id, "CANCELLED", LocalDateTime.now());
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
            Map<String, Object> order = queryMapper.findStocktakeOrder(event.tenantId(), event.bizId());
            if (!"PENDING_APPROVAL".equals(order.get("status"))) {
                return;
            }
            if (!event.approved()) {
                unfreezeInternal(event.tenantId(), order);
                queryMapper.updateStocktakeStatus(event.tenantId(), event.bizId(), "IN_PROGRESS",
                        LocalDateTime.now());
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
        List<Map<String, Object>> items = queryMapper.listStocktakeItems(tenantId, stocktakeId);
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
                queryMapper.updateStocktakeDiffCost(tenantId,
                        ((Number) item.get("id")).longValue(), lossCost);
            } else if (diffQty > 0) {
                long gainCost = fifoGain(tenantId, storeId, warehouseId, skuId, diffQty, stocktakeId,
                        order, now);
                stock.setOnHandQty(stock.getOnHandQty() + diffQty);
                stock.setAvailableQty(stock.getAvailableQty() + diffQty);
                stock.setTotalCostCents(stock.getTotalCostCents() + gainCost);
                totalDiff -= gainCost;
                queryMapper.updateStocktakeDiffCost(tenantId,
                        ((Number) item.get("id")).longValue(), gainCost);
            }
            stock.setIsFrozen(false);
            stock.setVersion(stock.getVersion() + 1);
            stockMapper.updateById(stock);
        }
        queryMapper.completeStocktake(tenantId, stocktakeId, totalDiff, now);
        auditService.record("WRITE", "AFT_STOCKTAKE_COMPLETED", "AFT_STOCKTAKE", stocktakeId,
                String.valueOf(order.get("stocktake_no")), null,
                "Stocktake completed with diff cost " + totalDiff, "SUCCESS");
    }

    private long fifoLoss(long tenantId, long storeId, long warehouseId, long skuId, int qty,
                          long stocktakeId, Map<String, Object> order, LocalDateTime now) {
        List<AftPartStockBatch> batches = queryMapper.lockFifoBatches(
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
        List<Map<String, Object>> latest = queryMapper.latestBatchCost(
                tenantId, storeId, warehouseId, skuId);
        long unitCost;
        if (latest.isEmpty()) {
            PartCatalogQuery.PartSkuInfo sku = partCatalogQuery.partSku(tenantId, skuId);
            Long refCost = sku == null ? null : sku.refCostCents();
            if (refCost == null) {
                throw BizException.conflict("No historical batch or reference cost for stocktake gain of SKU " + skuId);
            }
            unitCost = refCost;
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
        List<Map<String, Object>> latest = queryMapper.latestBatchCost(
                current.tenantId(), current.currentStoreId(), warehouseId, skuId);
        long unitCost;
        if (latest.isEmpty()) {
            PartCatalogQuery.PartSkuInfo sku = partCatalogQuery.partSku(current.tenantId(), skuId);
            Long refCost = sku == null ? null : sku.refCostCents();
            unitCost = refCost == null ? 0L : refCost;
        } else {
            unitCost = ((Number) latest.getFirst().get("unit_cost_cents")).longValue();
        }
        return Math.abs((long) diffQty * unitCost);
    }

    private void unfreeze(TenantContext.CurrentUser current, Map<String, Object> order) {
        unfreezeInternal(current.tenantId(), order);
    }

    private void unfreezeInternal(long tenantId, Map<String, Object> order) {
        queryMapper.unfreezeWarehouseStock(tenantId,
                ((Number) order.get("store_id")).longValue(),
                ((Number) order.get("warehouse_id")).longValue());
    }

    private AftPartStock requireStock(long tenantId, long storeId, long warehouseId, long skuId) {
        return queryMapper.lockStock(tenantId, storeId, warehouseId, skuId);
    }

    private Map<String, Object> requireOrder(TenantContext.CurrentUser current, long id) {
        Map<String, Object> order = queryMapper.findStocktakeOrder(current.tenantId(), id);
        if (order == null || (!current.hasAllTenantScope()
                && ((Number) order.get("store_id")).longValue() != current.currentStoreId())) {
            throw BizException.notFound("Stocktake order not found in the current store");
        }
        return order;
    }

    private void requireRole(TenantContext.CurrentUser current, String... roles) {
        if (!current.hasAnyRole(roles)) {
            throw BizException.forbidden("Current role cannot perform this action");
        }
    }
}
