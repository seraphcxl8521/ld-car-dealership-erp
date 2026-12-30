package com.ld.cardealer.vehicle.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.CsvExportWriter;
import com.ld.cardealer.common.DocumentSort;
import com.ld.cardealer.common.DocumentTimeQuery;
import com.ld.cardealer.common.PageRequest;
import com.ld.cardealer.common.PageResult;
import com.ld.cardealer.approval.api.ApprovalCompletedEvent;
import com.ld.cardealer.approval.api.ApprovalFacade;
import com.ld.cardealer.finance.api.PayableFacade;
import com.ld.cardealer.finance.domain.Payable;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.cost.VehicleCostRecorder;
import com.ld.cardealer.infra.export.DocumentExportService;
import com.ld.cardealer.infra.period.PeriodGuard;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.master.api.VehicleCatalogFacade;
import com.ld.cardealer.vehicle.domain.PurchaseOrder;
import com.ld.cardealer.vehicle.domain.PurchaseOrderItem;
import com.ld.cardealer.vehicle.domain.VehicleUnit;
import com.ld.cardealer.vehicle.infrastructure.PurchaseItemMapper;
import com.ld.cardealer.vehicle.infrastructure.PurchaseMapper;
import com.ld.cardealer.vehicle.infrastructure.VehicleMapper;
import com.ld.cardealer.vehicle.infrastructure.VehicleDocumentQueryMapper;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.time.LocalDateTime;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Service
public class PurchaseService {

