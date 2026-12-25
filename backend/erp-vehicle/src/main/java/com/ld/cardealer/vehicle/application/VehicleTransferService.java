package com.ld.cardealer.vehicle.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.approval.api.ApprovalCompletedEvent;
import com.ld.cardealer.approval.api.ApprovalFacade;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.DocumentTimeQuery;
import com.ld.cardealer.finance.api.PayableFacade;
import com.ld.cardealer.finance.api.ReceivableFacade;
import com.ld.cardealer.infra.audit.AuditService;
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
import java.util.function.Supplier;

@Service
public class VehicleTransferService {

    public static final java.util.Map<String, DocumentTimeQuery.Field> TIME_FIELDS = java.util.Map.of(
            "createdAt", new DocumentTimeQuery.Field("createdAt", "created_at", DocumentTimeQuery.Kind.DATETIME),
            "shippedAt", new DocumentTimeQuery.Field("shippedAt", "shipped_at", DocumentTimeQuery.Kind.DATETIME),
            "receivedAt", new DocumentTimeQuery.Field("receivedAt", "received_at", DocumentTimeQuery.Kind.DATETIME));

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

    public VehicleTransferService(TransferOrderMapper transferOrderMapper,
                                  TransferOrderItemMapper transferItemMapper,
                                  VehicleMapper vehicleMapper, VehicleCatalogFacade vehicleCatalogFacade,
                                  ApprovalFacade approvalFacade, ReceivableFacade receivableFacade,
                                  PayableFacade payableFacade, AuditService auditService,
                                  DistributedLock distributedLock, VehicleFacade vehicleFacade) {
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
    }

    public List<TransferOrder> list() {
        return list(null, null, null);
    }

    public List<TransferOrder> list(String timeField, String startDate, String endDate) {
        TenantContext.CurrentUser current = TenantContext.require();
        DocumentTimeQuery.Resolved resolved =
                DocumentTimeQuery.resolve(timeField, startDate, endDate, TIME_FIELDS);
        LambdaQueryWrapper<TransferOrder> wrapper = new LambdaQueryWrapper<TransferOrder>()
                .eq(TransferOrder::getTenantId, current.tenantId())
                .and(query -> query.eq(TransferOrder::getFromStoreId, current.currentStoreId())
                        .or().eq(TransferOrder::getToStoreId, current.currentStoreId()));
        DocumentTimeQuery.Range range = resolved.range();
        if (range.hasBound()) {
            switch (resolved.timeField()) {
                case "shippedAt" -> wrapper.ge(TransferOrder::getShippedAt, range.startInclusive())
                        .lt(TransferOrder::getShippedAt, range.endExclusive());
                case "receivedAt" -> wrapper.ge(TransferOrder::getReceivedAt, range.startInclusive())
                        .lt(TransferOrder::getReceivedAt, range.endExclusive());
                default -> wrapper.ge(TransferOrder::getCreatedAt, range.startInclusive())
                        .lt(TransferOrder::getCreatedAt, range.endExclusive());
            }
        }
        return transferOrderMapper.selectList(wrapper
                .orderByDesc(TransferOrder::getCreatedAt)
                .orderByDesc(TransferOrder::getId));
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
