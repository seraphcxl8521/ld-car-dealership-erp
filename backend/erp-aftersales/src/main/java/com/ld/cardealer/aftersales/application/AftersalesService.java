package com.ld.cardealer.aftersales.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.aftersales.domain.AftReception;
import com.ld.cardealer.aftersales.domain.AftWorkOrder;
import com.ld.cardealer.aftersales.domain.AftWorkOrderLabor;
import com.ld.cardealer.aftersales.domain.AftWorkOrderPart;
import com.ld.cardealer.aftersales.infrastructure.AftReceptionMapper;
import com.ld.cardealer.aftersales.infrastructure.AftWorkOrderLaborMapper;
import com.ld.cardealer.aftersales.infrastructure.AftWorkOrderMapper;
import com.ld.cardealer.aftersales.infrastructure.AftWorkOrderPartMapper;
import com.ld.cardealer.aftersales.infrastructure.AftersalesDocumentQueryMapper;
import com.ld.cardealer.aftersales.infrastructure.AftersalesQueryMapper;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.CsvExportWriter;
import com.ld.cardealer.common.DocumentSort;
import com.ld.cardealer.common.DocumentTimeQuery;
import com.ld.cardealer.common.Money;
import com.ld.cardealer.common.PageRequest;
import com.ld.cardealer.common.PageResult;
import com.ld.cardealer.finance.api.ReceivableFacade;
import com.ld.cardealer.finance.domain.Receivable;
import com.ld.cardealer.approval.api.ApprovalCompletedEvent;
import com.ld.cardealer.approval.api.ApprovalFacade;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.audit.AuditFieldDiff;
import com.ld.cardealer.infra.integration.ContractFacade;
import com.ld.cardealer.infra.outbox.OutboxWriter;
import com.ld.cardealer.infra.port.AppointmentLookup;
import com.ld.cardealer.infra.port.PartCatalogQuery;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.infra.export.DocumentExportService;
import com.ld.cardealer.master.api.CustomerFacade;
import com.ld.cardealer.master.api.CustomerVehicleFacade;
import com.ld.cardealer.master.domain.Customer;
import com.ld.cardealer.master.infrastructure.CustomerMapper;
import com.ld.cardealer.infra.privacy.PiiMasking;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.event.EventListener;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.ResponseEntity;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
public class AftersalesService {