    public static final java.util.Map<String, DocumentTimeQuery.Field> TIME_FIELDS = java.util.Map.of(
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME),
            "approvedAt", new DocumentTimeQuery.Field("approvedAt", "approved_at", DocumentTimeQuery.Kind.DATETIME),
            "expectedArrivalDate", new DocumentTimeQuery.Field("expectedArrivalDate",
                    "expected_arrival_date", DocumentTimeQuery.Kind.DATE),
            "completedAt", new DocumentTimeQuery.Field("completedAt", "completed_at", DocumentTimeQuery.Kind.DATETIME));
    private static final Set<String> STATUSES = Set.of(
            "DRAFT", "PENDING_APPROVAL", "APPROVED", "PARTIAL_RECEIVED", "COMPLETED", "CANCELLED");
    private static final Set<String> SORT_FIELDS = Set.of(
            "poNo", "supplierName", "totalAmountCents", "status", "createdAt");
    private static final List<String> EXPORT_HEADERS = List.of(
            "采购单号", "供应商", "采购总额(元)", "状态", "审批通过时间", "预计到车日", "完成时间", "创建时间");

    public record InboundRequest(String vin, long vehicleSkuId, long purchasePriceCents) {
    }

    public record CreatePurchaseLine(String vin, long vehicleSkuId, long unitPriceCents) {
    }

    public record CreatePurchaseRequest(String supplierName, LocalDate expectedArrivalDate,
                                        List<CreatePurchaseLine> items) {
        public CreatePurchaseRequest(String supplierName, List<CreatePurchaseLine> items) {
            this(supplierName, null, items);
        }
    }

    public record ReceiveLine(long poItemId, String damageStatus) {
    }

    public record ReceiveRequest(List<ReceiveLine> items) {
    }

    public record PurchaseDetail(PurchaseOrder order, List<PurchaseOrderItem> items) {
    }

    private final PurchaseMapper purchaseMapper;
    private final PurchaseItemMapper purchaseItemMapper;
    private final VehicleMapper vehicleMapper;
    private final AuditService auditService;
    private final VehicleCatalogFacade vehicleCatalogFacade;
    private final VehicleCostRecorder vehicleCostRecorder;
    private final ApprovalFacade approvalFacade;
    private final PayableFacade payableFacade;
    private final VehicleDocumentQueryMapper documentQueryMapper;
    private final DocumentExportService documentExportService;

    public PurchaseService(PurchaseMapper purchaseMapper, PurchaseItemMapper purchaseItemMapper,
                           VehicleMapper vehicleMapper, AuditService auditService,
                           VehicleCatalogFacade vehicleCatalogFacade,
                           VehicleCostRecorder vehicleCostRecorder,
                           ApprovalFacade approvalFacade, PayableFacade payableFacade,
                           VehicleDocumentQueryMapper documentQueryMapper,
                           DocumentExportService documentExportService) {
        this.purchaseMapper = purchaseMapper;
        this.purchaseItemMapper = purchaseItemMapper;
        this.vehicleMapper = vehicleMapper;
        this.auditService = auditService;
        this.vehicleCatalogFacade = vehicleCatalogFacade;
        this.vehicleCostRecorder = vehicleCostRecorder;
        this.approvalFacade = approvalFacade;
        this.payableFacade = payableFacade;
        this.documentQueryMapper = documentQueryMapper;
        this.documentExportService = documentExportService;
    }

    public PageResult<PurchaseOrder> listCurrentStore(VehicleDocumentQuery request) {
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
                ? Objects.requireNonNullElse(documentQueryMapper.countPurchases(
                        current.tenantId(), current.currentStoreId(), statuses, likeKeyword,
                        window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                        window.dateTimeStart("approvedAt"), window.dateTimeEnd("approvedAt"),
                        window.dateStart("expectedArrivalDate"), window.dateEnd("expectedArrivalDate"),
                        window.dateTimeStart("completedAt"), window.dateTimeEnd("completedAt")), 0L)
                : 0L;
        List<PurchaseOrder> items = documentQueryMapper.listPurchases(
                current.tenantId(), current.currentStoreId(), statuses, likeKeyword,
                window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                window.dateTimeStart("approvedAt"), window.dateTimeEnd("approvedAt"),
                window.dateStart("expectedArrivalDate"), window.dateEnd("expectedArrivalDate"),
                window.dateTimeStart("completedAt"), window.dateTimeEnd("completedAt"),
                request.page().size(), request.page().offset(), sortField, sortAsc);
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalCount", withTotal ? total : null);
        if (current.canViewVehicleCost()) {
            Long amount = documentQueryMapper.sumPurchaseAmount(
                    current.tenantId(), current.currentStoreId(), statuses, likeKeyword,
                    window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                    window.dateTimeStart("approvedAt"), window.dateTimeEnd("approvedAt"),
                    window.dateStart("expectedArrivalDate"), window.dateEnd("expectedArrivalDate"),
                    window.dateTimeStart("completedAt"), window.dateTimeEnd("completedAt"));
            summary.put("totalAmountCents", String.valueOf(amount == null ? 0L : amount));
        }
        return PageResult.of(items, total, request.page().page(), request.page().size(), summary);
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
        boolean canViewCost = current.canViewVehicleCost();
        List<String> headers = canViewCost ? EXPORT_HEADERS
                : EXPORT_HEADERS.stream().filter(header -> !header.equals("采购总额(元)")).toList();
        Map<String, Object> filters = new LinkedHashMap<>();
        filters.put("status", request.status());
        filters.put("keyword", request.keyword());
        filters.put("timeField", request.timeField());
        filters.put("startDate", request.startDate());
        filters.put("endDate", request.endDate());
        return documentExportService.export(
                "VEHICLE", "VEH_PURCHASE_ORDER", "veh_purchases", filters, headers,
                order -> purchaseCsvRow(order, canViewCost),
                () -> Objects.requireNonNullElse(documentQueryMapper.countPurchases(
                        current.tenantId(), current.currentStoreId(), statuses, likeKeyword,
                        window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                        window.dateTimeStart("approvedAt"), window.dateTimeEnd("approvedAt"),
                        window.dateStart("expectedArrivalDate"), window.dateEnd("expectedArrivalDate"),
                        window.dateTimeStart("completedAt"), window.dateTimeEnd("completedAt")), 0L),
                (page, size) -> documentQueryMapper.listPurchases(
                        current.tenantId(), current.currentStoreId(), statuses, likeKeyword,
                        window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                        window.dateTimeStart("approvedAt"), window.dateTimeEnd("approvedAt"),
                        window.dateStart("expectedArrivalDate"), window.dateEnd("expectedArrivalDate"),
                        window.dateTimeStart("completedAt"), window.dateTimeEnd("completedAt"),
                        size, (long) (page - 1) * size, sortField, sortAsc));
    }

    private List<?> purchaseCsvRow(PurchaseOrder order, boolean canViewCost) {
        List<Object> cells = new ArrayList<>();
        cells.add(nullToEmpty(order.getPoNo()));
        cells.add(nullToEmpty(order.getSupplierName()));
        if (canViewCost) {
            cells.add(CsvExportWriter.formatCents(order.getTotalAmountCents()));
        }
        cells.add(nullToEmpty(order.getStatus()));
        cells.add(formatDateTime(order.getApprovedAt()));
        cells.add(order.getExpectedArrivalDate() == null ? "" : order.getExpectedArrivalDate().toString());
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

    public PurchaseDetail detail(long poId) {
        TenantContext.CurrentUser current = TenantContext.require();
        PurchaseOrder order = purchaseMapper.selectById(poId);
        if (order == null || !order.getTenantId().equals(current.tenantId())
                || !order.getStoreId().equals(current.currentStoreId())) {
            throw BizException.notFound("Purchase order is not in the current store");
        }
        List<PurchaseOrderItem> items = purchaseItemMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrderItem>()
                        .eq(PurchaseOrderItem::getPoId, poId)
                        .orderByAsc(PurchaseOrderItem::getId));
        return new PurchaseDetail(order, items);
    }

    @Transactional
    public PurchaseDetail create(CreatePurchaseRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "WAREHOUSE_KEEPER", "STORE_GM")) {
            throw BizException.forbidden("Current role cannot create a vehicle purchase order");
        }
        if (request.items() == null || request.items().isEmpty()) {
            throw BizException.badRequest("At least one purchase item is required");
        }
        long total = 0;
        List<PurchaseOrderItem> prepared = new ArrayList<>();
        for (CreatePurchaseLine line : request.items()) {
            if (line.vin() == null || line.vin().isBlank()) {
                throw BizException.badRequest("VIN is required for each purchase item");
            }
            if (line.vehicleSkuId() <= 0 || line.unitPriceCents() <= 0) {
                throw BizException.badRequest("vehicleSkuId and positive unitPriceCents are required");
            }
            vehicleCatalogFacade.requireAuthorizedSku(
                    current.tenantId(), current.currentStoreId(), line.vehicleSkuId());
            long existingVehicle = vehicleMapper.selectCount(new LambdaQueryWrapper<VehicleUnit>()
                    .eq(VehicleUnit::getVin, line.vin()));
            long existingItem = purchaseItemMapper.selectCount(new LambdaQueryWrapper<PurchaseOrderItem>()
                    .eq(PurchaseOrderItem::getVin, line.vin()));
            if (existingVehicle > 0 || existingItem > 0) {
                throw BizException.conflict("VIN already exists: " + line.vin());
            }
            PurchaseOrderItem item = new PurchaseOrderItem();
            item.setVehicleSkuId(line.vehicleSkuId());
            item.setVin(line.vin());
            item.setUnitPriceCents(line.unitPriceCents());
            item.setStatus("PENDING");
            prepared.add(item);
            total += line.unitPriceCents();
        }
        long poId = IdWorker.getId();
        PurchaseOrder order = new PurchaseOrder();
        order.setId(poId);
        order.setStoreId(current.currentStoreId());
        order.setPoNo("PO-" + current.currentStoreId() + "-" + poId);
        order.setSupplierName(request.supplierName() == null || request.supplierName().isBlank()
                ? "Demo OEM supplier" : request.supplierName().trim());
        order.setTotalAmountCents(total);
        order.setStatus("DRAFT");
        order.setExpectedArrivalDate(request.expectedArrivalDate());
        order.setCreatedAt(LocalDateTime.now());
        purchaseMapper.insert(order);
        for (PurchaseOrderItem item : prepared) {
            item.setId(IdWorker.getId());
            item.setStoreId(current.currentStoreId());
            item.setPoId(poId);
            purchaseItemMapper.insert(item);
        }
        auditService.record("WRITE", "VEHICLE_PURCHASE_CREATED", "VEHICLE_PURCHASE", poId,
                order.getPoNo(), null, "Created vehicle purchase order", "SUCCESS");
        return detail(poId);
    }

    @Transactional
    public PurchaseDetail submit(long poId) {
        TenantContext.CurrentUser current = TenantContext.require();
        PurchaseOrder order = purchaseMapper.selectById(poId);
        if (order == null || !order.getTenantId().equals(current.tenantId())
                || !order.getStoreId().equals(current.currentStoreId())) {
            throw BizException.notFound("Purchase order is not in the current store");
        }
        if (!"DRAFT".equals(order.getStatus())) {
            throw BizException.conflict("Purchase order must be DRAFT before submission");
        }
        ApprovalFacade.ApprovalResult approval = approvalFacade.request(
                new ApprovalFacade.ApprovalRequest(
                        "VEH_PURCHASE", poId, order.getPoNo(), "整车采购 " + order.getPoNo(),
                        "{\"po_id\":" + poId + ",\"amount_cents\":" + order.getTotalAmountCents() + "}",
                        Map.of("amount_cents", order.getTotalAmountCents()),
                        "REJECT_PENDING", current.currentStoreId()));
        order.setStatus("PENDING_APPROVAL");
        purchaseMapper.updateById(order);
        auditService.record("WRITE", "VEHICLE_PURCHASE_SUBMITTED", "VEHICLE_PURCHASE", poId,
                order.getPoNo(), null, "Submitted for approval " + approval.instanceId(), "SUCCESS");
        return detail(poId);
    }

    @Transactional
    public PurchaseDetail cancel(long poId, String reason) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "WAREHOUSE_KEEPER", "STORE_GM")) {
            throw BizException.forbidden("Current role cannot cancel vehicle purchases");
        }
        PurchaseOrder order = purchaseMapper.selectById(poId);
        if (order == null || !order.getTenantId().equals(current.tenantId())
                || !order.getStoreId().equals(current.currentStoreId())) {
            throw BizException.notFound("Purchase order is not in the current store");
        }
        if (!List.of("DRAFT", "PENDING_APPROVAL", "APPROVED").contains(order.getStatus())) {
            throw BizException.conflict("Purchase order cannot be cancelled from " + order.getStatus());
        }
        List<PurchaseOrderItem> items = purchaseItemMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrderItem>().eq(PurchaseOrderItem::getPoId, poId));
        if (items.stream().anyMatch(item -> "RECEIVED".equals(item.getStatus()))) {
            throw BizException.conflict("Purchase order already has received items and cannot be cancelled");
        }
        order.setStatus("CANCELLED");
        order.setCancelledAt(LocalDateTime.now());
        order.setUpdatedAt(LocalDateTime.now());
        purchaseMapper.updateById(order);
        auditService.record("WRITE", "VEHICLE_PURCHASE_CANCELLED", "VEHICLE_PURCHASE", poId,
                order.getPoNo(), null,
                "Purchase cancelled: " + (reason == null ? "" : reason), "SUCCESS");
        return detail(poId);
    }

    @Transactional
    public PurchaseDetail receive(long poId, ReceiveRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "WAREHOUSE_KEEPER", "STORE_GM")) {
            throw BizException.forbidden("Current role cannot receive vehicle purchases");
        }
        PurchaseOrder order = purchaseMapper.selectById(poId);
        if (order == null || !order.getTenantId().equals(current.tenantId())
                || !order.getStoreId().equals(current.currentStoreId())) {
            throw BizException.notFound("Purchase order is not in the current store");
        }
        if (!"APPROVED".equals(order.getStatus())) {
            throw BizException.conflict("Purchase order must be APPROVED before receiving");
        }
        List<PurchaseOrderItem> items = purchaseItemMapper.selectList(
                new LambdaQueryWrapper<PurchaseOrderItem>().eq(PurchaseOrderItem::getPoId, poId));
        Map<Long, String> damageByItem = new java.util.HashMap<>();
        if (request != null && request.items() != null) {
            for (ReceiveLine line : request.items()) {
                damageByItem.put(line.poItemId(), line.damageStatus());
            }
        }
        for (PurchaseOrderItem item : items) {
            if ("RECEIVED".equals(item.getStatus())) {
                continue;
            }
            String damageStatus = damageByItem.getOrDefault(item.getId(), "NONE");
            if (!List.of("NONE", "DAMAGED_LOCKED", "REPAIRED").contains(damageStatus)) {
                throw BizException.badRequest("Unsupported damageStatus: " + damageStatus);
            }
            String vin = item.getVin();
            if (vehicleMapper.selectCount(new LambdaQueryWrapper<VehicleUnit>()
                    .eq(VehicleUnit::getVin, vin)) > 0) {
                throw BizException.conflict("VIN is already in the vehicle ledger");
            }
            vehicleCatalogFacade.requireAuthorizedSku(
                    current.tenantId(), current.currentStoreId(), item.getVehicleSkuId());
            VehicleUnit unit = new VehicleUnit();
            unit.setId(IdWorker.getId());
            unit.setStoreId(current.currentStoreId());
            unit.setVin(vin);
            unit.setVehicleSkuId(item.getVehicleSkuId());
            unit.setPurchasePriceCents(item.getUnitPriceCents());
            unit.setCertStatus("IN_STORE");
            unit.setStatus("IN_STOCK");
            unit.setDamageStatus(damageStatus);
            unit.setPdiStatus("PENDING");
            unit.setInboundAt(LocalDateTime.now());
            unit.setVersion(0);
            vehicleMapper.insert(unit);
            vehicleMapper.insertTxn(IdWorker.getId(), current.tenantId(), current.currentStoreId(),
                    unit.getId(), vin, "INBOUND", null, "IN_STOCK", "VEHICLE_PURCHASE", poId,
                    "Vehicle purchase received", LocalDateTime.now());
            vehicleCostRecorder.recordCost(current.currentStoreId(), unit.getId(), vin,
                    "PURCHASE", "ADD", item.getUnitPriceCents(), YearMonth.now().toString(),
                    "VEHICLE_PURCHASE", poId, "Vehicle purchase cost");
            item.setStatus("RECEIVED");
            purchaseItemMapper.updateById(item);
        }
        boolean allReceived = items.stream().allMatch(i -> "RECEIVED".equals(i.getStatus()));
        order.setStatus(allReceived ? "COMPLETED" : "PARTIAL_RECEIVED");
        if (allReceived) {
            order.setCompletedAt(LocalDateTime.now());
        }
        purchaseMapper.updateById(order);
        payableFacade.createForVehiclePurchase(current.tenantId(), current.currentStoreId(),
                poId, order.getSupplierName(), order.getTotalAmountCents());
        auditService.record("WRITE", "VEHICLE_PURCHASE_RECEIVED", "VEHICLE_PURCHASE", poId,
                order.getPoNo(), null, "Vehicle purchase received and payable created", "SUCCESS");
        return detail(poId);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onApprovalCompleted(ApprovalCompletedEvent event) {
        if (!"VEH_PURCHASE".equals(event.bizType())) {
            return;
        }
        TenantContext.CurrentUser previous = TenantContext.peek();
        TenantContext.set(new TenantContext.CurrentUser(event.tenantId(), 0L, "SYSTEM",
                event.storeId(), List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
        try {
            PurchaseOrder order = purchaseMapper.selectById(event.bizId());
            if (order == null || !order.getTenantId().equals(event.tenantId())) {
                return;
            }
            if (event.approved() && "PENDING_APPROVAL".equals(order.getStatus())) {
                order.setStatus("APPROVED");
                order.setApprovedAt(LocalDateTime.now());
                purchaseMapper.updateById(order);
                auditService.record("APPROVAL", "VEHICLE_PURCHASE_APPROVED", "VEHICLE_PURCHASE",
                        order.getId(), order.getPoNo(), null,
                        "Approved via instance " + event.instanceId(), "SUCCESS");
            } else if (!event.approved() && "PENDING_APPROVAL".equals(order.getStatus())) {
                order.setStatus("DRAFT");
                purchaseMapper.updateById(order);
            }
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }

    @Transactional
    @PeriodGuard
    public VehicleUnit inbound(InboundRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "WAREHOUSE_KEEPER")) {
            throw BizException.forbidden("Current role cannot receive a vehicle");
        }
        if (request.vin() == null || request.vin().isBlank()) {
            throw BizException.badRequest("VIN is required");
        }
        if (request.vehicleSkuId() <= 0) {
            throw BizException.badRequest("vehicleSkuId is required");
        }
        vehicleCatalogFacade.requireAuthorizedSku(
                current.tenantId(), current.currentStoreId(), request.vehicleSkuId());
        long existing = vehicleMapper.selectCount(new LambdaQueryWrapper<VehicleUnit>()
                .eq(VehicleUnit::getVin, request.vin()));
        if (existing > 0) {
            throw BizException.conflict("VIN is already in the vehicle ledger");
        }

        String poNo = "PO-" + current.currentStoreId() + "-" + IdWorker.getId();
        PurchaseOrder order = new PurchaseOrder();
        order.setId(IdWorker.getId());
        order.setStoreId(current.currentStoreId());
        order.setPoNo(poNo);
        order.setSupplierName("Demo OEM supplier");
        order.setTotalAmountCents(request.purchasePriceCents());
        order.setStatus("COMPLETED");
        order.setApprovedAt(LocalDateTime.now());
        order.setCompletedAt(LocalDateTime.now());
        order.setCreatedAt(LocalDateTime.now());
        purchaseMapper.insert(order);

        PurchaseOrderItem item = new PurchaseOrderItem();
        item.setId(IdWorker.getId());
        item.setStoreId(current.currentStoreId());
        item.setPoId(order.getId());
        item.setVehicleSkuId(request.vehicleSkuId());
        item.setVin(request.vin());
        item.setUnitPriceCents(request.purchasePriceCents());
        item.setStatus("RECEIVED");
        purchaseItemMapper.insert(item);

        VehicleUnit unit = new VehicleUnit();
        unit.setId(IdWorker.getId());
        unit.setStoreId(current.currentStoreId());
        unit.setVin(request.vin());
        unit.setVehicleSkuId(request.vehicleSkuId());
        unit.setPurchasePriceCents(request.purchasePriceCents());
        unit.setCertStatus("IN_STORE");
        unit.setStatus("IN_STOCK");
        unit.setDamageStatus("NONE");
        unit.setPdiStatus("PENDING");
        unit.setInboundAt(LocalDateTime.now());
        unit.setVersion(0);
        vehicleMapper.insert(unit);
        vehicleMapper.insertTxn(IdWorker.getId(), current.tenantId(), current.currentStoreId(),
                unit.getId(), unit.getVin(), "INBOUND", null, "IN_STOCK",
                "VEHICLE_INBOUND", order.getId(), "Vehicle inbound", LocalDateTime.now());

        vehicleCostRecorder.recordCost(current.currentStoreId(), unit.getId(), unit.getVin(),
                "PURCHASE", "ADD", request.purchasePriceCents(), YearMonth.now().toString(),
                "VEHICLE_INBOUND", unit.getId(), "Vehicle purchase cost");
        auditService.record("WRITE", "VEHICLE_INBOUND", "VEHICLE_UNIT", unit.getId(),
                poNo, unit.getVin(), "Vehicle received into stock", "SUCCESS");
        return unit;
    }
}
