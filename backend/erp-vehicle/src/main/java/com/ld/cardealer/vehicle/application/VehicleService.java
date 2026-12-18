package com.ld.cardealer.vehicle.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.vehicle.domain.VehicleUnit;
import com.ld.cardealer.vehicle.infrastructure.VehicleMapper;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
public class VehicleService {

    private final VehicleMapper vehicleMapper;
    private final AuditService auditService;

    public VehicleService(VehicleMapper vehicleMapper, AuditService auditService) {
        this.vehicleMapper = vehicleMapper;
        this.auditService = auditService;
    }

    public List<VehicleUnit> listCurrentStore() {
        TenantContext.CurrentUser current = TenantContext.require();
        return vehicleMapper.selectList(new LambdaQueryWrapper<VehicleUnit>()
                .eq(VehicleUnit::getStoreId, current.currentStoreId())
                .orderByAsc(VehicleUnit::getId));
    }

    public Map<String, Object> getById(long vehicleId) {
        TenantContext.CurrentUser current = TenantContext.require();
        VehicleUnit unit = vehicleMapper.selectById(vehicleId);
        if (unit == null || !unit.getStoreId().equals(current.currentStoreId())) {
            throw BizException.notFound("Vehicle is not in the current store");
        }
        return Map.of(
                "id", unit.getId(),
                "vin", unit.getVin(),
                "vehicleSkuId", unit.getVehicleSkuId(),
                "certStatus", unit.getCertStatus(),
                "status", unit.getStatus(),
                "pdiStatus", unit.getPdiStatus(),
                "damageStatus", unit.getDamageStatus());
    }

    public VehicleUnit markPdi(long vehicleId, String pdiStatus) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "SALES_CONSULTANT", "STORE_FINANCE")) {
            throw BizException.forbidden("Current role cannot update PDI");
        }
        VehicleUnit unit = vehicleMapper.selectById(vehicleId);
        if (unit == null || !unit.getStoreId().equals(current.currentStoreId())) {
            throw BizException.notFound("Vehicle is not in the current store");
        }
        if (!List.of("PASSED", "FAILED").contains(pdiStatus)) {
            throw BizException.badRequest("PDI status must be PASSED or FAILED");
        }
        unit.setPdiStatus(pdiStatus);
        vehicleMapper.updateById(unit);
        auditService.record("WRITE", "VEHICLE_PDI_" + pdiStatus, "VEHICLE_UNIT", vehicleId,
                null, unit.getVin(), "PDI marked " + pdiStatus, "SUCCESS");
        return unit;
    }
}
