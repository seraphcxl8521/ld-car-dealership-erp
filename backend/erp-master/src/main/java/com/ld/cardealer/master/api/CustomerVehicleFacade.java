package com.ld.cardealer.master.api;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.master.domain.CustomerVehicle;
import com.ld.cardealer.master.infrastructure.CustomerMapper;
import com.ld.cardealer.master.infrastructure.CustomerVehicleMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class CustomerVehicleFacade {

    private final CustomerVehicleMapper customerVehicleMapper;
    private final CustomerMapper customerMapper;

    public CustomerVehicleFacade(CustomerVehicleMapper customerVehicleMapper,
                                 CustomerMapper customerMapper) {
        this.customerVehicleMapper = customerVehicleMapper;
        this.customerMapper = customerMapper;
    }

    public CustomerVehicle createSelfSold(long customerVehicleId, long tenantId, long storeId,
                                          String vin, long customerId, long vehicleSkuId,
                                          String brandName, String modelName, long orderId,
                                          LocalDateTime deliveredAt) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (current.tenantId() != tenantId) {
            throw BizException.forbidden("Cannot create customer vehicle for another tenant");
        }
        if (vin == null || vin.isBlank() || customerId <= 0 || vehicleSkuId <= 0
                || brandName == null || brandName.isBlank() || modelName == null || modelName.isBlank()) {
            throw BizException.badRequest("Customer vehicle archive data is incomplete");
        }
        if (customerMapper.selectById(customerId) == null) {
            throw BizException.notFound("Customer not found");
        }
        CustomerVehicle vehicle = new CustomerVehicle();
        vehicle.setId(customerVehicleId);
        vehicle.setTenantId(tenantId);
        vehicle.setVin(vin);
        vehicle.setCustomerId(customerId);
        vehicle.setVehicleSkuId(vehicleSkuId);
        vehicle.setBrandName(brandName);
        vehicle.setModelName(modelName);
        vehicle.setSourceType("SELF_SOLD");
        vehicle.setSoldStoreId(storeId);
        vehicle.setSoldOrderId(orderId);
        vehicle.setDeliveredAt(deliveredAt);
        vehicle.setCreatedAt(deliveredAt);
        customerVehicleMapper.insert(vehicle);
        return vehicle;
    }

    public long createExternal(long customerId, String vin, String plateNo) {
        TenantContext.CurrentUser current = TenantContext.require();
        CustomerVehicle vehicle = new CustomerVehicle();
        vehicle.setId(IdWorker.getId());
        vehicle.setTenantId(current.tenantId());
        vehicle.setVin(vin);
        vehicle.setCustomerId(customerId);
        vehicle.setSourceType("EXTERNAL");
        vehicle.setSoldStoreId(0L);
        vehicle.setCreatedAt(LocalDateTime.now());
        customerVehicleMapper.insert(vehicle);
        return vehicle.getId();
    }

    public CustomerVehicle requireById(long customerVehicleId) {
        TenantContext.CurrentUser current = TenantContext.require();
        CustomerVehicle vehicle = customerVehicleMapper.selectById(customerVehicleId);
        if (vehicle == null || !vehicle.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Customer vehicle not found");
        }
        return vehicle;
    }

    public List<CustomerVehicle> listAll(long tenantId) {
        return customerVehicleMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<CustomerVehicle>()
                        .eq(CustomerVehicle::getTenantId, tenantId));
    }

    public CustomerVehicle findByVin(long tenantId, String vin) {
        return customerVehicleMapper.selectOne(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<CustomerVehicle>()
                        .eq(CustomerVehicle::getTenantId, tenantId)
                        .eq(CustomerVehicle::getVin, vin));
    }

    public void updateServiceInfo(long customerVehicleId, long storeId, LocalDateTime servicedAt,
                                  Integer mileageKm, BigDecimal avgDailyKm) {
        CustomerVehicle vehicle = requireById(customerVehicleId);
        vehicle.setLastServiceStoreId(storeId);
        if (servicedAt != null) {
            vehicle.setLastServiceAt(servicedAt);
        }
        if (mileageKm != null) {
            vehicle.setLastServiceMileageKm(mileageKm.longValue());
        }
        if (avgDailyKm != null) {
            vehicle.setAvgDailyKm(avgDailyKm);
        }
        customerVehicleMapper.updateById(vehicle);
    }
}
