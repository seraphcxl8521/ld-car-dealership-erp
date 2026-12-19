package com.ld.cardealer.vehicle.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.vehicle.domain.VehicleUnit;
import com.ld.cardealer.vehicle.infrastructure.VehicleMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
public class VehicleService {

    private final VehicleMapper vehicleMapper;
    private final AuditService auditService;
    private final JdbcTemplate jdbcTemplate;

    public VehicleService(VehicleMapper vehicleMapper, AuditService auditService,
                          JdbcTemplate jdbcTemplate) {
        this.vehicleMapper = vehicleMapper;
        this.auditService = auditService;
        this.jdbcTemplate = jdbcTemplate;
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

    public VehicleUnit redeemCertificate(long vehicleId) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "STORE_FINANCE", "SALES_CONSULTANT")) {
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
        if (!current.hasAnyRole("GROUP_ADMIN", "STORE_FINANCE", "SALES_CONSULTANT")) {
            throw BizException.forbidden("Current role cannot update certificate");
        }
        VehicleUnit unit = vehicleMapper.selectById(vehicleId);
        if (unit == null || !unit.getStoreId().equals(current.currentStoreId())) {
            throw BizException.notFound("Vehicle is not in the current store");
        }
        if (!"REDEEMED".equals(unit.getCertStatus())) {
            throw BizException.conflict("Certificate must be redeemed before handover");
        }
        unit.setCertStatus("HANDED_OVER");
        vehicleMapper.updateById(unit);
        jdbcTemplate.update("""
                UPDATE sal_delivery_record SET certificate_handed_over = TRUE
                WHERE tenant_id = ? AND vehicle_unit_id = ?
                """, current.tenantId(), vehicleId);
        auditService.record("WRITE", "VEHICLE_CERT_HANDED_OVER", "VEHICLE_UNIT", vehicleId,
                null, unit.getVin(), "Certificate handed over to customer", "SUCCESS");
        return unit;
    }
}
