package com.ld.cardealer.master.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.master.domain.Brand;
import com.ld.cardealer.master.domain.VehicleSku;
import com.ld.cardealer.master.domain.VehicleSpu;
import com.ld.cardealer.master.infrastructure.BrandMapper;
import com.ld.cardealer.master.infrastructure.VehicleSkuMapper;
import com.ld.cardealer.master.infrastructure.VehicleSpuMapper;
import org.springframework.stereotype.Service;

@Service
public class VehicleCatalogFacade {

    public record VehicleSkuSnapshot(long vehicleSkuId, String brandName, String skuName) {
    }

    private final VehicleSkuMapper vehicleSkuMapper;
    private final VehicleSpuMapper vehicleSpuMapper;
    private final BrandMapper brandMapper;

    public VehicleCatalogFacade(VehicleSkuMapper vehicleSkuMapper, VehicleSpuMapper vehicleSpuMapper,
                                BrandMapper brandMapper) {
        this.vehicleSkuMapper = vehicleSkuMapper;
        this.vehicleSpuMapper = vehicleSpuMapper;
        this.brandMapper = brandMapper;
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
        return new VehicleSkuSnapshot(sku.getId(), brand.getBrandName(), sku.getSkuName());
    }
}
