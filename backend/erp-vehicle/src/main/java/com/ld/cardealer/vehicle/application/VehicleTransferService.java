package com.ld.cardealer.vehicle.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.approval.api.ApprovalCompletedEvent;
import com.ld.cardealer.approval.api.ApprovalFacade;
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
import com.ld.cardealer.infra.security.DistributedLock;
import com.ld.cardealer.infra.security.LockKeys;
import com.ld.cardealer.infra.security.LockSupport;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.master.api.VehicleCatalogFacade;
import com.ld.cardealer.vehicle.api.VehicleFacade;
import com.ld.cardealer.vehicle.domain.TransferOrder;
import com.ld.cardealer.vehicle.domain.TransferOrderItem;
import com.ld.cardealer.vehicle.domain.VehicleUnit;
import com.ld.cardealer.vehicle.infrastructure.TransferOrderItemMapper;
import com.ld.cardealer.vehicle.infrastructure.TransferOrderMapper;
import com.ld.cardealer.vehicle.infrastructure.VehicleMapper;
import com.ld.cardealer.vehicle.infrastructure.VehicleDocumentQueryMapper;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

@Service
public class VehicleTransferService {

    public static final java.util.Map<String, DocumentTimeQuery.Field> TIME_FIELDS = java.util.Map.of(
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME),
            "shippedAt", new DocumentTimeQuery.Field("shippedAt", "shipped_at", DocumentTimeQuery.Kind.DATETIME),
            "receivedAt", new DocumentTimeQuery.Field("receivedAt", "received_at", DocumentTimeQuery.Kind.DATETIME));
    private static final Set<String> STATUSES = Set.of(
            "DRAFT", "PENDING_APPROVAL", "APPROVED", "SHIPPED", "RECEIVED", "CANCELLED");
    private static final Set<String> DIRECTIONS = Set.of("OUT", "IN");
    private static final Set<String> SORT_FIELDS = Set.of(
            "transferNo", "fromStoreId", "toStoreId", "totalCostCents", "status", "createdAt");
    private static final List<String> EXPORT_HEADERS = List.of(
            "调拨单号", "调出店", "调入店", "调拨成本(元)", "状态",
            "审批通过时间", "发车时间", "收车时间", "创建时间");

    public record CreateTransferRequest(long toStoreId, List<Long> vehicleUnitIds) {
    }

    public record TransferView(TransferOrder order, List<TransferOrderItem> items) {
    }

    private final TransferOrderMapper transferOrderMapper;
    private final TransferOrderItemMapper transferItemMapper;
    private final VehicleMapper vehicleMapper;
    private final VehicleCatalogFacade vehicleCatalogFacade;
    private final ApprovalFacade approvalFacade;
    private final ReceivableFacade receivableFacade;
    private final PayableFacade payableFacade;
    private final AuditService auditService;
    private final DistributedLock distributedLock;
    private final VehicleFacade vehicleFacade;
    private final VehicleDocumentQueryMapper documentQueryMapper;
    private final DocumentExportService documentExportService;

    public VehicleTransferService(TransferOrderMapper transferOrderMapper,
                                  TransferOrderItemMapper transferItemMapper,
                                  VehicleMapper vehicleMapper, VehicleCatalogFacade vehicleCatalogFacade,
                                  ApprovalFacade approvalFacade, ReceivableFacade receivableFacade,
                                  PayableFacade payableFacade, AuditService auditService,
                                  DistributedLock distributedLock, VehicleFacade vehicleFacade,
                                  VehicleDocumentQueryMapper documentQueryMapper,
                                  DocumentExportService documentExportService) {
        this.transferOrderMapper = transferOrderMapper;
        this.transferItemMapper = transferItemMapper;
        this.vehicleMapper = vehicleMapper;
        this.vehicleCatalogFacade = vehicleCatalogFacade;
        this.approvalFacade = approvalFacade;
        this.receivableFacade = receivableFacade;
        this.payableFacade = payableFacade;
        this.auditService = auditService;
        this.distributedLock = distributedLock;
        this.vehicleFacade = vehicleFacade;
        this.documentQueryMapper = documentQueryMapper;
        this.documentExportService = documentExportService;
    }

    public PageResult<TransferOrder> list(VehicleDocumentQuery request) {
        TenantContext.CurrentUser current = TenantContext.require();
        List<String> statuses = PageRequest.parseStatuses(request.status(), STATUSES).stream().toList();
        String direction = normalizeDirection(request.direction());
        VehicleDocumentQuery.TimeWindow window = VehicleDocumentQuery.TimeWindow.resolve(
                request.timeField(), request.startDate(), request.endDate(), TIME_FIELDS);
        String likeKeyword = request.likeKeyword();
        DocumentSort.Spec sort = DocumentSort.resolve(request.sortField(), request.sortOrder(), SORT_FIELDS);
        String sortField = DocumentSort.field(sort);
        boolean sortAsc = DocumentSort.asc(sort);
        boolean withTotal = request.withTotal() == null || request.withTotal();
        long total = withTotal
                ? Objects.requireNonNullElse(documentQueryMapper.countTransfers(
                        current.tenantId(), current.currentStoreId(), statuses, direction, likeKeyword,
                        window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                        window.dateTimeStart("shippedAt"), window.dateTimeEnd("shippedAt"),
                        window.dateTimeStart("receivedAt"), window.dateTimeEnd("receivedAt")), 0L)
                : 0L;
        List<TransferOrder> items = documentQueryMapper.listTransfers(
                current.tenantId(), current.currentStoreId(), statuses, direction, likeKeyword,
                window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                window.dateTimeStart("shippedAt"), window.dateTimeEnd("shippedAt"),
                window.dateTimeStart("receivedAt"), window.dateTimeEnd("receivedAt"),
                request.page().size(), request.page().offset(), sortField, sortAsc);
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalCount", withTotal ? total : null);
        if (current.canViewVehicleCost()) {
            Long cost = documentQueryMapper.sumTransferCost(
                    current.tenantId(), current.currentStoreId(), statuses, direction, likeKeyword,
                    window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                    window.dateTimeStart("shippedAt"), window.dateTimeEnd("shippedAt"),
                    window.dateTimeStart("receivedAt"), window.dateTimeEnd("receivedAt"));
            summary.put("totalCostCents", String.valueOf(cost == null ? 0L : cost));
        }
        return PageResult.of(items, total, request.page().page(), request.page().size(), summary);
    }

    public ResponseEntity<StreamingResponseBody> export(VehicleDocumentQuery request) {
        TenantContext.CurrentUser current = TenantContext.require();
        List<String> statuses = PageRequest.parseStatuses(request.status(), STATUSES).stream().toList();
        String direction = normalizeDirection(request.direction());
        VehicleDocumentQuery.TimeWindow window = VehicleDocumentQuery.TimeWindow.resolve(
                request.timeField(), request.startDate(), request.endDate(), TIME_FIELDS);
        String likeKeyword = request.likeKeyword();
        DocumentSort.Spec sort = DocumentSort.resolve(request.sortField(), request.sortOrder(), SORT_FIELDS);
        String sortField = DocumentSort.field(sort);
        boolean sortAsc = DocumentSort.asc(sort);
        boolean canViewCost = current.canViewVehicleCost();
        List<String> headers = canViewCost ? EXPORT_HEADERS
                : EXPORT_HEADERS.stream().filter(header -> !header.equals("调拨成本(元)")).toList();
        Map<String, Object> filters = new LinkedHashMap<>();
        filters.put("status", request.status());
        filters.put("direction", direction);
        filters.put("keyword", request.keyword());
        filters.put("timeField", request.timeField());
        filters.put("startDate", request.startDate());
        filters.put("endDate", request.endDate());
        return documentExportService.export(
                "VEHICLE", "VEH_TRANSFER_ORDER", "veh_transfers", filters, headers,
                order -> transferCsvRow(order, canViewCost),
                () -> Objects.requireNonNullElse(documentQueryMapper.countTransfers(
                        current.tenantId(), current.currentStoreId(), statuses, direction, likeKeyword,
                        window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                        window.dateTimeStart("shippedAt"), window.dateTimeEnd("shippedAt"),
                        window.dateTimeStart("receivedAt"), window.dateTimeEnd("receivedAt")), 0L),
                (page, size) -> documentQueryMapper.listTransfers(
                        current.tenantId(), current.currentStoreId(), statuses, direction, likeKeyword,
                        window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                        window.dateTimeStart("shippedAt"), window.dateTimeEnd("shippedAt"),
                        window.dateTimeStart("receivedAt"), window.dateTimeEnd("receivedAt"),
                        size, (long) (page - 1) * size, sortField, sortAsc));
    }

    private String normalizeDirection(String direction) {
        if (direction == null || direction.isBlank()) {
            return null;
        }
        String normalized = direction.trim().toUpperCase(Locale.ROOT);
        if (!DIRECTIONS.contains(normalized)) {
            throw BizException.badRequest("Unsupported direction: " + direction);
        }
        return normalized;
    }

    private List<?> transferCsvRow(TransferOrder order, boolean canViewCost) {
        List<Object> cells = new ArrayList<>();
        cells.add(nullToEmpty(order.getTransferNo()));
        cells.add(order.getFromStoreId() == null ? "" : String.valueOf(order.getFromStoreId()));
        cells.add(order.getToStoreId() == null ? "" : String.valueOf(order.getToStoreId()));
        if (canViewCost) {
            cells.add(CsvExportWriter.formatCents(order.getTotalCostCents()));
        }
        cells.add(nullToEmpty(order.getStatus()));
        cells.add(formatDateTime(order.getApprovedAt()));
        cells.add(formatDateTime(order.getShippedAt()));
        cells.add(formatDateTime(order.getReceivedAt()));
        cells.add(formatDateTime(order.getCreatedAt()));
        return cells;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String formatDateTime(LocalDateTime value) {
        return value == null ? "" : value.toString().replace('T', ' ');
    }

    public TransferView detail(long transferId) {
        TenantContext.CurrentUser current = TenantContext.require();
        TransferOrder order = requireTransfer(current, transferId);
        List<TransferOrderItem> items = transferItemMapper.selectList(
                new LambdaQueryWrapper<TransferOrderItem>()
                        .eq(TransferOrderItem::getTransferOrderId, transferId)
                        .orderByAsc(TransferOrderItem::getId));
        return new TransferView(order, items);
    }

    @Transactional
    public TransferView create(CreateTransferRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "WAREHOUSE_KEEPER", "STORE_GM")) {
            throw BizException.forbidden("Current role cannot create vehicle transfers");
        }
        if (request.toStoreId() <= 0 || request.toStoreId() == current.currentStoreId()) {
            throw BizException.badRequest("toStoreId must be a different store");
        }
        List<VehicleUnit> units = new ArrayList<>();
        if (request.vehicleUnitIds() == null || request.vehicleUnitIds().isEmpty()) {
            throw BizException.badRequest("At least one vehicleUnitId is required");
        }
        long totalCost = 0;
        for (Long vehicleId : request.vehicleUnitIds()) {
            VehicleUnit unit = vehicleMapper.selectById(vehicleId);
            if (unit == null || !unit.getTenantId().equals(current.tenantId())
                    || !unit.getStoreId().equals(current.currentStoreId())) {
                throw BizException.notFound("Vehicle is not in the current store: " + vehicleId);
            }
            if (!"IN_STOCK".equals(unit.getStatus())) {
                throw BizException.conflict("Vehicle " + unit.getVin() + " is not available for transfer");
            }
            if ("DAMAGED_LOCKED".equals(unit.getDamageStatus())) {
                throw BizException.conflict("Vehicle " + unit.getVin() + " is locked because of transport damage");
            }
            vehicleCatalogFacade.requireAuthorizedSku(current.tenantId(), request.toStoreId(),
                    unit.getVehicleSkuId());
            units.add(unit);
            totalCost += unit.getPurchasePriceCents() == null ? 0L : unit.getPurchasePriceCents();
        }
        long transferId = IdWorker.getId();
        LocalDateTime now = LocalDateTime.now();
        TransferOrder order = new TransferOrder();
        order.setId(transferId);
        order.setTenantId(current.tenantId());
        order.setStoreId(current.currentStoreId());
        order.setTransferNo("VT-" + transferId);
        order.setFromStoreId(current.currentStoreId());
        order.setToStoreId(request.toStoreId());
        order.setTotalCostCents(totalCost);
        order.setStatus("DRAFT");
        order.setCreatedBy(current.userId());
        order.setCreatedAt(now);
        order.setUpdatedAt(now);
        transferOrderMapper.insert(order);
        for (VehicleUnit unit : units) {
            TransferOrderItem item = new TransferOrderItem();
            item.setId(IdWorker.getId());
            item.setTenantId(current.tenantId());
            item.setStoreId(current.currentStoreId());
            item.setTransferOrderId(transferId);
            item.setVehicleUnitId(unit.getId());
            item.setVin(unit.getVin());
            item.setVehicleSkuId(unit.getVehicleSkuId());
            item.setCostCents(unit.getPurchasePriceCents() == null ? 0L : unit.getPurchasePriceCents());
            item.setStatus("DRAFT");
            item.setCreatedAt(now);
            transferItemMapper.insert(item);
        }
        auditService.record("WRITE", "VEHICLE_TRANSFER_CREATED", "VEHICLE_TRANSFER", transferId,
                order.getTransferNo(), null, "Vehicle transfer draft created", "SUCCESS");
        return detail(transferId);
    }

    @Transactional
    public TransferView submit(long transferId) {
        TenantContext.CurrentUser current = TenantContext.require();
        TransferOrder order = requireTransfer(current, transferId);
        if (!"DRAFT".equals(order.getStatus())) {
            throw BizException.conflict("Transfer order must be DRAFT before submission");
        }
        ApprovalFacade.ApprovalResult approval = approvalFacade.request(
                new ApprovalFacade.ApprovalRequest(
                        "VEH_TRANSFER", transferId, order.getTransferNo(),
                        "整车跨店调拨 " + order.getTransferNo(),
                        "{\"from_store_id\":" + order.getFromStoreId()
                                + ",\"to_store_id\":" + order.getToStoreId() + "}",
                        Map.of("store_id", order.getToStoreId()),
                        "REJECT_PENDING", order.getFromStoreId()));
        order.setApprovalInstanceId(approval.instanceId());
        order.setStatus("PENDING_APPROVAL");
        order.setUpdatedAt(LocalDateTime.now());
        transferOrderMapper.updateById(order);
        auditService.record("WRITE", "VEHICLE_TRANSFER_SUBMITTED", "VEHICLE_TRANSFER", transferId,
                order.getTransferNo(), null, "Transfer submitted " + approval.instanceId(), "SUCCESS");
        return detail(transferId);
    }

    @Transactional
    @PeriodGuard
    public TransferView ship(long transferId) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "WAREHOUSE_KEEPER", "STORE_GM")) {
            throw BizException.forbidden("Current role cannot ship a vehicle transfer");
        }
        TransferOrder order = requireTransfer(current, transferId);
        if (!order.getFromStoreId().equals(current.currentStoreId())) {
            throw BizException.forbidden("Only the from-store can ship this transfer");
        }
        if (!"APPROVED".equals(order.getStatus())) {
            throw BizException.conflict("Transfer order must be APPROVED before shipping");
        }
        List<TransferOrderItem> items = transferItemMapper.selectList(
                new LambdaQueryWrapper<TransferOrderItem>().eq(TransferOrderItem::getTransferOrderId, transferId));
        for (TransferOrderItem item : items) {
            VehicleUnit unit = vehicleMapper.selectById(item.getVehicleUnitId());
            if (unit == null || !unit.getStoreId().equals(current.currentStoreId())) {
                throw BizException.notFound("Vehicle is not in the from-store");
            }
            if (!"IN_STOCK".equals(unit.getStatus())) {
                throw BizException.conflict("Vehicle is not IN_STOCK: " + unit.getVin());
            }
            if ("DAMAGED_LOCKED".equals(unit.getDamageStatus())) {
                throw BizException.conflict("Vehicle " + unit.getVin() + " is locked because of transport damage");
            }
            DistributedLock.LockHandle lock = distributedLock.tryAcquire(
                    LockKeys.vehicle(current.tenantId(), unit.getVin()), Duration.ofSeconds(15));
            if (lock == null) {
                throw BizException.conflict("Vehicle is busy; retry later");
            }
            LockSupport.releaseAfterTransaction(lock);
            vehicleFacade.lockForTransfer(current.tenantId(), current.currentStoreId(),
                    unit.getId(), transferId);
            item.setStatus("SHIPPED");
            transferItemMapper.updateById(item);
        }
        order.setStatus("SHIPPED");
        order.setShippedAt(LocalDateTime.now());
        order.setUpdatedAt(LocalDateTime.now());
        transferOrderMapper.updateById(order);
        auditService.record("WRITE", "VEHICLE_TRANSFER_SHIPPED", "VEHICLE_TRANSFER", transferId,
                order.getTransferNo(), null, "Vehicle transfer shipped", "SUCCESS");
        return detail(transferId);
    }

    @Transactional
    public TransferView cancel(long transferId, String reason) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "WAREHOUSE_KEEPER", "STORE_GM")) {
            throw BizException.forbidden("Current role cannot cancel vehicle transfers");
        }
        TransferOrder order = requireTransfer(current, transferId);
        if (!List.of("DRAFT", "PENDING_APPROVAL", "APPROVED").contains(order.getStatus())) {
            throw BizException.conflict("Transfer order cannot be cancelled from " + order.getStatus());
        }
        order.setStatus("CANCELLED");
        order.setCancelledAt(LocalDateTime.now());
        order.setUpdatedAt(LocalDateTime.now());
        transferOrderMapper.updateById(order);
        auditService.record("WRITE", "VEHICLE_TRANSFER_CANCELLED", "VEHICLE_TRANSFER", transferId,
                order.getTransferNo(), null,
                "Vehicle transfer cancelled: " + (reason == null ? "" : reason), "SUCCESS");
        return detail(transferId);
    }

    @Transactional
    @PeriodGuard
    public TransferView receive(long transferId) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "WAREHOUSE_KEEPER", "STORE_GM")) {
            throw BizException.forbidden("Current role cannot receive a vehicle transfer");
        }
        TransferOrder order = transferOrderMapper.selectById(transferId);
        if (order == null || !order.getTenantId().equals(current.tenantId())
                || !order.getToStoreId().equals(current.currentStoreId())) {
            throw BizException.notFound("Transfer order is not in the current store");
        }
        if (!"SHIPPED".equals(order.getStatus())) {
            throw BizException.conflict("Transfer order must be SHIPPED before receiving");
        }
        List<TransferOrderItem> items = transferItemMapper.selectList(
                new LambdaQueryWrapper<TransferOrderItem>().eq(TransferOrderItem::getTransferOrderId, transferId));
        for (TransferOrderItem item : items) {
            vehicleCatalogFacade.requireAuthorizedSku(current.tenantId(), current.currentStoreId(),
                    item.getVehicleSkuId());
            receiveVehicleForTransfer(current, order, item, transferId);
            item.setStatus("RECEIVED");
            transferItemMapper.updateById(item);
        }
        if (order.getTotalCostCents() != null && order.getTotalCostCents() > 0) {
            receivableFacade.createForTransfer(current.tenantId(), order.getFromStoreId(),
                    order.getToStoreId(), transferId, order.getTotalCostCents());
            payableFacade.createForTransfer(current.tenantId(), order.getToStoreId(),
                    order.getFromStoreId(), transferId, order.getTotalCostCents());
        }
        order.setStatus("RECEIVED");
        order.setReceivedAt(LocalDateTime.now());
        order.setUpdatedAt(LocalDateTime.now());
        transferOrderMapper.updateById(order);
        auditService.record("WRITE", "VEHICLE_TRANSFER_RECEIVED", "VEHICLE_TRANSFER", transferId,
                order.getTransferNo(), null, "Vehicle transfer received", "SUCCESS");
        return detail(transferId);
    }

    private void receiveVehicleForTransfer(TenantContext.CurrentUser current, TransferOrder order,
                                           TransferOrderItem item, long transferId) {
        withAllTenantScope(current, () -> {
            VehicleUnit unit = vehicleMapper.findTransferLocked(current.tenantId(),
                    item.getVehicleUnitId(), transferId);
            if (unit == null) {
                VehicleUnit existing = vehicleMapper.selectById(item.getVehicleUnitId());
                if (existing != null && !"TRANSFER_LOCKED".equals(existing.getStatus())) {
                    throw BizException.conflict("Vehicle is not transfer-locked: " + item.getVin());
                }
                throw BizException.conflict("Vehicle is not transfer-locked: " + item.getVin());
            }
            if (unit.getPurchasePriceCents() != null
                    && !unit.getPurchasePriceCents().equals(item.getCostCents())) {
                throw BizException.conflict("Transfer cost does not match vehicle cost");
            }
            int updated = vehicleMapper.receiveTransferUnit(current.tenantId(),
                    order.getToStoreId(), unit.getId(), transferId);
            if (updated == 0) {
                throw BizException.conflict("Vehicle was changed by another session; refresh and retry");
            }
            vehicleMapper.insertTxn(IdWorker.getId(), current.tenantId(), order.getToStoreId(),
                    unit.getId(), unit.getVin(), "TRANSFER_IN", "TRANSFER_LOCKED", "IN_STOCK",
                    "VEHICLE_TRANSFER", transferId, "Vehicle received from transfer",
                    LocalDateTime.now());
            return null;
        });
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

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onApprovalCompleted(ApprovalCompletedEvent event) {
        if (!"VEH_TRANSFER".equals(event.bizType())) {
            return;
        }
        TenantContext.CurrentUser previous = TenantContext.peek();
        TenantContext.set(new TenantContext.CurrentUser(event.tenantId(), 0L, "SYSTEM",
                event.storeId(), List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
        try {
            TransferOrder order = transferOrderMapper.selectById(event.bizId());
            if (order == null || !"PENDING_APPROVAL".equals(order.getStatus())) {
                return;
            }
            order.setStatus(event.approved() ? "APPROVED" : "CANCELLED");
            if (event.approved()) {
                order.setApprovedAt(LocalDateTime.now());
            } else {
                order.setCancelledAt(LocalDateTime.now());
            }
            order.setUpdatedAt(LocalDateTime.now());
            transferOrderMapper.updateById(order);
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }

    private TransferOrder requireTransfer(TenantContext.CurrentUser current, long transferId) {
        TransferOrder order = transferOrderMapper.selectById(transferId);
        if (order == null || !order.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Transfer order not found");
        }
        if (!current.hasAllTenantScope()
                && !order.getFromStoreId().equals(current.currentStoreId())
                && !order.getToStoreId().equals(current.currentStoreId())) {
            throw BizException.notFound("Transfer order is not in the current store");
        }
        return order;
    }
}
