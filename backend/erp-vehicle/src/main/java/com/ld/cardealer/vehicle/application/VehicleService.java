package com.ld.cardealer.vehicle.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.event.CertificateHandedOverEvent;
import com.ld.cardealer.infra.outbox.OutboxWriter;
import com.ld.cardealer.infra.security.DistributedLock;
import com.ld.cardealer.infra.security.LockKeys;
import com.ld.cardealer.infra.security.LockSupport;
import org.springframework.context.ApplicationEventPublisher;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.vehicle.domain.VehicleUnit;
import com.ld.cardealer.vehicle.infrastructure.VehicleMapper;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class VehicleService {

    private final VehicleMapper vehicleMapper;
    private final AuditService auditService;
    private final OutboxWriter outboxWriter;
    private final com.fasterxml.jackson.databind.ObjectMapper objectMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final DistributedLock distributedLock;

    public VehicleService(VehicleMapper vehicleMapper, AuditService auditService,
                          OutboxWriter outboxWriter,
                          com.fasterxml.jackson.databind.ObjectMapper objectMapper,
                          ApplicationEventPublisher eventPublisher,
                          DistributedLock distributedLock) {
        this.vehicleMapper = vehicleMapper;
        this.auditService = auditService;
        this.outboxWriter = outboxWriter;
        this.objectMapper = objectMapper;
        this.eventPublisher = eventPublisher;
        this.distributedLock = distributedLock;
    }

    public List<VehicleUnit> listCurrentStore() {
        TenantContext.CurrentUser current = TenantContext.require();
        LambdaQueryWrapper<VehicleUnit> query = new LambdaQueryWrapper<VehicleUnit>()
                .orderByAsc(VehicleUnit::getId);
        if (current.hasAllStores()) {
            if (!current.permittedStoreIds().isEmpty()) {
                query.in(VehicleUnit::getStoreId, current.permittedStoreIds());
            } else if (!current.hasAllTenantScope()) {
                query.eq(VehicleUnit::getStoreId, -1L);
            }
        } else {
            query.eq(VehicleUnit::getStoreId, current.currentStoreId());
        }
        List<VehicleUnit> units = vehicleMapper.selectList(query);
        if (!current.canViewVehicleCost()) {
            for (VehicleUnit unit : units) {
                unit.setPurchasePriceCents(null);
            }
        }
        return units;
    }

    public Map<String, Object> getById(long vehicleId) {
        TenantContext.CurrentUser current = TenantContext.require();
        VehicleUnit unit = vehicleMapper.selectById(vehicleId);
        if (unit == null || !unit.getStoreId().equals(current.currentStoreId())) {
            throw BizException.notFound("Vehicle is not in the current store");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", unit.getId());
        result.put("vin", unit.getVin());
        result.put("vehicleSkuId", unit.getVehicleSkuId());
        result.put("purchasePriceCents", current.canViewVehicleCost() ? unit.getPurchasePriceCents() : null);
        result.put("certStatus", unit.getCertStatus());
        result.put("status", unit.getStatus());
        result.put("pdiStatus", unit.getPdiStatus());
        result.put("damageStatus", unit.getDamageStatus());
        return result;
    }

    public VehicleUnit markPdi(long vehicleId, String pdiStatus) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "AFTERSALES_MANAGER", "QC_INSPECTOR",
                "STORE_GM", "SERVICE_ADVISOR")) {
            throw BizException.forbidden("Current role cannot update PDI");
        }
        VehicleUnit unit = vehicleMapper.selectById(vehicleId);
        if (unit == null || !unit.getStoreId().equals(current.currentStoreId())) {
            throw BizException.notFound("Vehicle is not in the current store");
        }
        if (!List.of("PASSED", "FAILED").contains(pdiStatus)) {
            throw BizException.badRequest("PDI status must be PASSED or FAILED");
        }
        DistributedLock.LockHandle lock = distributedLock.tryAcquire(
                LockKeys.vehicle(current.tenantId(), unit.getVin()), Duration.ofSeconds(15));
        if (lock == null) {
            throw BizException.conflict("Vehicle is being updated by another request; retry later");
        }
        try {
            unit = vehicleMapper.selectById(vehicleId);
            if (unit == null || !unit.getStoreId().equals(current.currentStoreId())) {
                throw BizException.notFound("Vehicle is not in the current store");
            }
        unit.setPdiStatus(pdiStatus);
        vehicleMapper.updateById(unit);
        auditService.record("WRITE", "VEHICLE_PDI_" + pdiStatus, "VEHICLE_UNIT", vehicleId,
                null, unit.getVin(), "PDI marked " + pdiStatus, "SUCCESS");
        return unit;
        } finally {
            lock.close();
        }
    }

    public VehicleUnit markDamage(long vehicleId, String damageStatus) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "WAREHOUSE_KEEPER", "STORE_GM", "AFTERSALES_MANAGER")) {
            throw BizException.forbidden("Current role cannot update vehicle damage status");
        }
        VehicleUnit unit = vehicleMapper.selectById(vehicleId);
        if (unit == null || !unit.getStoreId().equals(current.currentStoreId())) {
            throw BizException.notFound("Vehicle is not in the current store");
        }
        if (!List.of("DAMAGED_LOCKED", "REPAIRED").contains(damageStatus)) {
            throw BizException.badRequest("damageStatus must be DAMAGED_LOCKED or REPAIRED");
        }
        if ("DAMAGED_LOCKED".equals(damageStatus)
                && !List.of("IN_STOCK", "SALES_LOCKED", "TRANSFER_LOCKED").contains(unit.getStatus())) {
            throw BizException.conflict("Vehicle cannot be marked damaged from " + unit.getStatus());
        }
        if ("DAMAGED_LOCKED".equals(damageStatus)
                && !"NONE".equals(unit.getDamageStatus()) && !"REPAIRED".equals(unit.getDamageStatus())) {
            throw BizException.conflict("Vehicle is already DAMAGED_LOCKED");
        }
        if ("REPAIRED".equals(damageStatus) && !"DAMAGED_LOCKED".equals(unit.getDamageStatus())) {
            throw BizException.conflict("Only DAMAGED_LOCKED vehicle can be marked REPAIRED");
        }
        unit.setDamageStatus(damageStatus);
        vehicleMapper.updateById(unit);
        auditService.record("WRITE", "VEHICLE_DAMAGE_" + damageStatus, "VEHICLE_UNIT", vehicleId,
                null, unit.getVin(), "Vehicle damage status set to " + damageStatus, "SUCCESS");
        return unit;
    }

    public VehicleUnit redeemCertificate(long vehicleId) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "STORE_FINANCE", "GROUP_FINANCE",
                "WAREHOUSE_KEEPER", "STORE_GM")) {
            throw BizException.forbidden("Current role cannot update certificate");
        }
        VehicleUnit unit = vehicleMapper.selectById(vehicleId);
        if (unit == null || !unit.getStoreId().equals(current.currentStoreId())) {
            throw BizException.notFound("Vehicle is not in the current store");
        }
        if (!"PLEDGED".equals(unit.getCertStatus()) && !"NOT_ARRIVED".equals(unit.getCertStatus())) {
            throw BizException.conflict("Certificate is not in a deferred state");
        }
        unit.setCertStatus("REDEEMED");
        vehicleMapper.updateById(unit);
        auditService.record("WRITE", "VEHICLE_CERT_REDEEMED", "VEHICLE_UNIT", vehicleId,
                null, unit.getVin(), "Certificate redeemed or received", "SUCCESS");
        return unit;
    }

    public VehicleUnit handoverCertificate(long vehicleId) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "STORE_FINANCE", "GROUP_FINANCE",
                "WAREHOUSE_KEEPER", "STORE_GM", "SALES_CONSULTANT")) {
            throw BizException.forbidden("Current role cannot update certificate");
        }
        VehicleUnit unit = vehicleMapper.selectById(vehicleId);
        if (unit == null || !unit.getStoreId().equals(current.currentStoreId())) {
            throw BizException.notFound("Vehicle is not in the current store");
        }
        if (!"IN_STORE".equals(unit.getCertStatus()) && !"REDEEMED".equals(unit.getCertStatus())) {
            throw BizException.conflict("Certificate must be IN_STORE or REDEEMED before handover");
        }
        unit.setCertStatus("HANDED_OVER");
        vehicleMapper.updateById(unit);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("tenantId", current.tenantId());
        payload.put("storeId", current.currentStoreId());
        payload.put("vehicleUnitId", vehicleId);
        payload.put("vin", unit.getVin());
        eventPublisher.publishEvent(new CertificateHandedOverEvent(
                current.tenantId(), current.currentStoreId(), vehicleId, unit.getVin()));
        try {
            outboxWriter.append(current.tenantId(), current.currentStoreId(),
                    "VehicleCertificateHandedOverEvent",
                    "VEHICLE_CERT_HANDED_OVER:" + vehicleId + ":" + System.nanoTime(),
                    objectMapper.writeValueAsString(payload));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize VehicleCertificateHandedOverEvent", ex);
        }
        auditService.record("WRITE", "VEHICLE_CERT_HANDED_OVER", "VEHICLE_UNIT", vehicleId,
                null, unit.getVin(), "Certificate handed over to customer", "SUCCESS");
        return unit;
    }
}
