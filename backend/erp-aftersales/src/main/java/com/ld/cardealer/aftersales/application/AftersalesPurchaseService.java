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
import com.ld.cardealer.common.Money;
import com.ld.cardealer.common.PageRequest;
import com.ld.cardealer.common.PageResult;
import com.ld.cardealer.finance.api.PayableFacade;
import com.ld.cardealer.finance.domain.Payable;
import com.ld.cardealer.finance.application.FinancePeriodGuard;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.export.DocumentExportService;
import com.ld.cardealer.infra.port.PartCatalogQuery;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.master.api.SupplierFacade;
import com.ld.cardealer.master.domain.Supplier;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.math.BigDecimal;
import java.math.RoundingMode;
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
public class AftersalesPurchaseService {

    public static final java.util.Map<String, DocumentTimeQuery.Field> TIME_FIELDS = java.util.Map.of(
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME),
            "approvedAt", new DocumentTimeQuery.Field("approvedAt", "approved_at", DocumentTimeQuery.Kind.DATETIME),
            "expectedArrivalDate", new DocumentTimeQuery.Field("expectedArrivalDate",
                    "expected_arrival_date", DocumentTimeQuery.Kind.DATE),
            "completedAt", new DocumentTimeQuery.Field("completedAt", "completed_at", DocumentTimeQuery.Kind.DATETIME));
    public static final java.util.Map<String, DocumentTimeQuery.Field> RECEIPT_TIME_FIELDS = java.util.Map.of(
            "receivedAt", new DocumentTimeQuery.Field("receivedAt", "received_at", DocumentTimeQuery.Kind.DATETIME),
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME));
    public static final java.util.Map<String, DocumentTimeQuery.Field> RETURN_TIME_FIELDS = java.util.Map.of(
            "returnedAt", new DocumentTimeQuery.Field("returnedAt", "returned_at", DocumentTimeQuery.Kind.DATETIME),
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME));
    private static final Set<String> SORT_FIELDS = Set.of(
            "po_no", "purchase_scope", "tax_included_total_cents",
            "freight_cents", "received_qty", "settlement_owner", "status");
    private static final Set<String> PURCHASE_STATUSES = Set.of(
            "DRAFT", "PENDING_APPROVAL", "APPROVED", "PARTIAL_RECEIVED", "COMPLETED", "CANCELLED");
    private static final List<String> EXPORT_HEADERS = List.of(
            "采购单号", "采购模式", "供应商", "发起门店", "目标门店", "状态", "含税金额(元)",
            "运费(元)", "不含税成本(元)", "应付归属", "订购数量", "已收数量", "预计到货日",
            "创建时间", "审批通过时间", "完成时间");

    public record CreateLine(long partSkuId, int qty, BigDecimal taxRate,
                             long taxIncludedPriceCents, long taxExcludedPriceCents) {
    }

    public record CreatePurchaseRequest(String purchaseScope, Long targetStoreId,
                                        String settlementOwner, long supplierId, long warehouseId,
                                        long freightCents, java.time.LocalDate expectedArrivalDate,
                                        List<CreateLine> items) {
        public CreatePurchaseRequest(String purchaseScope, Long targetStoreId, String settlementOwner,
                                     long supplierId, long warehouseId, long freightCents,
                                     List<CreateLine> items) {
            this(purchaseScope, targetStoreId, settlementOwner, supplierId, warehouseId,
                    freightCents, null, items);
        }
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

    private final AftersalesQueryMapper queryMapper;
    private final AftersalesDocumentQueryMapper documentQueryMapper;
    private final DocumentExportService documentExportService;
    private final PartCatalogQuery partCatalogQuery;
    private final AftPartStockMapper stockMapper;
    private final AftPartStockBatchMapper batchMapper;
    private final AftPartStockTxnMapper txnMapper;
    private final ApprovalFacade approvalFacade;
    private final PayableFacade payableFacade;
    private final SupplierFacade supplierFacade;
    private final FinancePeriodGuard financePeriodGuard;
    private final AuditService auditService;

    public AftersalesPurchaseService(AftersalesQueryMapper queryMapper,
                                     AftersalesDocumentQueryMapper documentQueryMapper,
                                     DocumentExportService documentExportService,
                                     PartCatalogQuery partCatalogQuery,
                                     AftPartStockMapper stockMapper,
                                     AftPartStockBatchMapper batchMapper,
                                     AftPartStockTxnMapper txnMapper, ApprovalFacade approvalFacade,
                                     PayableFacade payableFacade, SupplierFacade supplierFacade,
                                     FinancePeriodGuard financePeriodGuard,
                                     AuditService auditService) {
        this.queryMapper = queryMapper;
        this.documentQueryMapper = documentQueryMapper;
        this.documentExportService = documentExportService;
        this.partCatalogQuery = partCatalogQuery;
        this.stockMapper = stockMapper;
        this.batchMapper = batchMapper;
        this.txnMapper = txnMapper;
        this.approvalFacade = approvalFacade;
        this.payableFacade = payableFacade;
        this.supplierFacade = supplierFacade;
        this.financePeriodGuard = financePeriodGuard;
        this.auditService = auditService;
    }

    public PageResult<Map<String, Object>> list(AftersalesDocumentQuery request, Long supplierId) {
        TenantContext.CurrentUser current = TenantContext.require();
        List<String> statuses = PageRequest.parseStatuses(request.status(), PURCHASE_STATUSES).stream().toList();
        AftersalesDocumentQuery.TimeWindow window = AftersalesDocumentQuery.TimeWindow.resolve(
                request.timeField(), request.startDate(), request.endDate(), TIME_FIELDS);
        List<Long> supplierIds = matchingSupplierIds(request.keyword());
        String likeKeyword = request.likeKeyword();
        DocumentSort.Spec sort = DocumentSort.resolve(request.sortField(), request.sortOrder(), SORT_FIELDS);
        String sortField = DocumentSort.field(sort);
        boolean sortAsc = DocumentSort.asc(sort);
        boolean withTotal = request.withTotal() == null || request.withTotal();
        long total = withTotal
                ? Objects.requireNonNullElse(documentQueryMapper.countPurchaseOrders(
                        current.tenantId(), current.currentStoreId(), statuses, supplierId, likeKeyword,
                        supplierIds.isEmpty() ? null : supplierIds,
                        window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                        window.dateTimeStart("approvedAt"), window.dateTimeEnd("approvedAt"),
                        window.dateStart("expectedArrivalDate"), window.dateEnd("expectedArrivalDate"),
                        window.dateTimeStart("completedAt"), window.dateTimeEnd("completedAt")), 0L)
                : 0L;
        List<Map<String, Object>> rows = documentQueryMapper.listPurchaseOrders(
                current.tenantId(), current.currentStoreId(), statuses, supplierId, likeKeyword,
                supplierIds.isEmpty() ? null : supplierIds,
                window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                window.dateTimeStart("approvedAt"), window.dateTimeEnd("approvedAt"),
                window.dateStart("expectedArrivalDate"), window.dateEnd("expectedArrivalDate"),
                window.dateTimeStart("completedAt"), window.dateTimeEnd("completedAt"),
                request.page().size(), request.page().offset(), sortField, sortAsc);
        enrichSupplierNames(current.tenantId(), rows);
        Map<String, Object> summary = purchaseSummary(current, total, statuses, supplierId,
                likeKeyword, supplierIds, window);
        summary.put("totalCount", withTotal ? total : null);
        return PageResult.of(rows, total, request.page().page(), request.page().size(), summary);
    }

    public ResponseEntity<StreamingResponseBody> export(AftersalesDocumentQuery request, Long supplierId) {
        TenantContext.CurrentUser current = TenantContext.require();
        List<String> statuses = PageRequest.parseStatuses(request.status(), PURCHASE_STATUSES).stream().toList();
        AftersalesDocumentQuery.TimeWindow window = AftersalesDocumentQuery.TimeWindow.resolve(
                request.timeField(), request.startDate(), request.endDate(), TIME_FIELDS);
        List<Long> supplierIds = matchingSupplierIds(request.keyword());
        String likeKeyword = request.likeKeyword();
        List<Long> effectiveSupplierIds = supplierIds.isEmpty() ? null : supplierIds;
        DocumentSort.Spec sort = DocumentSort.resolve(request.sortField(), request.sortOrder(), SORT_FIELDS);
        String sortField = DocumentSort.field(sort);
        boolean sortAsc = DocumentSort.asc(sort);
        boolean canViewCost = current.canViewPartCost();
        List<String> headers = canViewCost ? EXPORT_HEADERS
                : EXPORT_HEADERS.stream().filter(header -> !header.equals("不含税成本(元)")).toList();
        Map<String, Object> filters = new LinkedHashMap<>();
        filters.put("status", request.status());
        filters.put("supplierId", supplierId);
        filters.put("keyword", request.keyword());
        filters.put("timeField", request.timeField());
        filters.put("startDate", request.startDate());
        filters.put("endDate", request.endDate());
        return documentExportService.export(
                "AFTERSALES", "AFT_PART_PURCHASE_ORDER", "aft_purchase_orders", filters, headers,
                row -> purchaseCsvRow(row, canViewCost),
                () -> Objects.requireNonNullElse(documentQueryMapper.countPurchaseOrders(
                        current.tenantId(), current.currentStoreId(), statuses, supplierId,
                        likeKeyword, effectiveSupplierIds,
                        window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                        window.dateTimeStart("approvedAt"), window.dateTimeEnd("approvedAt"),
                        window.dateStart("expectedArrivalDate"), window.dateEnd("expectedArrivalDate"),
                        window.dateTimeStart("completedAt"), window.dateTimeEnd("completedAt")), 0L),
                (page, size) -> {
                    List<Map<String, Object>> batch = documentQueryMapper.listPurchaseOrders(
                            current.tenantId(), current.currentStoreId(), statuses, supplierId,
                            likeKeyword, effectiveSupplierIds,
                            window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                            window.dateTimeStart("approvedAt"), window.dateTimeEnd("approvedAt"),
                            window.dateStart("expectedArrivalDate"), window.dateEnd("expectedArrivalDate"),
                            window.dateTimeStart("completedAt"), window.dateTimeEnd("completedAt"),
                            size, (long) (page - 1) * size, sortField, sortAsc);
                    enrichSupplierNames(current.tenantId(), batch);
                    if (canViewCost) {
                        enrichPurchaseCosts(current.tenantId(), batch);
                    }
                    return batch;
                });
    }

    private Map<String, Object> purchaseSummary(TenantContext.CurrentUser current, long total,
                                                List<String> statuses, Long supplierId,
                                                String likeKeyword, List<Long> supplierIds,
                                                AftersalesDocumentQuery.TimeWindow window) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalCount", total);
        if (current.canViewPartCost()) {
            Long amount = documentQueryMapper.sumPurchaseAmount(
                    current.tenantId(), current.currentStoreId(), statuses, supplierId,
                    likeKeyword, supplierIds.isEmpty() ? null : supplierIds,
                    window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                    window.dateTimeStart("approvedAt"), window.dateTimeEnd("approvedAt"),
                    window.dateStart("expectedArrivalDate"), window.dateEnd("expectedArrivalDate"),
                    window.dateTimeStart("completedAt"), window.dateTimeEnd("completedAt"));
            summary.put("totalAmountCents", String.valueOf(amount == null ? 0L : amount));
        }
        return summary;
    }

    private List<?> purchaseCsvRow(Map<String, Object> row, boolean canViewCost) {
        List<Object> cells = new ArrayList<>();
        cells.add(nullToEmpty(row.get("po_no")));
        cells.add(nullToEmpty(row.get("purchase_scope")));
        cells.add(nullToEmpty(row.get("supplier_name")));
        cells.add(nullToEmpty(row.get("store_id")));
        cells.add(nullToEmpty(row.get("target_store_id")));
        cells.add(nullToEmpty(row.get("status")));
        cells.add(CsvExportWriter.formatCents(toLongOrNull(row.get("tax_included_total_cents"))));
        cells.add(CsvExportWriter.formatCents(toLongOrNull(row.get("freight_cents"))));
        if (canViewCost) {
            cells.add(CsvExportWriter.formatCents(toLongOrNull(row.get("cost_total_cents"))));
        }
        cells.add(nullToEmpty(row.get("settlement_owner")));
        cells.add(nullToEmpty(row.get("ordered_qty")));
        cells.add(nullToEmpty(row.get("received_qty")));
        cells.add(nullToEmpty(row.get("expected_arrival_date")));
        cells.add(nullToEmpty(row.get("created_at")));
        cells.add(nullToEmpty(row.get("approved_at")));
        cells.add(nullToEmpty(row.get("completed_at")));
        return cells;
    }

    private void enrichPurchaseCosts(long tenantId, List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        List<Long> poIds = rows.stream().map(row -> toLongOrNull(row.get("id")))
                .filter(Objects::nonNull).distinct().toList();
        if (poIds.isEmpty()) {
            return;
        }
        Map<Long, Long> costs = new LinkedHashMap<>();
        for (Map<String, Object> row : documentQueryMapper.sumPurchaseCosts(tenantId, poIds)) {
            costs.put(toLong(row.get("po_id")), toLong(row.get("cost_total_cents")));
        }
        for (Map<String, Object> row : rows) {
            Long id = toLongOrNull(row.get("id"));
            if (id != null) {
                row.put("cost_total_cents", costs.getOrDefault(id, 0L));
            }
        }
    }

    private List<Long> matchingSupplierIds(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return List.of();
        }
        String trimmed = keyword.trim();
        return supplierFacade.list(null).stream()
                .filter(supplier -> containsIgnoreCase(supplier.getSupplierName(), trimmed)
                        || containsIgnoreCase(supplier.getSupplierCode(), trimmed))
                .map(Supplier::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    private static boolean containsIgnoreCase(String value, String keyword) {
        return value != null && value.toLowerCase(java.util.Locale.ROOT)
                .contains(keyword.toLowerCase(java.util.Locale.ROOT));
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

    private static long toLong(Object value) {
        Long parsed = toLongOrNull(value);
        return parsed == null ? 0L : parsed;
    }

    private boolean matchesTimeRange(Map<String, Object> row, DocumentTimeQuery.Resolved resolved,
                                     DocumentTimeQuery.Range range) {
        Object raw = row.get(resolved.field().column());
        if (raw == null) {
            return false;
        }
        if (resolved.field().kind() == DocumentTimeQuery.Kind.DATE) {
            LocalDate value = toLocalDate(raw);
            return value != null && !value.isBefore(range.dateStart()) && !value.isAfter(range.dateEnd());
        }
        LocalDateTime value = toLocalDateTime(raw);
        return value != null && !value.isBefore(range.startInclusive())
                && value.isBefore(range.endExclusive());
    }

    private LocalDate toLocalDate(Object raw) {
        if (raw instanceof LocalDate value) {
            return value;
        }
        if (raw instanceof java.sql.Date value) {
            return value.toLocalDate();
        }
        if (raw instanceof LocalDateTime value) {
            return value.toLocalDate();
        }
        return null;
    }

    private LocalDateTime toLocalDateTime(Object raw) {
        if (raw instanceof LocalDateTime value) {
            return value;
        }
        if (raw instanceof java.sql.Timestamp value) {
            return value.toLocalDateTime();
        }
        return null;
    }

    public PurchaseView detail(long id) {
        TenantContext.CurrentUser current = TenantContext.require();
        Map<String, Object> order = requireVisibleOrder(current, id);
        List<Map<String, Object>> items = queryMapper.listPurchaseItems(current.tenantId(), id);
        enrichPartSkuLabels(current.tenantId(), items, "part_sku_id");
        enrichSupplierNames(current.tenantId(), List.of(order));
        return new PurchaseView(order, items);
    }

    public List<Map<String, Object>> receipts(long poId) {
        return receipts(poId, null, null, null);
    }

    public List<Map<String, Object>> receipts(long poId, String timeField, String startDate, String endDate) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireVisibleOrder(current, poId);
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve(timeField, startDate, endDate, RECEIPT_TIME_FIELDS, "receivedAt");
        List<Map<String, Object>> rows = queryMapper.listPurchaseReceipts(current.tenantId(), poId);
        if (resolved.range().hasBound()) {
            rows = rows.stream().filter(row -> matchesTimeRange(row, resolved, resolved.range())).toList();
        }
        enrichPartSkuLabels(current.tenantId(), rows, "part_sku_id");
        return rows;
    }

    public List<Map<String, Object>> returns(long poId) {
        return returns(poId, null, null, null);
    }

    public List<Map<String, Object>> returns(long poId, String timeField, String startDate, String endDate) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireVisibleOrder(current, poId);
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve(timeField, startDate, endDate, RETURN_TIME_FIELDS, "returnedAt");
        List<Map<String, Object>> rows = queryMapper.listPurchaseReturns(current.tenantId(), poId);
        if (resolved.range().hasBound()) {
            rows = rows.stream().filter(row -> matchesTimeRange(row, resolved, resolved.range())).toList();
        }
        enrichPartSkuLabels(current.tenantId(), rows, null);
        return rows;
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
        queryMapper.insertPurchaseOrder(poId, current.tenantId(), current.currentStoreId(), scope,
                targetStoreId, "PO-" + poId, request.supplierId(), request.warehouseId(), total,
                request.freightCents(), settlementOwner, current.userId(),
                request.expectedArrivalDate(), now);
        for (PreparedLine line : prepared) {
            queryMapper.insertPurchaseItem(IdWorker.getId(), current.tenantId(),
                    current.currentStoreId(), poId, line.partSkuId(), line.qty(), line.taxRate(),
                    line.taxIncludedPriceCents(), line.taxExcludedPriceCents());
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
        queryMapper.submitPurchaseOrder(current.tenantId(), id, approval.instanceId(),
                LocalDateTime.now());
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
        queryMapper.updatePurchaseStatus(current.tenantId(), id, "CANCELLED", LocalDateTime.now());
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
        List<Map<String, Object>> poItems = queryMapper.lockPurchaseItems(current.tenantId(), poId);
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
        queryMapper.insertPurchaseReceipt(receiptId, current.tenantId(), current.currentStoreId(),
                poId, "PR-" + receiptId, thisGoods, thisFreight, thisGoods + thisFreight,
                current.userId(), now);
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
            queryMapper.insertPurchaseReceiptItem(IdWorker.getId(), current.tenantId(),
                    current.currentStoreId(), receiptId, line.poItemId(),
                    ((Number) item.get("part_sku_id")).longValue(), line.qty(), freight,
                    unitCost, batchId, now);
            queryMapper.incrementPurchaseItemReceived(current.tenantId(), line.poItemId(), line.qty());
        }
        long payableStoreId = "GROUP".equals(order.get("settlement_owner"))
                ? ((Number) order.get("store_id")).longValue() : targetStoreId;
        requireOpenPeriod(targetStoreId);
        requireOpenPeriod(payableStoreId);
        Payable payable = payableFacade.createForPurchaseReceipt(current.tenantId(), payableStoreId,
                ((Number) order.get("supplier_id")).longValue(), receiptId, thisGoods + thisFreight);
        Integer receivedTotal = queryMapper.sumReceivedQty(current.tenantId(), poId);
        int newReceived = receivedTotal == null ? 0 : receivedTotal;
        int totalOrdered = poItems.stream().mapToInt(item -> ((Number) item.get("qty")).intValue()).sum();
        queryMapper.updatePurchaseReceiptStatus(current.tenantId(), poId,
                newReceived >= totalOrdered ? "COMPLETED" : "PARTIAL_RECEIVED", thisFreight, now);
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
            AftPartStockBatch batchEntity = withAllTenantScope(current, () ->
                    queryMapper.lockBatch(current.tenantId(), line.batchId(), targetStore));
            if (batchEntity == null) {
                throw BizException.notFound("Batch not found");
            }
            if (!"PURCHASE_IN".equals(batchEntity.getSourceType())
                    || batchEntity.getSourceBizId() == null || batchEntity.getSourceBizId() == 0) {
                throw BizException.badRequest("Batch is not a purchase receipt batch");
            }
            long receiptId = batchEntity.getSourceBizId();
            Long receiptPoId = withAllTenantScope(current, () ->
                    queryMapper.findReceiptPoId(current.tenantId(), receiptId));
            if (receiptPoId == null || receiptPoId != poId) {
                throw BizException.badRequest("Batch does not belong to this purchase order");
            }
            List<Map<String, Object>> receiptItems = withAllTenantScope(current, () ->
                    queryMapper.listReceiptItemsForBatch(current.tenantId(), receiptId, line.batchId()));
            if (receiptItems.isEmpty()) {
                throw BizException.conflict("Receipt item not found for batch");
            }
            Map<String, Object> receiptItem = receiptItems.getFirst();
            int remaining = batchEntity.getRemainingQty();
            if (requestedReturnQty.get(line.batchId()) > remaining) {
                throw BizException.conflict("Return quantity exceeds batch remaining quantity");
            }
            long freightPerUnit = ((Number) receiptItem.get("freight_allocated_cents")).longValue()
                    / ((Number) receiptItem.get("qty")).intValue();
            long unitReduction = ((Number) receiptItem.get("tax_included_price_cents")).longValue()
                    + freightPerUnit;
            long reduction = unitReduction * line.qty();
            totalReduction += reduction;
            prepared.add(Map.of("batch", batchEntity, "receiptId", receiptId, "receiptItem", receiptItem,
                    "qty", line.qty(), "freightPerUnit", freightPerUnit, "reduction", reduction));
        }
        Map<Long, Long> reductionByReceipt = new LinkedHashMap<>();
        for (Map<String, Object> row : prepared) {
            reductionByReceipt.merge(((Number) row.get("receiptId")).longValue(),
                    ((Number) row.get("reduction")).longValue(), Long::sum);
        }
        for (Map.Entry<Long, Long> entry : reductionByReceipt.entrySet()) {
            withAllTenantScope(current, () -> {
                payableFacade.reduceUnpaid(current.tenantId(), entry.getKey(), entry.getValue());
                return null;
            });
        }
        long settlementStore = "GROUP".equals(order.get("settlement_owner"))
                ? ((Number) order.get("store_id")).longValue() : targetStore;
        requireOpenPeriod(targetStore);
        requireOpenPeriod(settlementStore);
        long firstReceiptId = ((Number) prepared.getFirst().get("receiptId")).longValue();
        queryMapper.insertPurchaseReturn(returnId, current.tenantId(), current.currentStoreId(), poId,
                firstReceiptId, ((Number) order.get("supplier_id")).longValue(), "RT-" + returnId,
                request.reason(), totalReduction, current.userId(), now);
        for (Map<String, Object> row : prepared) {
            AftPartStockBatch batch = (AftPartStockBatch) row.get("batch");
            Map<String, Object> receiptItem = castMap(row.get("receiptItem"));
            int qty = ((Number) row.get("qty")).intValue();
            int balance = batch.getRemainingQty() - qty;
            withAllTenantScope(current, () -> {
                queryMapper.updateBatchRemaining(current.tenantId(), batch.getId(), balance);
                return null;
            });
            long skuId = batch.getPartSkuId();
            AftPartStock stock = requireStockForUpdate(current, targetStore, batch.getWarehouseId(), skuId);
            if (Boolean.TRUE.equals(stock.getIsFrozen())) {
                throw BizException.conflict("Stock is frozen for stocktake");
            }
            long unitCost = batch.getUnitCostCents();
            long cost = unitCost * qty;
            stock.setOnHandQty(stock.getOnHandQty() - qty);
            stock.setAvailableQty(stock.getAvailableQty() - qty);
            stock.setTotalCostCents(stock.getTotalCostCents() - cost);
            stock.setVersion(stock.getVersion() + 1);
            withAllTenantScope(current, () -> {
                stockMapper.updateById(stock);
                return null;
            });
            AftPartStockTxn txn = new AftPartStockTxn();
            txn.setId(IdWorker.getId());
            txn.setTenantId(current.tenantId());
            txn.setStoreId(targetStore);
            txn.setWarehouseId(stock.getWarehouseId());
            txn.setPartSkuId(skuId);
            txn.setBatchId(batch.getId());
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
            withAllTenantScope(current, () -> {
                txnMapper.insert(txn);
                return null;
            });
            queryMapper.insertPurchaseReturnItem(IdWorker.getId(), current.tenantId(),
                    current.currentStoreId(), returnId,
                    ((Number) receiptItem.get("id")).longValue(),
                    ((Number) receiptItem.get("po_item_id")).longValue(), batch.getId(), skuId,
                    qty, ((Number) row.get("freightPerUnit")).longValue(),
                    ((Number) row.get("reduction")).longValue(), now);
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
            Map<String, Object> order = queryMapper.findPurchaseOrder(event.tenantId(), event.bizId());
            if (order == null) {
                return;
            }
            String status = String.valueOf(order.get("status"));
            if (event.approved()) {
                if (!"PENDING_APPROVAL".equals(status)) {
                    return;
                }
                queryMapper.updatePurchaseStatus(event.tenantId(), event.bizId(), "APPROVED",
                        LocalDateTime.now());
                auditService.record("APPROVAL", "AFT_PURCHASE_APPROVED", "AFT_PURCHASE", event.bizId(),
                        String.valueOf(order.get("po_no")), null,
                        "Purchase approved via instance " + event.instanceId(), "SUCCESS");
            } else {
                if (!List.of("PENDING_APPROVAL", "APPROVED").contains(status)) {
                    return;
                }
                String next = "APPROVED".equals(status) ? "CANCELLED" : "DRAFT";
                queryMapper.updatePurchaseStatus(event.tenantId(), event.bizId(), next,
                        LocalDateTime.now());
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
        AftPartStock locked = queryMapper.lockStock(
                current.tenantId(), current.currentStoreId(), warehouseId, skuId);
        List<AftPartStock> stocks = locked == null ? List.of() : List.of(locked);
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
        if (!partCatalogQuery.isActivePartSkuAuthorizedForStore(tenantId, storeId, skuId)) {
            throw BizException.forbidden("Store is not authorized for this part brand or SKU is inactive");
        }
    }

    private void requireWarehouse(long tenantId, long storeId, long warehouseId) {
        if (!partCatalogQuery.partWarehouseExists(tenantId, storeId, warehouseId)) {
            throw BizException.notFound("Part warehouse not found in the target store");
        }
    }

    private void requireOrderEntitiesActive(long tenantId, Map<String, Object> order) {
        supplierFacade.requireActive(tenantId, ((Number) order.get("supplier_id")).longValue());
        long targetStore = ((Number) order.get("target_store_id")).longValue();
        requireWarehouse(tenantId, targetStore, ((Number) order.get("warehouse_id")).longValue());
        List<Long> skus = queryMapper.listPurchaseSkuIds(tenantId,
                ((Number) order.get("id")).longValue());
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
        Map<String, Object> order = queryMapper.findPurchaseOrder(current.tenantId(), id);
        if (order == null) {
            throw BizException.notFound("Purchase order not found");
        }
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
        AftPartStock stock = withAllTenantScope(current, () ->
                queryMapper.lockStock(current.tenantId(), storeId, warehouseId, skuId));
        if (stock == null) {
            throw BizException.notFound("Stock not found for return");
        }
        return stock;
    }

    private void enrichSupplierNames(long tenantId, List<Map<String, Object>> rows) {
        List<Long> ids = rows.stream()
                .map(row -> row.get("supplier_id"))
                .filter(java.util.Objects::nonNull)
                .map(value -> ((Number) value).longValue())
                .distinct()
                .toList();
        Map<Long, String> names = partCatalogQuery.supplierNames(tenantId, ids);
        for (Map<String, Object> row : rows) {
            Object supplierId = row.get("supplier_id");
            if (supplierId != null) {
                row.put("supplier_name", names.get(((Number) supplierId).longValue()));
            }
        }
    }

    private void enrichPartSkuLabels(long tenantId, List<Map<String, Object>> rows, String skuField) {
        List<Map<String, Object>> skuRows = rows;
        List<Long> skuIds = rows.stream()
                .map(row -> row.get(skuField == null ? "part_sku_id" : skuField))
                .filter(java.util.Objects::nonNull)
                .map(value -> ((Number) value).longValue())
                .distinct()
                .toList();
        if (skuIds.isEmpty()) {
            return;
        }
        Map<Long, PartCatalogQuery.PartSkuInfo> info = new LinkedHashMap<>();
        for (Long skuId : skuIds) {
            info.put(skuId, partCatalogQuery.partSku(tenantId, skuId));
        }
        for (Map<String, Object> row : skuRows) {
            Object rawSku = row.get(skuField == null ? "part_sku_id" : skuField);
            if (rawSku != null) {
                PartCatalogQuery.PartSkuInfo sku = info.get(((Number) rawSku).longValue());
                if (sku != null) {
                    row.put("sku_name", sku.skuName());
                    if (row.containsKey("part_sku_id") && row.containsKey("sku_code")) {
                        row.put("sku_code", sku.skuCode());
                    }
                }
            }
        }
    }

    private <T> T withAllTenantScope(TenantContext.CurrentUser current, java.util.function.Supplier<T> action) {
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