    public static final java.util.Map<String, DocumentTimeQuery.Field> WORK_ORDER_TIME_FIELDS = java.util.Map.of(
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME),
            "settledAt", new DocumentTimeQuery.Field("settledAt", "settled_at", DocumentTimeQuery.Kind.DATETIME),
            "closedAt", new DocumentTimeQuery.Field("closedAt", "closed_at", DocumentTimeQuery.Kind.DATETIME),
            "promisedFinishAt", new DocumentTimeQuery.Field("promisedFinishAt",
                    "promised_finish_at", DocumentTimeQuery.Kind.DATETIME));
    public static final java.util.Map<String, DocumentTimeQuery.Field> RECEPTION_TIME_FIELDS = java.util.Map.of(
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME),
            "arrivedAt", new DocumentTimeQuery.Field("arrivedAt", "arrived_at", DocumentTimeQuery.Kind.DATETIME));

    private static final List<String> READ_ONLY_STATUSES = List.of("SETTLED", "CLOSED", "CANCELLED");
    private static final Set<String> WORK_ORDER_STATUSES = Set.of(
            "RECEPTION", "ESTIMATED", "DISPATCHED", "IN_REPAIR", "QC_PASSED",
            "SETTLED", "CLOSED", "CANCELLED");
    private static final Set<String> RECEPTION_STATUSES = Set.of("DRAFT", "CONVERTED", "CANCELLED");
    private static final Set<String> RECEPTION_SORT_FIELDS = Set.of(
            "receptionNo", "vin", "plateNo", "mileageKm", "customerComplaint",
            "status", "arrivedAt", "createdAt");
    private static final Set<String> WORK_ORDER_SORT_FIELDS = Set.of(
            "woNo", "vin", "plateNo", "repairType",
            "receivableTotalCents", "paidTotalCents", "status", "createdAt");
    private static final List<String> WORK_ORDER_EXPORT_HEADERS = List.of(
            "工单号", "接车单号", "VIN", "车牌号", "客户姓名", "客户手机号", "服务顾问ID",
            "维修类型", "状态", "工时费(元)", "配件费(元)", "优惠(元)", "应收总额(元)",
            "实收总额(元)", "配件成本(元)", "创建时间", "结算时间", "关闭时间");
    private static final List<String> RECEPTION_EXPORT_HEADERS = List.of(
            "接车单号", "VIN", "车牌号", "客户ID", "服务顾问ID", "进厂里程(km)",
            "进厂油量(%)", "客户诉求", "状态", "到店时间", "转工单时间", "创建时间");

    public record LaborCatalogItem(String laborCode, String laborName, BigDecimal stdHours,
                                   long hourPriceCents) {
    }

    public record CreateReceptionRequest(String vin, String plateNo, Long customerId, Long customerVehicleId,
                                         Integer mileageKm, Integer fuelLevelPct, String customerComplaint,
                                         String damageMarksJson, List<Long> photoFileIds, String ocrRawJson,
                                         Long appointmentId) {
    }

    public record CreateLaborLine(String laborCode, String laborName, BigDecimal stdHours,
                                  long hourPriceCents, String payerType, Long payerId) {
    }

    public record CreatePartLine(long partSkuId, int qty, String payerType, Long payerId) {
    }

    public record CreateWorkOrderRequest(long receptionId, String repairType, Long origWoId,
                                         LocalDateTime promisedFinishAt,
                                         List<CreateLaborLine> labors, List<CreatePartLine> parts) {
        public CreateWorkOrderRequest(long receptionId, String repairType, Long origWoId,
                                      List<CreateLaborLine> labors, List<CreatePartLine> parts) {
            this(receptionId, repairType, origWoId, null, labors, parts);
        }
    }

    public record AddAddendumRequest(List<CreateLaborLine> labors, List<CreatePartLine> parts) {
    }

    public record DispatchRequest(long technicianId) {
    }

    public record DiscountRequest(long discountCents, String reason) {
    }

    public record DetailView(AftWorkOrder workOrder, AftReception reception,
                             List<AftWorkOrderLabor> labors, List<AftWorkOrderPart> parts,
                             List<Receivable> receivables, List<ContractFacade.ContractView> contracts,
                             ApprovalFacade.ApprovalResult discountApproval,
                             List<Map<String, Object>> stockTxns,
                             List<AftersalesInventoryService.StockView> stock,
                             AftWorkOrder origWorkOrder,
                             List<AftWorkOrder> reworkOrders,
                             List<Map<String, Object>> reversals) {
    }

    private final AftReceptionMapper receptionMapper;
    private final AftWorkOrderMapper workOrderMapper;
    private final AftWorkOrderLaborMapper laborMapper;
    private final AftWorkOrderPartMapper partMapper;
    private final AftersalesInventoryService inventoryService;
    private final ReceivableFacade receivableFacade;
    private final ApprovalFacade approvalFacade;
    private final ContractFacade contractFacade;
    private final AuditService auditService;
    private final CustomerFacade customerFacade;
    private final CustomerVehicleFacade customerVehicleFacade;
    private final AftersalesQueryMapper queryMapper;
    private final AftersalesDocumentQueryMapper documentQueryMapper;
    private final CustomerMapper customerMapper;
    private final DocumentExportService documentExportService;
    private final PartCatalogQuery partCatalogQuery;
    private final OutboxWriter outboxWriter;
    private final ObjectMapper objectMapper;
    private final ObjectProvider<AppointmentLookup> appointmentLookupProvider;
    private final long addendumEsignThresholdCents;

    public AftersalesService(AftReceptionMapper receptionMapper, AftWorkOrderMapper workOrderMapper,
                             AftWorkOrderLaborMapper laborMapper, AftWorkOrderPartMapper partMapper,
                             AftersalesInventoryService inventoryService, ReceivableFacade receivableFacade,
                             ApprovalFacade approvalFacade, ContractFacade contractFacade,
                             AuditService auditService, CustomerFacade customerFacade,
                             CustomerVehicleFacade customerVehicleFacade,
                             AftersalesQueryMapper queryMapper, PartCatalogQuery partCatalogQuery,
                             AftersalesDocumentQueryMapper documentQueryMapper,
                             CustomerMapper customerMapper,
                             DocumentExportService documentExportService,
                             OutboxWriter outboxWriter, ObjectMapper objectMapper,
                             ObjectProvider<AppointmentLookup> appointmentLookupProvider,
                             @Value("${demo.aftersales.addendum-esign-threshold-cents:50000}")
                             long addendumEsignThresholdCents) {
        this.receptionMapper = receptionMapper;
        this.workOrderMapper = workOrderMapper;
        this.laborMapper = laborMapper;
        this.partMapper = partMapper;
        this.inventoryService = inventoryService;
        this.receivableFacade = receivableFacade;
        this.approvalFacade = approvalFacade;
        this.contractFacade = contractFacade;
        this.auditService = auditService;
        this.customerFacade = customerFacade;
        this.customerVehicleFacade = customerVehicleFacade;
        this.queryMapper = queryMapper;
        this.documentQueryMapper = documentQueryMapper;
        this.customerMapper = customerMapper;
        this.documentExportService = documentExportService;
        this.partCatalogQuery = partCatalogQuery;
        this.outboxWriter = outboxWriter;
        this.objectMapper = objectMapper;
        this.appointmentLookupProvider = appointmentLookupProvider;
        this.addendumEsignThresholdCents = addendumEsignThresholdCents;
    }

    public List<LaborCatalogItem> laborCatalog() {
        return List.of(
                new LaborCatalogItem("MAINTENANCE_BASIC", "基础保养工时", new BigDecimal("1.00"), 15000L),
                new LaborCatalogItem("BRAKE_REPLACE", "更换刹车片工时", new BigDecimal("1.50"), 20000L),
                new LaborCatalogItem("DIAGNOSIS", "故障诊断工时", new BigDecimal("1.00"), 18000L),
                new LaborCatalogItem("PDI_INSTALL", "PDI 装潢工时", new BigDecimal("2.00"), 26000L));
    }

    @Transactional
    public AftReception createReception(CreateReceptionRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "SERVICE_ADVISOR")) {
            throw BizException.forbidden("Current role cannot create a reception");
        }
        AppointmentLookup.AppointmentView appointment = null;
        AppointmentLookup appointmentLookup = null;
        if (request.appointmentId() != null) {
            appointmentLookup = appointmentLookupProvider.getIfAvailable();
            if (appointmentLookup == null) {
                throw BizException.conflict("Appointment lookup is not available");
            }
            appointment = appointmentLookup.lookup(request.appointmentId())
                    .orElseThrow(() -> BizException.notFound("Appointment not found"));
            if (appointment.storeId() != current.currentStoreId()
                    || appointment.tenantId() != current.tenantId()) {
                throw BizException.forbidden("Appointment does not belong to the current store");
            }
            if (!"CONFIRMED".equals(appointment.status())) {
                throw BizException.conflict("Appointment is not CONFIRMED");
            }
        }
        String rawVin = appointment != null ? appointment.vin() : request.vin();
        if (rawVin == null || rawVin.isBlank()) {
            throw BizException.badRequest("vin is required");
        }
        String vin = rawVin.trim().toUpperCase();
        String plateNo = appointment != null && appointment.plateNo() != null && !appointment.plateNo().isBlank()
                ? appointment.plateNo().trim()
                : (request.plateNo() == null || request.plateNo().isBlank()
                ? null : request.plateNo().trim());
        Long requestedCustomerId = appointment != null ? appointment.customerId() : request.customerId();
        com.ld.cardealer.master.domain.CustomerVehicle existingVehicle =
                customerVehicleFacade.findByVin(current.tenantId(), vin);
        long customerId;
        long customerVehicleId;
        if (existingVehicle != null) {
            customerVehicleId = existingVehicle.getId();
            customerId = requestedCustomerId != null
                    ? requestedCustomerId : existingVehicle.getCustomerId();
            customerFacade.requireCustomer(customerId);
        } else {
            if (requestedCustomerId == null) {
                throw BizException.badRequest("customerId is required for an external vehicle");
            }
            customerId = requestedCustomerId;
            customerFacade.requireCustomer(customerId);
            customerVehicleId = customerVehicleFacade.createExternal(customerId, vin, plateNo);
        }
        String ocrJson = request.ocrRawJson();
        if (ocrJson == null) {
            ocrJson = "{\"source\":\"DEMO_OCR\",\"vin\":\"" + vin + "\",\"plateNo\":\""
                    + (plateNo == null ? "" : plateNo) + "\"}";
        }
        String photosJson = null;
        if (request.photoFileIds() != null && !request.photoFileIds().isEmpty()) {
            long receptionPlaceholder = IdWorker.getId();
            List<String> ids = new ArrayList<>();
            for (Long fileId : request.photoFileIds()) {
                ids.add(String.valueOf(fileId));
            }
            photosJson = "[" + String.join(",", ids) + "]";
        }
        AftReception reception = new AftReception();
        reception.setId(IdWorker.getId());
        reception.setTenantId(current.tenantId());
        reception.setStoreId(current.currentStoreId());
        reception.setReceptionNo("RC-" + reception.getId());
        reception.setCustomerId(customerId);
        reception.setCustomerVehicleId(customerVehicleId);
        reception.setVin(vin);
        reception.setPlateNo(plateNo);
        reception.setServiceAdvisorId(current.userId());
        reception.setMileageKm(request.mileageKm());
        reception.setFuelLevelPct(request.fuelLevelPct());
        reception.setOcrRawJson(ocrJson);
        reception.setInspectionPhotoIdsJson(photosJson);
        reception.setDamageMarksJson(request.damageMarksJson());
        reception.setCustomerComplaint(request.customerComplaint());
        reception.setStatus("DRAFT");
        LocalDateTime now = LocalDateTime.now();
        reception.setArrivedAt(now);
        reception.setCreatedAt(now);
        receptionMapper.insert(reception);
        if (appointment != null) {
            appointmentLookup.markArrived(appointment.id(), reception.getId());
        }
        auditService.record("WRITE", "AFT_RECEPTION_CREATED", "AFT_RECEPTION", reception.getId(),
                reception.getReceptionNo(), vin, "Reception created", "SUCCESS");
        return reception;
    }

    public PageResult<AftReception> listReceptions(AftersalesDocumentQuery request) {
        TenantContext.CurrentUser current = TenantContext.require();
        List<String> statuses = statuses(request.status(), RECEPTION_STATUSES);
        AftersalesDocumentQuery.TimeWindow window = AftersalesDocumentQuery.TimeWindow.resolve(
                request.timeField(), request.startDate(), request.endDate(), RECEPTION_TIME_FIELDS);
        String likeKeyword = request.likeKeyword();
        DocumentSort.Spec sort = DocumentSort.resolve(request.sortField(), request.sortOrder(),
                RECEPTION_SORT_FIELDS);
        String sortField = DocumentSort.field(sort);
        boolean sortAsc = DocumentSort.asc(sort);
        boolean withTotal = request.withTotal() == null || request.withTotal();
        long total = withTotal
                ? Objects.requireNonNullElse(documentQueryMapper.countReceptions(
                        current.tenantId(), current.currentStoreId(), statuses, likeKeyword,
                        window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                        window.dateTimeStart("arrivedAt"), window.dateTimeEnd("arrivedAt")), 0L)
                : 0L;
        List<AftReception> items = documentQueryMapper.listReceptions(
                current.tenantId(), current.currentStoreId(), statuses, likeKeyword,
                window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                window.dateTimeStart("arrivedAt"), window.dateTimeEnd("arrivedAt"),
                request.page().size(), request.page().offset(), sortField, sortAsc);
        return PageResult.of(items, total, request.page().page(), request.page().size());
    }

    public ResponseEntity<StreamingResponseBody> exportReceptions(AftersalesDocumentQuery request) {
        TenantContext.CurrentUser current = TenantContext.require();
        List<String> statuses = statuses(request.status(), RECEPTION_STATUSES);
        AftersalesDocumentQuery.TimeWindow window = AftersalesDocumentQuery.TimeWindow.resolve(
                request.timeField(), request.startDate(), request.endDate(), RECEPTION_TIME_FIELDS);
        String likeKeyword = request.likeKeyword();
        DocumentSort.Spec sort = DocumentSort.resolve(request.sortField(), request.sortOrder(),
                RECEPTION_SORT_FIELDS);
        String sortField = DocumentSort.field(sort);
        boolean sortAsc = DocumentSort.asc(sort);
        return documentExportService.export(
                "AFTERSALES", "AFT_RECEPTION", "aft_receptions", exportFilters(request),
                RECEPTION_EXPORT_HEADERS,
                this::receptionCsvRow,
                () -> Objects.requireNonNullElse(documentQueryMapper.countReceptions(
                        current.tenantId(), current.currentStoreId(), statuses, likeKeyword,
                        window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                        window.dateTimeStart("arrivedAt"), window.dateTimeEnd("arrivedAt")), 0L),
                (page, size) -> documentQueryMapper.listReceptions(
                        current.tenantId(), current.currentStoreId(), statuses, likeKeyword,
                        window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                        window.dateTimeStart("arrivedAt"), window.dateTimeEnd("arrivedAt"),
                        size, (long) (page - 1) * size, sortField, sortAsc));
    }

    private List<?> receptionCsvRow(AftReception reception) {
        return List.of(
                nullToEmpty(reception.getReceptionNo()),
                nullToEmpty(reception.getVin()),
                nullToEmpty(reception.getPlateNo()),
                reception.getCustomerId() == null ? "" : String.valueOf(reception.getCustomerId()),
                reception.getServiceAdvisorId() == null ? "" : String.valueOf(reception.getServiceAdvisorId()),
                reception.getMileageKm() == null ? "" : String.valueOf(reception.getMileageKm()),
                reception.getFuelLevelPct() == null ? "" : String.valueOf(reception.getFuelLevelPct()),
                nullToEmpty(reception.getCustomerComplaint()),
                nullToEmpty(reception.getStatus()),
                formatDateTime(reception.getArrivedAt()),
                formatDateTime(reception.getConvertedAt()),
                formatDateTime(reception.getCreatedAt()));
    }

    @Transactional
    public AftWorkOrder createWorkOrder(CreateWorkOrderRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "SERVICE_ADVISOR")) {
            throw BizException.forbidden("Current role cannot create a work order");
        }
        AftReception reception = receptionMapper.selectById(request.receptionId());
        if (reception == null || !reception.getTenantId().equals(current.tenantId())
                || !reception.getStoreId().equals(current.currentStoreId())) {
            throw BizException.notFound("Reception not found in the current store");
        }
        if (!"DRAFT".equals(reception.getStatus())) {
            throw BizException.conflict("Reception is not DRAFT");
        }
        String repairType = request.repairType() == null ? "MAINTENANCE" : request.repairType();
        if (!List.of("MAINTENANCE", "REPAIR", "ACCIDENT", "WARRANTY", "PDI_INSTALL", "REWORK")
                .contains(repairType)) {
            throw BizException.badRequest("Unsupported repairType");
        }
        AftWorkOrder origWorkOrder = null;
        if ("REWORK".equals(repairType)) {
            if (request.origWoId() == null) {
                throw BizException.badRequest("origWoId is required for REWORK");
            }
            origWorkOrder = workOrderMapper.selectById(request.origWoId());
            if (origWorkOrder == null || !origWorkOrder.getTenantId().equals(current.tenantId())
                    || !origWorkOrder.getStoreId().equals(current.currentStoreId())) {
                throw BizException.badRequest("Original work order must belong to the current store");
            }
            if (!"CLOSED".equals(origWorkOrder.getStatus())) {
                throw BizException.conflict("Original work order must be CLOSED before rework");
            }
        }
        AftWorkOrder wo = new AftWorkOrder();
        wo.setId(IdWorker.getId());
        wo.setTenantId(current.tenantId());
        wo.setStoreId(current.currentStoreId());
        wo.setWoNo("WO-" + wo.getId());
        wo.setReceptionId(reception.getId());
        wo.setOrigWoId(request.origWoId());
        wo.setCustomerId(reception.getCustomerId());
        wo.setCustomerVehicleId(reception.getCustomerVehicleId());
        wo.setVin(reception.getVin());
        wo.setPlateNo(reception.getPlateNo());
        wo.setServiceAdvisorId(current.userId());
        wo.setRepairType(repairType);
        wo.setIsWaitingParts(false);
        wo.setHasPendingAddendum(false);
        wo.setLaborTotalCents(0L);
        wo.setPartTotalCents(0L);
        wo.setDiscountCents(0L);
        wo.setReceivableTotalCents(0L);
        wo.setPaidTotalCents(0L);
        wo.setStatus("RECEPTION");
        wo.setPromisedFinishAt(request.promisedFinishAt());
        wo.setCreatedAt(LocalDateTime.now());
        workOrderMapper.insert(wo);
        addLines(wo, request.labors(), request.parts(), false, "REWORK".equals(repairType));
        reception.setStatus("CONVERTED");
        reception.setConvertedAt(LocalDateTime.now());
        receptionMapper.updateById(reception);
        if (origWorkOrder != null) {
            auditService.record("WRITE", "AFT_WORK_ORDER_REWORK_CREATED", "WORK_ORDER", wo.getId(),
                    wo.getWoNo(), wo.getVin(),
                    "Rework for " + origWorkOrder.getWoNo(), "SUCCESS");
        }
        auditService.record("WRITE", "AFT_WORK_ORDER_CREATED", "WORK_ORDER", wo.getId(),
                wo.getWoNo(), wo.getVin(), "Work order created", "SUCCESS");
        return wo;
    }

    private void addLines(AftWorkOrder wo, List<CreateLaborLine> labors, List<CreatePartLine> parts,
                          boolean addendum) {
        addLines(wo, labors, parts, addendum, false);
    }

    private void addLines(AftWorkOrder wo, List<CreateLaborLine> labors, List<CreatePartLine> parts,
                          boolean addendum, boolean reworkDefaultInternal) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (labors != null) {
            for (CreateLaborLine line : labors) {
                AftWorkOrderLabor labor = new AftWorkOrderLabor();
                labor.setId(IdWorker.getId());
                labor.setTenantId(current.tenantId());
                labor.setStoreId(current.currentStoreId());
                labor.setWoId(wo.getId());
                labor.setLaborCode(line.laborCode() == null ? "CUSTOM" : line.laborCode());
                labor.setLaborName(line.laborName() == null ? "维修工时" : line.laborName());
                BigDecimal hours = line.stdHours() == null ? BigDecimal.ONE : line.stdHours();
                labor.setStdHours(hours);
                Money.requirePositive(line.hourPriceCents(), "hourPriceCents");
                labor.setHourPriceCents(line.hourPriceCents());
                long amount = BigDecimal.valueOf(line.hourPriceCents()).multiply(hours)
                        .setScale(0, RoundingMode.HALF_UP).longValueExact();
                labor.setDiscountCents(0L);
                labor.setAmountCents(amount);
                String payerType = line.payerType() == null
                        ? (reworkDefaultInternal ? "STORE_INTERNAL" : "CUSTOMER") : line.payerType();
                if (!List.of("CUSTOMER", "INSURANCE", "OEM_WARRANTY", "STORE_INTERNAL").contains(payerType)) {
                    throw BizException.badRequest("Unsupported payerType");
                }
                labor.setPayerType(payerType);
                labor.setPayerId(line.payerId());
                labor.setIsAddendum(addendum);
                labor.setAddendumConfirmed(!addendum);
                labor.setStatus("PENDING");
                labor.setCreatedAt(LocalDateTime.now());
                laborMapper.insert(labor);
            }
        }
        if (parts != null) {
            for (CreatePartLine line : parts) {
                if (line.qty() <= 0) {
                    throw BizException.badRequest("Part quantity must be positive");
                }
                PartCatalogQuery.PartSkuInfo sku = partCatalogQuery.partSku(
                        current.tenantId(), line.partSkuId());
                if (sku == null) {
                    throw BizException.notFound("Part SKU not found: " + line.partSkuId());
                }
                if (!partCatalogQuery.isStoreAuthorizedForBrand(
                        current.tenantId(), current.currentStoreId(), sku.brandId())) {
                    throw BizException.forbidden("Store is not authorized for this part brand");
                }
                AftWorkOrderPart part = new AftWorkOrderPart();
                part.setId(IdWorker.getId());
                part.setTenantId(current.tenantId());
                part.setStoreId(current.currentStoreId());
                part.setWoId(wo.getId());
                part.setPartSkuId(line.partSkuId());
                part.setPartCode(sku.skuCode());
                part.setPartName(sku.skuName());
                part.setReqQty(line.qty());
                part.setIssuedQty(0);
                part.setReturnedQty(0);
                long salePrice = sku.retailPriceCents();
                part.setSalePriceCents(salePrice);
                part.setFifoCostTotalCents(0L);
                part.setDiscountCents(0L);
                part.setAmountCents(salePrice * line.qty());
                String payerType = line.payerType() == null
                        ? (reworkDefaultInternal ? "STORE_INTERNAL" : "CUSTOMER") : line.payerType();
                if (!List.of("CUSTOMER", "INSURANCE", "OEM_WARRANTY", "STORE_INTERNAL").contains(payerType)) {
                    throw BizException.badRequest("Unsupported payerType");
                }
                part.setPayerType(payerType);
                part.setPayerId(line.payerId());
                part.setIsAddendum(addendum);
                part.setAddendumConfirmed(!addendum);
                part.setCreatedAt(LocalDateTime.now());
                partMapper.insert(part);
            }
        }
    }

    @Transactional
    public AftWorkOrder quote(long woId) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "SERVICE_ADVISOR");
        AftWorkOrder wo = requireWorkOrder(current, woId);
        requireWritable(wo);
        if (!"RECEPTION".equals(wo.getStatus()) && !"ESTIMATED".equals(wo.getStatus())) {
            throw BizException.conflict("Work order cannot be quoted from " + wo.getStatus());
        }
        recalcTotals(wo);
        wo.setStatus("ESTIMATED");
        workOrderMapper.updateById(wo);
        auditService.record("WRITE", "AFT_WORK_ORDER_QUOTED", "WORK_ORDER", woId, wo.getWoNo(),
                wo.getVin(), "Work order quoted", "SUCCESS");
        return wo;
    }

    private void recalcTotals(AftWorkOrder wo) {
        List<AftWorkOrderLabor> labors = listLabors(wo.getId());
        List<AftWorkOrderPart> parts = listParts(wo.getId());
        long laborTotal = labors.stream().mapToLong(l -> l.getAmountCents() - l.getDiscountCents()).sum();
        long partTotal = parts.stream().mapToLong(p -> p.getAmountCents() - p.getDiscountCents()).sum();
        long subtotal = laborTotal + partTotal;
        long discount = wo.getDiscountCents() == null ? 0 : wo.getDiscountCents();
        if (discount > subtotal) {
            throw BizException.badRequest("Discount exceeds subtotal");
        }
        wo.setLaborTotalCents(laborTotal);
        wo.setPartTotalCents(partTotal);
        wo.setReceivableTotalCents(subtotal - discount);
    }

    public PageResult<AftWorkOrder> listWorkOrders(AftersalesDocumentQuery request,
                                                   Long serviceAdvisorId, String orderType) {
        TenantContext.CurrentUser current = TenantContext.require();
        List<String> statuses = statuses(request.status(), WORK_ORDER_STATUSES);
        AftersalesDocumentQuery.TimeWindow window = AftersalesDocumentQuery.TimeWindow.resolve(
                request.timeField(), request.startDate(), request.endDate(), WORK_ORDER_TIME_FIELDS);
        List<Long> customerIds = matchingCustomerIds(current.tenantId(), request.keyword());
        String likeKeyword = request.likeKeyword();
        DocumentSort.Spec sort = DocumentSort.resolve(request.sortField(), request.sortOrder(),
                WORK_ORDER_SORT_FIELDS);
        String sortField = DocumentSort.field(sort);
        boolean sortAsc = DocumentSort.asc(sort);
        boolean withTotal = request.withTotal() == null || request.withTotal();
        long total = withTotal
                ? Objects.requireNonNullElse(documentQueryMapper.countWorkOrders(
                        current.tenantId(), current.currentStoreId(), statuses, serviceAdvisorId, orderType,
                        likeKeyword, customerIds.isEmpty() ? null : customerIds,
                        window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                        window.dateTimeStart("settledAt"), window.dateTimeEnd("settledAt"),
                        window.dateTimeStart("closedAt"), window.dateTimeEnd("closedAt"),
                        window.dateTimeStart("promisedFinishAt"), window.dateTimeEnd("promisedFinishAt")), 0L)
                : 0L;
        List<AftWorkOrder> items = documentQueryMapper.listWorkOrders(
                current.tenantId(), current.currentStoreId(), statuses, serviceAdvisorId, orderType,
                likeKeyword, customerIds.isEmpty() ? null : customerIds,
                window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                window.dateTimeStart("settledAt"), window.dateTimeEnd("settledAt"),
                window.dateTimeStart("closedAt"), window.dateTimeEnd("closedAt"),
                window.dateTimeStart("promisedFinishAt"), window.dateTimeEnd("promisedFinishAt"),
                request.page().size(), request.page().offset(), sortField, sortAsc);
        enrichWorkOrderCustomers(items);
        Map<String, Object> summary = workOrderSummary(current, total, statuses, serviceAdvisorId,
                orderType, likeKeyword, customerIds, window);
        summary.put("totalCount", withTotal ? total : null);
        return PageResult.of(items, total, request.page().page(), request.page().size(), summary);
    }

    public ResponseEntity<StreamingResponseBody> exportWorkOrders(AftersalesDocumentQuery request,
                                                                  Long serviceAdvisorId,
                                                                  String orderType) {
        TenantContext.CurrentUser current = TenantContext.require();
        List<String> statuses = statuses(request.status(), WORK_ORDER_STATUSES);
        AftersalesDocumentQuery.TimeWindow window = AftersalesDocumentQuery.TimeWindow.resolve(
                request.timeField(), request.startDate(), request.endDate(), WORK_ORDER_TIME_FIELDS);
        List<Long> customerIds = matchingCustomerIds(current.tenantId(), request.keyword());
        String likeKeyword = request.likeKeyword();
        DocumentSort.Spec sort = DocumentSort.resolve(request.sortField(), request.sortOrder(),
                WORK_ORDER_SORT_FIELDS);
        String sortField = DocumentSort.field(sort);
        boolean sortAsc = DocumentSort.asc(sort);
        List<Long> effectiveCustomerIds = customerIds.isEmpty() ? null : customerIds;
        boolean canViewCost = current.canViewPartCost();
        List<String> headers = canViewCost
                ? WORK_ORDER_EXPORT_HEADERS
                : WORK_ORDER_EXPORT_HEADERS.stream().filter(header -> !header.equals("配件成本(元)")).toList();
        Map<String, Object> filters = exportFilters(request);
        filters.put("serviceAdvisorId", serviceAdvisorId);
        filters.put("orderType", orderType);
        return documentExportService.export(
                "AFTERSALES", "AFT_WORK_ORDER", "aft_work_orders", filters, headers,
                order -> workOrderCsvRow(order, canViewCost),
                () -> Objects.requireNonNullElse(documentQueryMapper.countWorkOrders(
                        current.tenantId(), current.currentStoreId(), statuses, serviceAdvisorId,
                        orderType, likeKeyword, effectiveCustomerIds,
                        window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                        window.dateTimeStart("settledAt"), window.dateTimeEnd("settledAt"),
                        window.dateTimeStart("closedAt"), window.dateTimeEnd("closedAt"),
                        window.dateTimeStart("promisedFinishAt"),
                        window.dateTimeEnd("promisedFinishAt")), 0L),
                (page, size) -> {
                    List<AftWorkOrder> batch = documentQueryMapper.listWorkOrders(
                            current.tenantId(), current.currentStoreId(), statuses, serviceAdvisorId,
                            orderType, likeKeyword, effectiveCustomerIds,
                            window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                            window.dateTimeStart("settledAt"), window.dateTimeEnd("settledAt"),
                            window.dateTimeStart("closedAt"), window.dateTimeEnd("closedAt"),
                            window.dateTimeStart("promisedFinishAt"),
                            window.dateTimeEnd("promisedFinishAt"),
                            size, (long) (page - 1) * size, sortField, sortAsc);
                    enrichWorkOrderCustomers(batch);
                    if (canViewCost) {
                        enrichWorkOrderCosts(batch);
                    }
                    return batch;
                });
    }

    private Map<String, Object> workOrderSummary(TenantContext.CurrentUser current, long total,
                                                 List<String> statuses, Long serviceAdvisorId,
                                                 String orderType, String likeKeyword,
                                                 List<Long> customerIds,
                                                 AftersalesDocumentQuery.TimeWindow window) {
        Map<String, Object> totals = documentQueryMapper.summarizeWorkOrders(
                current.tenantId(), current.currentStoreId(), statuses, serviceAdvisorId, orderType,
                likeKeyword, customerIds.isEmpty() ? null : customerIds,
                window.dateTimeStart("createdAt"), window.dateTimeEnd("createdAt"),
                window.dateTimeStart("settledAt"), window.dateTimeEnd("settledAt"),
                window.dateTimeStart("closedAt"), window.dateTimeEnd("closedAt"),
                window.dateTimeStart("promisedFinishAt"), window.dateTimeEnd("promisedFinishAt"));
        long receivable = totals == null ? 0L : toLong(totals.get("receivable_total_cents"));
        long paid = totals == null ? 0L : toLong(totals.get("paid_total_cents"));
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalCount", total);
        summary.put("receivableTotalCents", String.valueOf(receivable));
        summary.put("paidTotalCents", String.valueOf(paid));
        return summary;
    }

    private List<?> workOrderCsvRow(AftWorkOrder order, boolean canViewCost) {
        List<Object> row = new ArrayList<>();
        row.add(nullToEmpty(order.getWoNo()));
        row.add(order.getReceptionId() == null ? "" : String.valueOf(order.getReceptionId()));
        row.add(nullToEmpty(order.getVin()));
        row.add(nullToEmpty(order.getPlateNo()));
        row.add(nullToEmpty(order.getCustomerName()));
        row.add(nullToEmpty(order.getCustomerMobileMasked()));
        row.add(order.getServiceAdvisorId() == null ? "" : String.valueOf(order.getServiceAdvisorId()));
        row.add(nullToEmpty(order.getRepairType()));
        row.add(nullToEmpty(order.getStatus()));
        row.add(CsvExportWriter.formatCents(order.getLaborTotalCents()));
        row.add(CsvExportWriter.formatCents(order.getPartTotalCents()));
        row.add(CsvExportWriter.formatCents(order.getDiscountCents()));
        row.add(CsvExportWriter.formatCents(order.getReceivableTotalCents()));
        row.add(CsvExportWriter.formatCents(order.getPaidTotalCents()));
        if (canViewCost) {
            row.add(CsvExportWriter.formatCents(order.getPartCostTotalCents()));
        }
        row.add(formatDateTime(order.getCreatedAt()));
        row.add(formatDateTime(order.getSettledAt()));
        row.add(formatDateTime(order.getClosedAt()));
        return row;
    }

    private void enrichWorkOrderCustomers(List<AftWorkOrder> orders) {
        if (orders == null || orders.isEmpty()) {
            return;
        }
        List<Long> customerIds = orders.stream().map(AftWorkOrder::getCustomerId)
                .filter(Objects::nonNull).distinct().toList();
        if (customerIds.isEmpty()) {
            return;
        }
        Map<Long, Customer> customers = new LinkedHashMap<>();
        for (Long customerId : customerIds) {
            Customer customer = customerMapper.selectById(customerId);
            if (customer != null) {
                customerFacade.decryptPii(customer);
                customers.put(customerId, customer);
            }
        }
        for (AftWorkOrder order : orders) {
            if (order.getCustomerId() != null) {
                Customer customer = customers.get(order.getCustomerId());
                if (customer != null) {
                    order.setCustomerName(customer.getCustomerName());
                    order.setCustomerMobileMasked(PiiMasking.maskMobile(customer.getMobile()));
                }
            }
        }
    }

    private void enrichWorkOrderCosts(List<AftWorkOrder> orders) {
        if (orders == null || orders.isEmpty()) {
            return;
        }
        List<Long> woIds = orders.stream().map(AftWorkOrder::getId)
                .filter(Objects::nonNull).distinct().toList();
        if (woIds.isEmpty()) {
            return;
        }
        long tenantId = orders.getFirst().getTenantId();
        Map<Long, Long> costs = new LinkedHashMap<>();
        for (Map<String, Object> row : documentQueryMapper.sumWorkOrderPartCosts(tenantId, woIds)) {
            costs.put(toLong(row.get("wo_id")), toLong(row.get("cost_total_cents")));
        }
        for (AftWorkOrder order : orders) {
            order.setPartCostTotalCents(costs.getOrDefault(order.getId(), 0L));
        }
    }

    private List<Long> matchingCustomerIds(long tenantId, String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return List.of();
        }
        String trimmed = keyword.trim();
        List<Customer> matched = new ArrayList<>(customerMapper.selectList(
                new LambdaQueryWrapper<Customer>()
                        .eq(Customer::getTenantId, tenantId)
                        .like(Customer::getCustomerName, trimmed)));
        matched.addAll(customerFacade.findByMobile(tenantId, trimmed));
        return matched.stream().map(Customer::getId).filter(Objects::nonNull).distinct().toList();
    }

    private List<String> statuses(String raw, Set<String> allowed) {
        return PageRequest.parseStatuses(raw, allowed).stream().toList();
    }

    private Map<String, Object> exportFilters(AftersalesDocumentQuery request) {
        Map<String, Object> filters = new LinkedHashMap<>();
        filters.put("status", request.status());
        filters.put("keyword", request.keyword());
        filters.put("timeField", request.timeField());
        filters.put("startDate", request.startDate());
        filters.put("endDate", request.endDate());
        return filters;
    }

    private static long toLong(Object value) {
        if (value == null) {
            return 0L;
        }
        return value instanceof Number number ? number.longValue() : Long.parseLong(String.valueOf(value));
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String formatDateTime(LocalDateTime value) {
        return value == null ? "" : value.toString().replace('T', ' ');
    }

    public DetailView detail(long woId) {
        TenantContext.CurrentUser current = TenantContext.require();
        AftWorkOrder wo = requireWorkOrder(current, woId);
        AftReception reception = wo.getReceptionId() == null ? null
                : receptionMapper.selectById(wo.getReceptionId());
        List<AftWorkOrderPart> parts = listParts(woId);
        if (!current.canViewPartCost()) {
            for (AftWorkOrderPart part : parts) {
                part.setFifoCostTotalCents(null);
            }
        }
        return new DetailView(wo, reception, listLabors(woId), parts,
                receivableFacade.listByBiz(current.tenantId(), current.currentStoreId(), "WORK_ORDER", woId),
                contractFacade.listForBiz(current.currentStoreId(), "AFTERSALES_AUTH", woId),
                approvalFacade.findByBiz("AFTER_DISCOUNT", woId),
                inventoryService.listTxn(woId), inventoryService.listStock(),
                wo.getOrigWoId() == null ? null : workOrderMapper.selectById(wo.getOrigWoId()),
                workOrderMapper.selectList(new LambdaQueryWrapper<AftWorkOrder>()
                        .eq(AftWorkOrder::getOrigWoId, woId)
                        .orderByDesc(AftWorkOrder::getId)),
                queryMapper.listWorkOrderReversals(current.tenantId(), current.currentStoreId(), woId));
    }

    private List<AftWorkOrderLabor> listLabors(long woId) {
        return laborMapper.selectList(new LambdaQueryWrapper<AftWorkOrderLabor>()
                .eq(AftWorkOrderLabor::getWoId, woId).orderByAsc(AftWorkOrderLabor::getId));
    }

    private List<AftWorkOrderPart> listParts(long woId) {
        return partMapper.selectList(new LambdaQueryWrapper<AftWorkOrderPart>()
                .eq(AftWorkOrderPart::getWoId, woId).orderByAsc(AftWorkOrderPart::getId));
    }

    public List<ContractFacade.ContractView> contracts(long woId) {
        return contracts(woId, null, null, null);
    }

    public List<ContractFacade.ContractView> contracts(long woId,
                                                       String timeField, String startDate,
                                                       String endDate) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireWorkOrder(current, woId);
        return contractFacade.listForBiz(current.currentStoreId(), "AFTERSALES_AUTH", woId,
                timeField, startDate, endDate);
    }

    @Transactional
    public ContractFacade.ContractView createContract(long woId, String contractType) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "SERVICE_ADVISOR");
        AftWorkOrder wo = requireWorkOrder(current, woId);
        requireWritable(wo);
        if ("PDI_INSTALL".equals(wo.getRepairType())) {
            throw BizException.conflict("PDI_INSTALL work orders are internal and do not require e-sign");
        }
        ContractFacade.ContractView contract = contractFacade.createDemoContract(
                current.currentStoreId(), "AFTERSALES_AUTH",
                woId, contractType, wo.getWoNo());
        auditService.record("WRITE", "AFT_CONTRACT_CREATED", "WORK_ORDER", woId, wo.getWoNo(),
                wo.getVin(), "Contract created: " + contract.contractNo() + " (" + contractType + ")",
                "SUCCESS", "NORMAL", null);
        return contract;
    }

    @Transactional
    public ContractFacade.ContractView signContract(long woId, String contractType) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "SERVICE_ADVISOR");
        AftWorkOrder wo = requireWorkOrder(current, woId);
        requireWritable(wo);
        ContractFacade.ContractView signed = contractFacade.signLatestDemoContract(
                current.currentStoreId(), "AFTERSALES_AUTH", woId, contractType);
        auditService.record("WRITE", "AFT_CONTRACT_SIGNED", "WORK_ORDER", woId, wo.getWoNo(),
                wo.getVin(), "Contract signed: " + signed.contractNo(), "SUCCESS");
        return signed;
    }

    @Transactional
    public ContractFacade.ContractView voidContract(long woId, String contractType) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "SERVICE_ADVISOR");
        AftWorkOrder wo = requireWorkOrder(current, woId);
        ContractFacade.ContractView contract = contractFacade.voidLatestDemoContract(
                current.currentStoreId(), "AFTERSALES_AUTH", woId, contractType);
        auditService.record("WRITE", "AFT_CONTRACT_VOIDED", "WORK_ORDER", woId, wo.getWoNo(),
                wo.getVin(), "Contract voided: " + contract.contractNo(), "SUCCESS");
        return contract;
    }

    @Transactional
    public AftReception cancelReception(long receptionId) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "SERVICE_ADVISOR");
        AftReception reception = receptionMapper.selectById(receptionId);
        if (reception == null || !reception.getTenantId().equals(current.tenantId())
                || !reception.getStoreId().equals(current.currentStoreId())) {
            throw BizException.notFound("Reception not found in the current store");
        }
        if (!"DRAFT".equals(reception.getStatus())) {
            throw BizException.conflict("Only DRAFT reception can be cancelled");
        }
        reception.setStatus("CANCELLED");
        reception.setCancelledAt(LocalDateTime.now());
        receptionMapper.updateById(reception);
        auditService.record("WRITE", "AFT_RECEPTION_CANCELLED", "AFT_RECEPTION", receptionId,
                reception.getReceptionNo(), reception.getVin(), "Reception cancelled", "SUCCESS");
        return reception;
    }

    @Transactional
    public AftWorkOrder cancelWorkOrder(long woId) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "SERVICE_ADVISOR", "AFTERSALES_MANAGER");
        AftWorkOrder wo = requireWorkOrder(current, woId);
        if (READ_ONLY_STATUSES.contains(wo.getStatus())) {
            throw BizException.conflict("Work order cannot be cancelled from " + wo.getStatus());
        }
        wo.setStatus("CANCELLED");
        wo.setCancelledAt(LocalDateTime.now());
        workOrderMapper.updateById(wo);
        auditService.record("WRITE", "AFT_WORK_ORDER_CANCELLED", "WORK_ORDER", woId, wo.getWoNo(),
                wo.getVin(), "Work order cancelled", "SUCCESS");
        return wo;
    }

    @Transactional
    public AftWorkOrder dispatch(long woId, DispatchRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "SERVICE_ADVISOR", "AFTERSALES_MANAGER");
        AftWorkOrder wo = requireWorkOrder(current, woId);
        requireWritable(wo);
        if (!"ESTIMATED".equals(wo.getStatus())) {
            throw BizException.conflict("Work order must be ESTIMATED before dispatch");
        }
        if (!"PDI_INSTALL".equals(wo.getRepairType())
                && !contractFacade.hasSignedContract(current.currentStoreId(), "AFTERSALES_AUTH",
                woId, "MAIN")) {
            throw BizException.conflict("Please complete the after-sales authorization e-sign first");
        }
        long technicianId = request.technicianId() > 0 ? request.technicianId() : current.userId();
        List<AftWorkOrderLabor> labors = listLabors(woId);
        for (AftWorkOrderLabor labor : labors) {
            labor.setTechnicianId(technicianId);
            laborMapper.updateById(labor);
        }
        wo.setStatus("DISPATCHED");
        wo.setDispatchedAt(LocalDateTime.now());
        workOrderMapper.updateById(wo);
        auditService.record("WRITE", "AFT_WORK_ORDER_DISPATCHED", "WORK_ORDER", woId, wo.getWoNo(),
                wo.getVin(), "Dispatched to technician " + technicianId, "SUCCESS");
        return wo;
    }

    @Transactional
    public AftWorkOrder start(long woId) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "TECHNICIAN");
        AftWorkOrder wo = requireWorkOrder(current, woId);
        requireWritable(wo);
        if (!"DISPATCHED".equals(wo.getStatus())) {
            throw BizException.conflict("Work order must be DISPATCHED before start");
        }
        wo.setStatus("IN_REPAIR");
        wo.setRepairStartedAt(LocalDateTime.now());
        workOrderMapper.updateById(wo);
        auditService.record("WRITE", "AFT_WORK_ORDER_STARTED", "WORK_ORDER", woId, wo.getWoNo(),
                wo.getVin(), "Work order started", "SUCCESS");
        return wo;
    }

    @Transactional
    public AftWorkOrder addAddendum(long woId, AddAddendumRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "SERVICE_ADVISOR", "TECHNICIAN");
        AftWorkOrder wo = requireWorkOrder(current, woId);
        requireWritable(wo);
        if (!"IN_REPAIR".equals(wo.getStatus())) {
            throw BizException.conflict("Addenda are only allowed while the work order is IN_REPAIR");
        }
        if ((request.labors() == null || request.labors().isEmpty())
                && (request.parts() == null || request.parts().isEmpty())) {
            throw BizException.badRequest("At least one addendum line is required");
        }
        addLines(wo, request.labors(), request.parts(), true);
        wo.setHasPendingAddendum(true);
        recalcTotals(wo);
        workOrderMapper.updateById(wo);
        auditService.record("WRITE", "AFT_ADDENDUM_ADDED", "WORK_ORDER", woId, wo.getWoNo(),
                wo.getVin(), "Addendum lines added", "SUCCESS");
        return wo;
    }

    @Transactional
    public AftWorkOrder confirmAddendum(long woId) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "SERVICE_ADVISOR");
        AftWorkOrder wo = requireWorkOrder(current, woId);
        requireWritable(wo);
        List<AftWorkOrderLabor> labors = listLabors(woId);
        List<AftWorkOrderPart> parts = listParts(woId);
        long addendumTotal = labors.stream()
                .filter(l -> Boolean.TRUE.equals(l.getIsAddendum()) && !Boolean.TRUE.equals(l.getAddendumConfirmed()))
                .mapToLong(l -> l.getAmountCents() - l.getDiscountCents()).sum()
                + parts.stream()
                .filter(p -> Boolean.TRUE.equals(p.getIsAddendum()) && !Boolean.TRUE.equals(p.getAddendumConfirmed()))
                .mapToLong(p -> p.getAmountCents() - p.getDiscountCents()).sum();
        if (addendumTotal == 0) {
            throw BizException.conflict("No pending addendum to confirm");
        }
        if (addendumTotal >= addendumEsignThresholdCents
                && !contractFacade.hasSignedContract(current.currentStoreId(), "AFTERSALES_AUTH",
                woId, "SUPPLEMENT")) {
            throw BizException.conflict(
                    "High-value addendum requires a signed electronic supplementary authorization");
        }
        for (AftWorkOrderLabor labor : labors) {
            if (Boolean.TRUE.equals(labor.getIsAddendum()) && !Boolean.TRUE.equals(labor.getAddendumConfirmed())) {
                labor.setAddendumConfirmed(true);
                laborMapper.updateById(labor);
            }
        }
        for (AftWorkOrderPart part : parts) {
            if (Boolean.TRUE.equals(part.getIsAddendum()) && !Boolean.TRUE.equals(part.getAddendumConfirmed())) {
                part.setAddendumConfirmed(true);
                partMapper.updateById(part);
            }
        }
        wo.setHasPendingAddendum(false);
        recalcTotals(wo);
        workOrderMapper.updateById(wo);
        auditService.record("WRITE", "AFT_ADDENDUM_CONFIRMED", "WORK_ORDER", woId, wo.getWoNo(),
                wo.getVin(), "Customer confirmed addendum", "SUCCESS");
        return wo;
    }

    @Transactional
    public AftWorkOrder completeLabor(long woId, long laborId) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "TECHNICIAN");
        AftWorkOrder wo = requireWorkOrder(current, woId);
        requireWritable(wo);
        if (!"IN_REPAIR".equals(wo.getStatus())) {
            throw BizException.conflict("Labor can only be completed while IN_REPAIR");
        }
        AftWorkOrderLabor labor = laborMapper.selectById(laborId);
        if (labor == null || !labor.getWoId().equals(woId)) {
            throw BizException.notFound("Labor line not found");
        }
        if (Boolean.TRUE.equals(labor.getIsAddendum()) && !Boolean.TRUE.equals(labor.getAddendumConfirmed())) {
            throw BizException.conflict("Addendum labor requires customer confirmation before completion");
        }
        labor.setStatus("COMPLETED");
        laborMapper.updateById(labor);
        auditService.record("WRITE", "AFT_LABOR_COMPLETED", "WORK_ORDER", woId, wo.getWoNo(),
                wo.getVin(), "Labor completed: " + labor.getLaborName(), "SUCCESS");
        return wo;
    }

    @Transactional
    public AftWorkOrder requestDiscount(long woId, DiscountRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "SERVICE_ADVISOR");
        AftWorkOrder wo = requireWorkOrder(current, woId);
        requireWritable(wo);
        if (!List.of("ESTIMATED", "DISPATCHED", "IN_REPAIR", "QC_PASSED").contains(wo.getStatus())) {
            throw BizException.conflict("Discount cannot be requested from " + wo.getStatus());
        }
        Money.requirePositive(request.discountCents(), "discountCents");
        recalcTotals(wo);
        if (request.discountCents() > wo.getLaborTotalCents() + wo.getPartTotalCents()) {
            throw BizException.badRequest("Discount exceeds subtotal");
        }
        ApprovalFacade.ApprovalResult result = approvalFacade.requestDiscount(
                current.currentStoreId(), woId, wo.getWoNo(), request.discountCents(),
                request.reason(), wo.getVin());
        wo.setDiscountCents(request.discountCents());
        wo.setDiscountApprovalId(result.instanceId());
        recalcTotals(wo);
        workOrderMapper.updateById(wo);
        return wo;
    }

    @Transactional
    public AftWorkOrder qc(long woId) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "QC_INSPECTOR");
        AftWorkOrder wo = requireWorkOrder(current, woId);
        requireWritable(wo);
        if (!"IN_REPAIR".equals(wo.getStatus())) {
            throw BizException.conflict("Work order must be IN_REPAIR before QC");
        }
        List<AftWorkOrderLabor> labors = listLabors(woId);
        if (labors.isEmpty()) {
            throw BizException.conflict("Work order has no labor lines");
        }
        if (labors.stream().anyMatch(l -> !"COMPLETED".equals(l.getStatus()))) {
            throw BizException.conflict("All labor lines must be completed before QC");
        }
        if (labors.stream().anyMatch(l -> Boolean.TRUE.equals(l.getIsAddendum())
                && !Boolean.TRUE.equals(l.getAddendumConfirmed()))) {
            throw BizException.conflict("Pending addenda must be confirmed before QC");
        }
        boolean technician = current.hasRole("TECHNICIAN")
                && labors.stream().anyMatch(l -> current.userId() == (l.getTechnicianId() == null ? -1L : l.getTechnicianId()));
        if (technician) {
            throw BizException.forbidden("QC inspector cannot be the same person as the technician");
        }
        wo.setStatus("QC_PASSED");
        wo.setQcBy(current.userId());
        wo.setQcAt(LocalDateTime.now());
        workOrderMapper.updateById(wo);
        auditService.record("WRITE", "AFT_WORK_ORDER_QC_PASSED", "WORK_ORDER", woId, wo.getWoNo(),
                wo.getVin(), "QC passed", "SUCCESS");
        return wo;
    }

    @Transactional
    public AftWorkOrder settle(long woId) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "SERVICE_ADVISOR", "AFTERSALES_MANAGER");
        AftWorkOrder wo = requireWorkOrder(current, woId);
        requireWritable(wo);
        if (!"QC_PASSED".equals(wo.getStatus())) {
            throw BizException.conflict("Work order must be QC_PASSED before settlement");
        }
        if (Boolean.TRUE.equals(wo.getHasPendingAddendum())) {
            throw BizException.conflict("Pending addenda must be confirmed before settlement");
        }
        if (wo.getDiscountCents() != null && wo.getDiscountCents() > 0) {
            ApprovalFacade.ApprovalResult approval = approvalFacade.findByBiz("AFTER_DISCOUNT", woId);
            Long completedReversals = queryMapper.countCompletedReversalsWithTotal(
                    current.tenantId(), current.currentStoreId(), woId,
                    wo.getLaborTotalCents() + wo.getPartTotalCents() - wo.getDiscountCents());
            boolean reversed = completedReversals != null && completedReversals > 0;
            if ((approval == null || !approval.approved()) && !reversed) {
                throw BizException.conflict("Discount approval must be approved before settlement");
            }
        }
        recalcTotals(wo);
        List<AftWorkOrderLabor> labors = listLabors(woId);
        List<AftWorkOrderPart> parts = listParts(woId);
        Map<String, Long> byPayer = new LinkedHashMap<>();
        Map<String, Long> payerIds = new LinkedHashMap<>();
        for (AftWorkOrderLabor labor : labors) {
            String key = labor.getPayerType() + ":" + (labor.getPayerId() == null ? 0 : labor.getPayerId());
            byPayer.merge(key, labor.getAmountCents() - labor.getDiscountCents(), Long::sum);
            payerIds.putIfAbsent(key, labor.getPayerId());
        }
        for (AftWorkOrderPart part : parts) {
            String key = part.getPayerType() + ":" + (part.getPayerId() == null ? 0 : part.getPayerId());
            byPayer.merge(key, part.getAmountCents() - part.getDiscountCents(), Long::sum);
            payerIds.putIfAbsent(key, part.getPayerId());
        }
        long discountLeft = wo.getDiscountCents() == null ? 0 : wo.getDiscountCents();
        long customerTotal = byPayer.entrySet().stream()
                .filter(e -> e.getKey().startsWith("CUSTOMER:"))
                .mapToLong(Map.Entry::getValue).sum();
        if (discountLeft > 0) {
            long applied = Math.min(discountLeft, customerTotal);
            long remaining = applied;
            for (Map.Entry<String, Long> entry : byPayer.entrySet()) {
                if (remaining == 0) {
                    break;
                }
                if (entry.getKey().startsWith("CUSTOMER:")) {
                    long cut = Math.min(remaining, entry.getValue());
                    entry.setValue(entry.getValue() - cut);
                    remaining -= cut;
                }
            }
        }
        List<Receivable> existing = receivableFacade.listByBiz(
                current.tenantId(), current.currentStoreId(), "WORK_ORDER", woId);
        boolean hasClosed = existing.stream().anyMatch(r -> "CLOSED".equals(r.getStatus()));
        long version = existing.stream().filter(r -> "CLOSED".equals(r.getStatus())).count() + 1;
        for (Map.Entry<String, Long> entry : byPayer.entrySet()) {
            String payerType = entry.getKey().substring(0, entry.getKey().indexOf(':'));
            if ("STORE_INTERNAL".equals(payerType) || entry.getValue() <= 0) {
                continue;
            }
            boolean exists = existing.stream()
                    .filter(r -> !"CLOSED".equals(r.getStatus()))
                    .anyMatch(r -> r.getArNo().contains("-" + payerType + "-"));
            if (exists) {
                continue;
            }
            String payerName = resolvePayerName(payerType, payerIds.get(entry.getKey()), wo.getCustomerId());
            String arNo = "AR-" + wo.getWoNo() + "-" + payerType + "-"
                    + (payerIds.get(entry.getKey()) == null ? "0" : payerIds.get(entry.getKey()))
                    + (hasClosed ? "-R" + version : "");
            receivableFacade.createForWorkOrder(current.tenantId(), current.currentStoreId(),
                    woId, arNo, payerName, entry.getValue());
        }
        wo.setStatus("SETTLED");
        wo.setSettledAt(LocalDateTime.now());
        recalcTotals(wo);
        workOrderMapper.updateById(wo);
        auditService.record("WRITE", "AFT_WORK_ORDER_SETTLED", "WORK_ORDER", woId, wo.getWoNo(),
                wo.getVin(), "Work order settled", "SUCCESS");
        return wo;
    }

    private String resolvePayerName(String payerType, Long payerId, long customerId) {
        return switch (payerType) {
            case "CUSTOMER" -> customerFacade.requireCustomer(customerId).getCustomerName();
            case "INSURANCE" -> "保险公司-" + (payerId == null ? "0" : payerId);
            case "OEM_WARRANTY" -> "主机厂-" + (payerId == null ? "0" : payerId);
            default -> payerType;
        };
    }

    @Transactional
    public AftWorkOrder close(long woId) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "SERVICE_ADVISOR", "AFTERSALES_MANAGER");
        AftWorkOrder wo = requireWorkOrder(current, woId);
        if (!"SETTLED".equals(wo.getStatus())) {
            throw BizException.conflict("Work order must be SETTLED before release");
        }
        List<Receivable> receivables = receivableFacade.listByBiz(
                current.tenantId(), current.currentStoreId(), "WORK_ORDER", woId);
        boolean customerUnpaid = receivables.stream()
                .filter(r -> r.getArNo().contains("-CUSTOMER-"))
                .anyMatch(r -> !"PAID".equals(r.getStatus()));
        if (customerUnpaid) {
            throw BizException.conflict("Customer self-pay receivable must be fully paid before release");
        }
        List<AftWorkOrderLabor> labors = listLabors(woId);
        List<AftWorkOrderPart> parts = listParts(woId);
        boolean needsClaimDoc = labors.stream().anyMatch(l -> List.of("INSURANCE", "OEM_WARRANTY")
                .contains(l.getPayerType()) && l.getAmountCents() > 0)
                || parts.stream().anyMatch(p -> List.of("INSURANCE", "OEM_WARRANTY")
                .contains(p.getPayerType()) && p.getAmountCents() > 0);
        if (needsClaimDoc && wo.getClaimDocFileId() == null) {
            throw BizException.conflict("Insurance loss assessment / warranty claim document is required before release");
        }
        wo.setStatus("CLOSED");
        wo.setClosedAt(LocalDateTime.now());
        workOrderMapper.updateById(wo);
        auditService.record("WRITE", "AFT_WORK_ORDER_CLOSED", "WORK_ORDER", woId, wo.getWoNo(),
                wo.getVin(), "Work order released and closed", "SUCCESS");
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("tenantId", current.tenantId());
        payload.put("storeId", current.currentStoreId());
        payload.put("woId", wo.getId());
        payload.put("customerId", wo.getCustomerId());
        payload.put("customerVehicleId", wo.getCustomerVehicleId());
        payload.put("vin", wo.getVin());
        payload.put("repairType", wo.getRepairType());
        payload.put("mileageKm", lastMileage(wo));
        payload.put("closedAt", wo.getClosedAt().toString());
        try {
            outboxWriter.append(current.tenantId(), current.currentStoreId(),
                    "WorkOrderClosedEvent", "WORK_ORDER_CLOSED:" + woId,
                    objectMapper.writeValueAsString(payload));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize WorkOrderClosedEvent", ex);
        }
        return wo;
    }

    private Integer lastMileage(AftWorkOrder wo) {
        if (wo.getReceptionId() == null) {
            return null;
        }
        AftReception reception = receptionMapper.selectById(wo.getReceptionId());
        return reception == null ? null : reception.getMileageKm();
    }

    @Transactional
    public AftWorkOrder attachClaimDoc(long woId, long fileId) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireRole(current, "GROUP_ADMIN", "SERVICE_ADVISOR");
        AftWorkOrder wo = requireWorkOrder(current, woId);
        if (!List.of("QC_PASSED", "SETTLED").contains(wo.getStatus())) {
            throw BizException.conflict("Claim document can only be attached after QC");
        }
        wo.setClaimDocFileId(fileId);
        workOrderMapper.updateById(wo);
        auditService.record("WRITE", "AFT_CLAIM_DOC_ATTACHED", "WORK_ORDER", woId, wo.getWoNo(),
                wo.getVin(), "Claim document attached: " + fileId, "SUCCESS");
        return wo;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onApprovalCompleted(ApprovalCompletedEvent event) {
        if (!"WORK_ORDER".equals(event.bizType()) && !"AFTER_DISCOUNT".equals(event.bizType())) {
            return;
        }
        TenantContext.CurrentUser previous = TenantContext.peek();
        TenantContext.set(new TenantContext.CurrentUser(
                event.tenantId(), 0L, "SYSTEM", event.storeId(),
                List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
        try {
            AftWorkOrder wo = workOrderMapper.selectById(event.bizId());
            if (wo == null || !wo.getStoreId().equals(event.storeId())) {
                return;
            }
            if (!event.approved()) {
                wo.setDiscountCents(0L);
                wo.setDiscountApprovalId(null);
                recalcTotals(wo);
                workOrderMapper.updateById(wo);
            }
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }

    @EventListener
    public void onReceivablePaid(com.ld.cardealer.finance.api.ReceivablePaidEvent event) {
        if (!"WORK_ORDER".equals(event.bizType())) {
            return;
        }
        TenantContext.CurrentUser current = TenantContext.require();
        if (event.tenantId() != current.tenantId()) {
            return;
        }
        AftWorkOrder wo = workOrderMapper.selectById(event.bizId());
        if (wo == null || !wo.getStoreId().equals(event.storeId())) {
            return;
        }
        long paid = receivableFacade.listByBiz(event.tenantId(), event.storeId(), "WORK_ORDER", wo.getId())
                .stream().mapToLong(Receivable::getReceivedCents).sum();
        wo.setPaidTotalCents(paid);
        workOrderMapper.updateById(wo);
    }

    private void requireWritable(AftWorkOrder wo) {
        if (READ_ONLY_STATUSES.contains(wo.getStatus())) {
            throw BizException.conflict(
                    "Settled or closed work orders are read-only; use the reversal process (not implemented yet)");
        }
    }

    private void requireRole(TenantContext.CurrentUser current, String... roles) {
        if (!current.hasAnyRole(roles)) {
            throw BizException.forbidden("Current role cannot perform this action");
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
}
