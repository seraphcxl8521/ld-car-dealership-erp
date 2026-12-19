package com.ld.cardealer.master.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.master.domain.Brand;
import com.ld.cardealer.master.domain.StoreBrand;
import com.ld.cardealer.master.domain.VehicleSku;
import com.ld.cardealer.master.domain.VehicleSpu;
import com.ld.cardealer.master.infrastructure.BrandMapper;
import com.ld.cardealer.master.infrastructure.StoreBrandMapper;
import com.ld.cardealer.master.infrastructure.VehicleSkuMapper;
import com.ld.cardealer.master.infrastructure.VehicleSpuMapper;
import org.springframework.stereotype.Service;

@Service
public class VehicleCatalogFacade {

    public record VehicleSkuSnapshot(long vehicleSkuId, long brandId, String brandName, String skuName) {
    }

    private final VehicleSkuMapper vehicleSkuMapper;
    private final VehicleSpuMapper vehicleSpuMapper;
    private final BrandMapper brandMapper;
    private final StoreBrandMapper storeBrandMapper;

    public VehicleCatalogFacade(VehicleSkuMapper vehicleSkuMapper, VehicleSpuMapper vehicleSpuMapper,
                                BrandMapper brandMapper, StoreBrandMapper storeBrandMapper) {
        this.vehicleSkuMapper = vehicleSkuMapper;
        this.vehicleSpuMapper = vehicleSpuMapper;
        this.brandMapper = brandMapper;
        this.storeBrandMapper = storeBrandMapper;
    }

    public VehicleSkuSnapshot requireSku(long tenantId, long vehicleSkuId) {
        VehicleSku sku = vehicleSkuMapper.selectOne(new LambdaQueryWrapper<VehicleSku>()
                .eq(VehicleSku::getId, vehicleSkuId)
                .eq(VehicleSku::getTenantId, tenantId));
        if (sku == null) {
            throw BizException.notFound("Vehicle SKU not found");
        }
        VehicleSpu spu = vehicleSpuMapper.selectOne(new LambdaQueryWrapper<VehicleSpu>()
                .eq(VehicleSpu::getId, sku.getSpuId())
                .eq(VehicleSpu::getTenantId, tenantId));
        if (spu == null) {
            throw BizException.conflict("Vehicle SKU is not linked to a vehicle SPU");
        }
        Brand brand = brandMapper.selectOne(new LambdaQueryWrapper<Brand>()
                .eq(Brand::getId, spu.getBrandId())
                .eq(Brand::getTenantId, tenantId));
        if (brand == null) {
            throw BizException.conflict("Vehicle SPU is not linked to a brand");
        }
        if (!"ACTIVE".equals(sku.getStatus()) || !"APPROVED".equals(sku.getApprovalStatus())) {
            throw BizException.conflict("Vehicle SKU is not active and approved");
        }
        if (!"ACTIVE".equals(spu.getStatus()) || !"ACTIVE".equals(brand.getStatus())) {
            throw BizException.conflict("Vehicle SPU or brand is not active");
        }
        return new VehicleSkuSnapshot(sku.getId(), brand.getId(), brand.getBrandName(), sku.getSkuName());
    }

    public VehicleSkuSnapshot requireAuthorizedSku(long tenantId, long storeId, long vehicleSkuId) {
        VehicleSkuSnapshot snapshot = requireSku(tenantId, vehicleSkuId);
        Long authorized = storeBrandMapper.selectCount(new LambdaQueryWrapper<StoreBrand>()
                .eq(StoreBrand::getTenantId, tenantId)
                .eq(StoreBrand::getStoreId, storeId)
                .eq(StoreBrand::getBrandId, snapshot.brandId())
                .eq(StoreBrand::getStatus, "ACTIVE"));
        if (authorized == null || authorized == 0) {
            throw BizException.forbidden("Store is not authorized for brand " + snapshot.brandName());
        }
        return snapshot;
    }
}
