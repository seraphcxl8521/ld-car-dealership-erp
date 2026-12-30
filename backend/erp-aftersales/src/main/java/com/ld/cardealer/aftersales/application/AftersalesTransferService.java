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
import com.ld.cardealer.finance.api.PayableFacade;
import com.ld.cardealer.finance.api.ReceivableFacade;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.export.DocumentExportService;
import com.ld.cardealer.infra.period.PeriodGuard;
import com.ld.cardealer.infra.port.PartCatalogQuery;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

@Service
public class AftersalesTransferService {

    public static final java.util.Map<String, DocumentTimeQuery.Field> TIME_FIELDS = java.util.Map.of(
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME),
            "shippedAt", new DocumentTimeQuery.Field("shippedAt", "shipped_at", DocumentTimeQuery.Kind.DATETIME),
            "receivedAt", new DocumentTimeQuery.Field("receivedAt", "received_at", DocumentTimeQuery.Kind.DATETIME));
    private static final Set<String> SORT_FIELDS = Set.of(
            "transfer_no", "from_store_id", "to_store_id", "total_cost_cents", "status");
    private static final Set<String> STATUSES = Set.of(
            "DRAFT", "APPROVED", "SHIPPED", "RECEIVED", "CANCELLED");
    private static final Set<String> DIRECTIONS = Set.of("OUT", "IN");
    private static final List<String> EXPORT_HEADERS = List.of(
            "调拨单号", "调出店", "调出仓", "调入店", "调入仓", "状态", "调拨总成本(元)",
            "创建时间", "审批通过时间", "发货时间", "收货时间");

    public record TransferLine(long partSkuId, int qty) {
    }

    public record CreateTransferRequest(long fromStoreId, long fromWarehouseId,
                                        long toStoreId, long toWarehouseId, List<TransferLine> items) {
    }

    public record TransferView(Map<String, Object> order, List<Map<String, Object>> items) {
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
    private final ReceivableFacade receivableFacade;
    private final PayableFacade payableFacade;

    public AftersalesTransferService(AftersalesQueryMapper queryMapper,
                                     AftersalesDocumentQueryMapper documentQueryMapper,
                                     DocumentExportService documentExportService,
                                     PartCatalogQuery partCatalogQuery,
                                     AftPartStockMapper stockMapper,
                                     AftPartStockBatchMapper batchMapper,
                                     AftPartStockTxnMapper txnMapper,
                                     ApprovalFacade approvalFacade, AuditService auditService,
                                     ReceivableFacade receivableFacade, PayableFacade payableFacade) {
        this.queryMapper = queryMapper;
        this.documentQueryMapper = documentQueryMapper;
        this.documentExportService = documentExportService;
        this.partCatalogQuery = partCatalogQuery;
        this.stockMapper = stockMapper;
        this.batchMapper = batchMapper;
        this.txnMapper = txnMapper;
        this.approvalFacade = approvalFacade;
        this.auditService = auditService;
        this.receivableFacade = receivableFacade;
        this.payableFacade = payableFacade;
    }

    public PageResult<Map<String, Object>> list(AftersalesDocumentQuery request, String direction) {
        TenantContext.CurrentUser current = TenantContext.require();
        List<String> statuses = PageRequest.parseStatuses(request.status(), STATUSES).stream().toList();
        String normalizedDirection = normalizeDirection(direction);
        AftersalesDocumentQuery.TimeWindow window = AftersalesDocumentQuery.TimeWindow.resolve(
                request.timeField(), request.startDate(), request.endDate(), TIME_FIELDS);
        String likeKeyword = request.likeKeyword();
        DocumentSort.Spec sort = DocumentSort.resolve(request.sortField(), request.sortOrder(), SORT_FIELDS);
        String sortField = DocumentSort.field(sort);
        boolean sortAsc = DocumentSort.asc(sort);
        boolean withTotal = request.withTotal() == null || request.withTotal();
        long total = withTotal
                ? Objects.requireNonNullElse(documentQueryMapper.countTransfers(
                        current.tenantId(), current.currentStoreId(), statuses, normalizedDirection, likeKeyword,
                        window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                        window.dateTimeStart("shippedAt"), window.dateTimeEnd("shippedAt"),
                        window.dateTimeStart("receivedAt"), window.dateTimeEnd("receivedAt")), 0L)
                : 0L;
        List<Map<String, Object>> rows = documentQueryMapper.listTransfers(
                current.tenantId(), current.currentStoreId(), statuses, normalizedDirection, likeKeyword,
                window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                window.dateTimeStart("shippedAt"), window.dateTimeEnd("shippedAt"),
                window.dateTimeStart("receivedAt"), window.dateTimeEnd("receivedAt"),
                request.page().size(), request.page().offset(), sortField, sortAsc);
        boolean canViewCost = current.canViewPartCost();
        if (!canViewCost) {
            for (Map<String, Object> row : rows) {
                row.remove("total_cost_cents");
            }
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalCount", withTotal ? total : null);
        if (canViewCost) {
            Long cost = documentQueryMapper.sumTransferCost(
                    current.tenantId(), current.currentStoreId(), statuses, normalizedDirection, likeKeyword,
                    window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                    window.dateTimeStart("shippedAt"), window.dateTimeEnd("shippedAt"),
                    window.dateTimeStart("receivedAt"), window.dateTimeEnd("receivedAt"));
            summary.put("totalCostCents", String.valueOf(cost == null ? 0L : cost));
        }
        return PageResult.of(rows, total, request.page().page(), request.page().size(), summary);
    }

    public ResponseEntity<StreamingResponseBody> export(AftersalesDocumentQuery request, String direction) {
        TenantContext.CurrentUser current = TenantContext.require();
        List<String> statuses = PageRequest.parseStatuses(request.status(), STATUSES).stream().toList();
        String normalizedDirection = normalizeDirection(direction);
        AftersalesDocumentQuery.TimeWindow window = AftersalesDocumentQuery.TimeWindow.resolve(
                request.timeField(), request.startDate(), request.endDate(), TIME_FIELDS);
        String likeKeyword = request.likeKeyword();
        DocumentSort.Spec sort = DocumentSort.resolve(request.sortField(), request.sortOrder(), SORT_FIELDS);
        String sortField = DocumentSort.field(sort);
        boolean sortAsc = DocumentSort.asc(sort);
        boolean canViewCost = current.canViewPartCost();
        List<String> headers = canViewCost ? EXPORT_HEADERS
                : EXPORT_HEADERS.stream().filter(header -> !header.equals("调拨总成本(元)")).toList();
        Map<String, Object> filters = new LinkedHashMap<>();
        filters.put("status", request.status());
        filters.put("direction", normalizedDirection);
        filters.put("keyword", request.keyword());
        filters.put("timeField", request.timeField());
        filters.put("startDate", request.startDate());
        filters.put("endDate", request.endDate());
        return documentExportService.export(
                "AFTERSALES", "AFT_PART_TRANSFER_ORDER", "aft_transfers", filters, headers,
                row -> transferCsvRow(row, canViewCost),
                () -> Objects.requireNonNullElse(documentQueryMapper.countTransfers(
                        current.tenantId(), current.currentStoreId(), statuses, normalizedDirection,
                        likeKeyword,
                        window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                        window.dateTimeStart("shippedAt"), window.dateTimeEnd("shippedAt"),
                        window.dateTimeStart("receivedAt"), window.dateTimeEnd("receivedAt")), 0L),
                (page, size) -> documentQueryMapper.listTransfers(
                        current.tenantId(), current.currentStoreId(), statuses, normalizedDirection,
                        likeKeyword,
                        window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                        window.dateTimeStart("shippedAt"), window.dateTimeEnd("shippedAt"),
                        window.dateTimeStart("receivedAt"), window.dateTimeEnd("receivedAt"),
                        size, (long) (page - 1) * size, sortField, sortAsc));
    }

    private String normalizeDirection(String direction) {
        if (direction == null || direction.isBlank()) {
            return null;
        }
        String normalized = direction.trim().toUpperCase(java.util.Locale.ROOT);
        if (!DIRECTIONS.contains(normalized)) {
            throw BizException.badRequest("Unsupported direction: " + direction);
        }
        return normalized;
    }

    private List<?> transferCsvRow(Map<String, Object> row, boolean canViewCost) {
        List<Object> cells = new ArrayList<>();
        cells.add(nullToEmpty(row.get("transfer_no")));
        cells.add(nullToEmpty(row.get("from_store_id")));
        cells.add(nullToEmpty(row.get("from_warehouse_id")));
        cells.add(nullToEmpty(row.get("to_store_id")));
        cells.add(nullToEmpty(row.get("to_warehouse_id")));
        cells.add(nullToEmpty(row.get("status")));
        if (canViewCost) {
            cells.add(CsvExportWriter.formatCents(toLongOrNull(row.get("total_cost_cents"))));
        }
        cells.add(nullToEmpty(row.get("created_at")));
        cells.add(nullToEmpty(row.get("approved_at")));
        cells.add(nullToEmpty(row.get("shipped_at")));
        cells.add(nullToEmpty(row.get("received_at")));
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

    public TransferView detail(long id) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> order = requireOrder(current, id);
        List<Map<String, Object>> items = queryMapper.listTransferItems(current.tenantId(), id);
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
        withAllTenantScope(current, () -> {
            requireWarehouse(current.tenantId(), request.fromStoreId(), request.fromWarehouseId());
            requireWarehouse(current.tenantId(), request.toStoreId(), request.toWarehouseId());
            return null;
        });
        long transferId = IdWorker.getId();
        LocalDateTime now = LocalDateTime.now();
        long totalCost = 0;
        List<PreparedItem> prepared = new ArrayList<>();
        for (TransferLine line : request.items()) {
            if (line.qty() <= 0) {
                throw BizException.badRequest("Transfer quantity must be positive");
            }
            AftPartStock stock = withAllTenantScope(current, () -> queryMapper.findStockRows(
                    current.tenantId(), request.fromStoreId(), request.fromWarehouseId(),
                    line.partSkuId()).stream().findFirst().orElseThrow(() ->
                    BizException.notFound("Source stock not found for SKU " + line.partSkuId())));
            if (Boolean.TRUE.equals(stock.getIsFrozen())) {
                throw BizException.conflict("Source stock is frozen for stocktake");
            }
            int available = stock.getAvailableQty();
            if (available < line.qty()) {
                throw BizException.conflict("Insufficient source stock for SKU " + line.partSkuId());
            }
            List<AftPartStockBatch> batches = withAllTenantScope(current, () ->
                    queryMapper.findFifoBatches(current.tenantId(), request.fromStoreId(),
                            request.fromWarehouseId(), line.partSkuId()));
            int remaining = line.qty();
            long lineCost = 0;
            long firstBatchId = 0;
            for (AftPartStockBatch batch : batches) {
                if (remaining == 0) {
                    break;
                }
                int take = Math.min(remaining, batch.getRemainingQty());
                long unitCost = batch.getUnitCostCents();
                lineCost += take * unitCost;
                if (firstBatchId == 0) {
                    firstBatchId = batch.getId();
                }
                remaining -= take;
            }
            if (remaining > 0) {
                throw BizException.conflict("Insufficient FIFO batch quantity for SKU " + line.partSkuId());
            }
            totalCost += lineCost;
            prepared.add(new PreparedItem(line.partSkuId(), line.qty(), lineCost, firstBatchId));
        }
        queryMapper.insertTransferOrder(transferId, current.tenantId(), current.currentStoreId(),
                "TR-" + transferId, request.fromStoreId(), request.fromWarehouseId(),
                request.toStoreId(), request.toWarehouseId(), totalCost, now);
        for (PreparedItem item : prepared) {
            queryMapper.insertTransferItem(IdWorker.getId(), current.tenantId(),
                    current.currentStoreId(), transferId, item.partSkuId(), item.qty(),
                    item.cost() / item.qty(), item.cost(), item.fromBatchId(), now);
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
            queryMapper.updateTransferStatus(current.tenantId(), id, "CANCELLED", LocalDateTime.now());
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
        List<Map<String, Object>> items = queryMapper.listTransferItems(current.tenantId(), id);
        long fromStore = ((Number) order.get("from_store_id")).longValue();
        long fromWarehouse = ((Number) order.get("from_warehouse_id")).longValue();
        for (Map<String, Object> item : items) {
            int qty = ((Number) item.get("qty")).intValue();
            long skuId = ((Number) item.get("part_sku_id")).longValue();
            long itemCost = ((Number) item.get("total_cost_cents")).longValue();
            List<AftPartStockBatch> batches = withAllTenantScope(current, () ->
                    queryMapper.lockFifoBatches(current.tenantId(), fromStore, fromWarehouse, skuId));
            int remaining = qty;
            long computedCost = 0;
            for (AftPartStockBatch batch : batches) {
                if (remaining == 0) {
                    break;
                }
                int take = Math.min(remaining, batch.getRemainingQty());
                int balance = batch.getRemainingQty() - take;
                batch.setRemainingQty(balance);
                withAllTenantScope(current, () -> {
                    batchMapper.updateById(batch);
                    return null;
                });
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
                withAllTenantScope(current, () -> {
                    txnMapper.insert(txn);
                    return null;
                });
                remaining -= take;
            }
            if (remaining > 0) {
                throw BizException.conflict("Insufficient source FIFO batch quantity for transfer");
            }
            if (computedCost != itemCost) {
                throw BizException.conflict("Transfer source cost changed; retry");
            }
            AftPartStock stock = withAllTenantScope(current, () ->
                    queryMapper.lockStock(current.tenantId(), fromStore, fromWarehouse, skuId));
            if (Boolean.TRUE.equals(stock.getIsFrozen())) {
                throw BizException.conflict("Source stock is frozen for stocktake");
            }
            stock.setOnHandQty(stock.getOnHandQty() - qty);
            stock.setAvailableQty(stock.getAvailableQty() - qty);
            stock.setTotalCostCents(stock.getTotalCostCents() - computedCost);
            stock.setVersion(stock.getVersion() + 1);
            withAllTenantScope(current, () -> {
                stockMapper.updateById(stock);
                return null;
            });
            queryMapper.markTransferItemShipped(current.tenantId(), ((Number) item.get("id")).longValue());
        }
        queryMapper.updateTransferStatus(current.tenantId(), id, "SHIPPED", LocalDateTime.now());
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
        List<Map<String, Object>> items = queryMapper.listTransferItems(current.tenantId(), id);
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
            withAllTenantScope(current, () -> {
                batchMapper.insert(batch);
                return null;
            });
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
            withAllTenantScope(current, () -> {
                txnMapper.insert(txn);
                return null;
            });
            List<AftPartStock> stocks = new ArrayList<>();
            AftPartStock lockedStock = withAllTenantScope(current, () ->
                    queryMapper.lockStock(current.tenantId(), toStore, toWarehouse, skuId));
            if (lockedStock != null) {
                stocks.add(lockedStock);
            }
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
                withAllTenantScope(current, () -> {
                    stockMapper.insert(stock);
                    return null;
                });
            } else {
                AftPartStock stock = stocks.getFirst();
                stock.setOnHandQty(stock.getOnHandQty() + qty);
                stock.setAvailableQty(stock.getAvailableQty() + qty);
                stock.setTotalCostCents(stock.getTotalCostCents() + lineCost);
                stock.setVersion(stock.getVersion() + 1);
                withAllTenantScope(current, () -> {
                    stockMapper.updateById(stock);
                    return null;
                });
            }
            queryMapper.markTransferItemReceived(current.tenantId(), ((Number) item.get("id")).longValue());
        }
        long fromStore = ((Number) order.get("from_store_id")).longValue();
        long totalCost = ((Number) order.get("total_cost_cents")).longValue();
        if (totalCost > 0) {
            receivableFacade.createForTransfer(current.tenantId(), fromStore, toStore, id, totalCost);
            payableFacade.createForTransfer(current.tenantId(), toStore, fromStore, id, totalCost);
        }
        queryMapper.updateTransferStatus(current.tenantId(), id, "RECEIVED", now);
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
        queryMapper.updateTransferStatus(current.tenantId(), id, "CANCELLED", LocalDateTime.now());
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
            queryMapper.updateTransferStatusFromDraft(event.tenantId(), event.bizId(),
                    event.approved() ? "APPROVED" : "CANCELLED", LocalDateTime.now());
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }

    private void requireWarehouse(long tenantId, long storeId, long warehouseId) {
        if (!partCatalogQuery.warehouseExists(tenantId, storeId, warehouseId)) {
            throw BizException.notFound("Warehouse not found for store " + storeId);
        }
    }

    private Map<String, Object> requireOrder(TenantContext.CurrentUser current, long id) {
        Map<String, Object> order = queryMapper.findTransferOrder(current.tenantId(), id);
        if (order == null) {
            throw BizException.notFound("Transfer order not found");
        }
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

    private <T> T withAllTenantScope(TenantContext.CurrentUser current, Supplier<T> action) {
        TenantContext.set(new TenantContext.CurrentUser(
                current.tenantId(), current.userId(), current.userName(), current.currentStoreId(),
                current.roleCodes(), "ALL_TENANT", current.actorType(), current.delegatedByUserId(),
                current.permittedStoreIds(), current.hasAllStores()));
        try {
            return action.get();
        } finally {
            TenantContext.set(current);
        }
    }
}
