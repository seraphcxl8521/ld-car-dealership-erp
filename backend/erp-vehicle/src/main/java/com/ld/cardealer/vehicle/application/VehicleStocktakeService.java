package com.ld.cardealer.vehicle.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.DocumentSort;
import com.ld.cardealer.common.DocumentTimeQuery;
import com.ld.cardealer.common.PageRequest;
import com.ld.cardealer.common.PageResult;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.export.DocumentExportService;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.vehicle.domain.StocktakeOrder;
import com.ld.cardealer.vehicle.domain.StocktakeOrderItem;
import com.ld.cardealer.vehicle.domain.VehicleUnit;
import com.ld.cardealer.vehicle.infrastructure.StocktakeOrderItemMapper;
import com.ld.cardealer.vehicle.infrastructure.StocktakeOrderMapper;
import com.ld.cardealer.vehicle.infrastructure.VehicleMapper;
import com.ld.cardealer.vehicle.infrastructure.VehicleDocumentQueryMapper;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.time.LocalDateTime;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
public class VehicleStocktakeService {

    public static final java.util.Map<String, DocumentTimeQuery.Field> TIME_FIELDS = java.util.Map.of(
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME),
            "stocktakeDate", new DocumentTimeQuery.Field("stocktakeDate",
                    "stocktake_date", DocumentTimeQuery.Kind.DATE),
            "completedAt", new DocumentTimeQuery.Field("completedAt", "completed_at", DocumentTimeQuery.Kind.DATETIME));
    private static final Set<String> STATUSES = Set.of("IN_PROGRESS", "COMPLETED", "CANCELLED");
    private static final Set<String> SORT_FIELDS = Set.of(
            "stocktakeNo", "isBlind", "bookCount", "countedCount", "gainCount", "lossCount",
            "status", "stocktakeDate", "createdAt");
    private static final List<String> EXPORT_HEADERS = List.of(
            "盘点单号", "是否盲盘", "账面数量", "实盘数量", "盘盈", "盘亏",
            "状态", "盘点基准日", "完成时间", "创建时间");

    public record CountRequest(List<String> countedVins) {
    }

    public record StocktakeView(StocktakeOrder order, List<StocktakeOrderItem> items,
                                List<Map<String, Object>> diffs) {
    }

    private final StocktakeOrderMapper stocktakeMapper;
    private final StocktakeOrderItemMapper itemMapper;
    private final VehicleMapper vehicleMapper;
    private final AuditService auditService;
    private final VehicleDocumentQueryMapper documentQueryMapper;
    private final DocumentExportService documentExportService;

    public VehicleStocktakeService(StocktakeOrderMapper stocktakeMapper,
                                   StocktakeOrderItemMapper itemMapper,
                                   VehicleMapper vehicleMapper, AuditService auditService,
                                   VehicleDocumentQueryMapper documentQueryMapper,
                                   DocumentExportService documentExportService) {
        this.stocktakeMapper = stocktakeMapper;
        this.itemMapper = itemMapper;
        this.vehicleMapper = vehicleMapper;
        this.auditService = auditService;
        this.documentQueryMapper = documentQueryMapper;
        this.documentExportService = documentExportService;
    }

    public PageResult<StocktakeOrder> list(VehicleDocumentQuery request) {
        TenantContext.CurrentUser current = TenantContext.require();
        List<String> statuses = PageRequest.parseStatuses(request.status(), STATUSES).stream().toList();
        VehicleDocumentQuery.TimeWindow window = VehicleDocumentQuery.TimeWindow.resolve(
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
        List<StocktakeOrder> items = documentQueryMapper.listStocktakes(
                current.tenantId(), current.currentStoreId(), statuses, likeKeyword,
                window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                window.dateStart("stocktakeDate"), window.dateEnd("stocktakeDate"),
                window.dateTimeStart("completedAt"), window.dateTimeEnd("completedAt"),
                request.page().size(), request.page().offset(), sortField, sortAsc);
        return PageResult.of(items, total, request.page().page(), request.page().size());
    }

    public ResponseEntity<StreamingResponseBody> export(VehicleDocumentQuery request) {
        TenantContext.CurrentUser current = TenantContext.require();
        List<String> statuses = PageRequest.parseStatuses(request.status(), STATUSES).stream().toList();
        VehicleDocumentQuery.TimeWindow window = VehicleDocumentQuery.TimeWindow.resolve(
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
                "VEHICLE", "VEH_STOCKTAKE_ORDER", "veh_stocktakes", filters, EXPORT_HEADERS,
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

    private List<?> stocktakeCsvRow(StocktakeOrder order) {
        List<Object> cells = new ArrayList<>();
        cells.add(nullToEmpty(order.getStocktakeNo()));
        cells.add(Boolean.TRUE.equals(order.getIsBlind()) ? "是" : "否");
        cells.add(order.getBookCount() == null ? "" : order.getBookCount());
        cells.add(order.getCountedCount() == null ? "" : order.getCountedCount());
        cells.add(order.getGainCount() == null ? "" : order.getGainCount());
        cells.add(order.getLossCount() == null ? "" : order.getLossCount());
        cells.add(nullToEmpty(order.getStatus()));
        cells.add(order.getStocktakeDate() == null ? "" : order.getStocktakeDate().toString());
        cells.add(formatDateTime(order.getCompletedAt()));
        cells.add(formatDateTime(order.getCreatedAt()));
        return cells;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String formatDateTime(LocalDateTime value) {
        return value == null ? "" : value.toString().replace('T', ' ');
    }

    public StocktakeView detail(long stocktakeId) {
        TenantContext.CurrentUser current = TenantContext.require();
        StocktakeOrder order = requireOrder(current, stocktakeId);
        List<StocktakeOrderItem> items = itemMapper.selectList(
                new LambdaQueryWrapper<StocktakeOrderItem>()
                        .eq(StocktakeOrderItem::getStocktakeId, stocktakeId)
                        .orderByAsc(StocktakeOrderItem::getId));
        boolean blindInProgress = Boolean.TRUE.equals(order.getIsBlind())
                && "IN_PROGRESS".equals(order.getStatus());
        if (blindInProgress) {
            order.setBookCount(null);
            List<StocktakeOrderItem> countedItems = new ArrayList<>();
            for (StocktakeOrderItem item : items) {
                if (Boolean.TRUE.equals(item.getCountedPresent())) {
                    StocktakeOrderItem visible = new StocktakeOrderItem();
                    visible.setId(item.getId());
                    visible.setStocktakeId(item.getStocktakeId());
                    visible.setVin(item.getVin());
                    visible.setBookPresent(null);
                    visible.setCountedPresent(true);
                    visible.setDiffType("COUNTED");
                    visible.setCreatedAt(item.getCreatedAt());
                    countedItems.add(visible);
                }
            }
            return new StocktakeView(order, countedItems, List.of());
        }
        return new StocktakeView(order, items, calculateDiffs(items));
    }

    @Transactional
    public StocktakeView create(boolean blind) {
        return create(blind, null);
    }

    @Transactional
    public StocktakeView create(boolean blind, LocalDate stocktakeDate) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current);
        List<VehicleUnit> bookVehicles = vehicleMapper.selectList(new LambdaQueryWrapper<VehicleUnit>()
                .eq(VehicleUnit::getTenantId, current.tenantId())
                .eq(VehicleUnit::getStoreId, current.currentStoreId())
                .in(VehicleUnit::getStatus, List.of("IN_STOCK", "SALES_LOCKED", "TRANSFER_LOCKED"))
                .orderByAsc(VehicleUnit::getId));
        LocalDateTime now = LocalDateTime.now();
        long stocktakeId = IdWorker.getId();
        StocktakeOrder order = new StocktakeOrder();
        order.setId(stocktakeId);
        order.setTenantId(current.tenantId());
        order.setStoreId(current.currentStoreId());
        order.setStocktakeNo("VST-" + stocktakeId);
        order.setIsBlind(blind);
        order.setBookCount(bookVehicles.size());
        order.setCountedCount(0);
        order.setGainCount(0);
        order.setLossCount(0);
        order.setStatus("IN_PROGRESS");
        order.setStocktakeDate(stocktakeDate == null ? LocalDate.now() : stocktakeDate);
        order.setCreatedBy(current.userId());
        order.setCreatedAt(now);
        order.setUpdatedAt(now);
        stocktakeMapper.insert(order);
        for (VehicleUnit unit : bookVehicles) {
            StocktakeOrderItem item = new StocktakeOrderItem();
            item.setId(IdWorker.getId());
            item.setTenantId(current.tenantId());
            item.setStoreId(current.currentStoreId());
            item.setStocktakeId(stocktakeId);
            item.setVehicleUnitId(unit.getId());
            item.setVin(unit.getVin());
            item.setBookPresent(true);
            item.setCountedPresent(false);
            item.setDiffType("LOSS");
            item.setCreatedAt(now);
            itemMapper.insert(item);
        }
        auditService.record("WRITE", "VEHICLE_STOCKTAKE_CREATED", "VEHICLE_STOCKTAKE", stocktakeId,
                order.getStocktakeNo(), null, "Vehicle blind stocktake started", "SUCCESS");
        return detail(stocktakeId);
    }

    @Transactional
    public StocktakeView count(long stocktakeId, CountRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current);
        StocktakeOrder order = requireOrder(current, stocktakeId);
        if (!"IN_PROGRESS".equals(order.getStatus())) {
            throw BizException.conflict("Stocktake is not IN_PROGRESS");
        }
        if (request == null || request.countedVins() == null) {
            throw BizException.badRequest("countedVins is required");
        }
        List<StocktakeOrderItem> existing = itemMapper.selectList(
                new LambdaQueryWrapper<StocktakeOrderItem>()
                        .eq(StocktakeOrderItem::getStocktakeId, stocktakeId)
                        .orderByAsc(StocktakeOrderItem::getId));
        Map<String, StocktakeOrderItem> bookByVin = new LinkedHashMap<>();
        for (StocktakeOrderItem item : existing) {
            if (Boolean.TRUE.equals(item.getBookPresent())) {
                bookByVin.put(item.getVin(), item);
            }
        }
        LocalDateTime now = LocalDateTime.now();
        for (StocktakeOrderItem item : existing) {
            if (!Boolean.TRUE.equals(item.getBookPresent())) {
                itemMapper.deleteById(item.getId());
            }
        }
        java.util.Set<String> counted = new java.util.LinkedHashSet<>();
        for (String rawVin : request.countedVins()) {
            if (rawVin == null || rawVin.isBlank()) {
                throw BizException.badRequest("counted VIN cannot be blank");
            }
            counted.add(rawVin.trim());
        }
        for (String vin : counted) {
            StocktakeOrderItem item = bookByVin.get(vin);
            if (item == null) {
                item = new StocktakeOrderItem();
                item.setId(IdWorker.getId());
                item.setTenantId(current.tenantId());
                item.setStoreId(current.currentStoreId());
                item.setStocktakeId(stocktakeId);
                item.setVin(vin);
                item.setBookPresent(false);
                item.setCountedPresent(true);
                item.setDiffType("GAIN");
                item.setCreatedAt(now);
                itemMapper.insert(item);
            } else {
                item.setCountedPresent(true);
                item.setDiffType("MATCH");
                itemMapper.updateById(item);
            }
        }
        order.setCountedCount(counted.size());
        order.setUpdatedAt(now);
        stocktakeMapper.updateById(order);
        auditService.record("WRITE", "VEHICLE_STOCKTAKE_COUNTED", "VEHICLE_STOCKTAKE", stocktakeId,
                order.getStocktakeNo(), null, "Recorded " + counted.size() + " counted VINs", "SUCCESS");
        return detail(stocktakeId);
    }

    @Transactional
    public StocktakeView complete(long stocktakeId) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current);
        StocktakeOrder order = requireOrder(current, stocktakeId);
        if (!"IN_PROGRESS".equals(order.getStatus())) {
            throw BizException.conflict("Stocktake is not IN_PROGRESS");
        }
        List<StocktakeOrderItem> items = itemMapper.selectList(
                new LambdaQueryWrapper<StocktakeOrderItem>()
                        .eq(StocktakeOrderItem::getStocktakeId, stocktakeId)
                        .orderByAsc(StocktakeOrderItem::getId));
        int gain = 0;
        int loss = 0;
        for (StocktakeOrderItem item : items) {
            boolean book = Boolean.TRUE.equals(item.getBookPresent());
            boolean counted = Boolean.TRUE.equals(item.getCountedPresent());
            if (book && counted) {
                item.setDiffType("MATCH");
            } else if (book) {
                item.setDiffType("LOSS");
                loss++;
            } else {
                item.setDiffType("GAIN");
                gain++;
            }
            itemMapper.updateById(item);
        }
        if (order.getBookCount() == null || order.getBookCount() > 0) {
            order.setLossCount(loss);
        } else {
            order.setLossCount(0);
        }
        order.setGainCount(gain);
        order.setStatus("COMPLETED");
        order.setCompletedBy(current.userId());
        order.setCompletedAt(LocalDateTime.now());
        order.setUpdatedAt(LocalDateTime.now());
        stocktakeMapper.updateById(order);
        auditService.record("WRITE", "VEHICLE_STOCKTAKE_COMPLETED", "VEHICLE_STOCKTAKE", stocktakeId,
                order.getStocktakeNo(), null,
                "Stocktake completed: gain " + gain + ", loss " + loss, "SUCCESS");
        return detail(stocktakeId);
    }

    @Transactional
    public StocktakeView cancel(long stocktakeId) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current);
        StocktakeOrder order = requireOrder(current, stocktakeId);
        if (!"IN_PROGRESS".equals(order.getStatus())) {
            throw BizException.conflict("Stocktake is not IN_PROGRESS");
        }
        order.setStatus("CANCELLED");
        order.setCancelledAt(LocalDateTime.now());
        order.setUpdatedAt(LocalDateTime.now());
        stocktakeMapper.updateById(order);
        auditService.record("WRITE", "VEHICLE_STOCKTAKE_CANCELLED", "VEHICLE_STOCKTAKE", stocktakeId,
                order.getStocktakeNo(), null, "Vehicle stocktake cancelled", "SUCCESS");
        return detail(stocktakeId);
    }

    private List<Map<String, Object>> calculateDiffs(List<StocktakeOrderItem> items) {
        List<Map<String, Object>> diffs = new ArrayList<>();
        for (StocktakeOrderItem item : items) {
            if (!"MATCH".equals(item.getDiffType())) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("vin", item.getVin());
                row.put("diffType", item.getDiffType());
                row.put("bookPresent", item.getBookPresent());
                row.put("countedPresent", item.getCountedPresent());
                diffs.add(row);
            }
        }
        return diffs;
    }

    private StocktakeOrder requireOrder(TenantContext.CurrentUser current, long stocktakeId) {
        StocktakeOrder order = stocktakeMapper.selectById(stocktakeId);
        if (order == null || !order.getTenantId().equals(current.tenantId())
                || !order.getStoreId().equals(current.currentStoreId())) {
            throw BizException.notFound("Stocktake order not found in the current store");
        }
        return order;
    }

    private void requireRole(TenantContext.CurrentUser current) {
        if (!current.hasAnyRole("GROUP_ADMIN", "WAREHOUSE_KEEPER", "STORE_GM")) {
            throw BizException.forbidden("Current role cannot perform vehicle stocktake");
        }
    }
}
