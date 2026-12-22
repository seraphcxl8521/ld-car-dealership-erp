package com.ld.cardealer.master.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.port.AftersalesCatalogReferenceQuery;
import com.ld.cardealer.infra.port.IamApprovalReferenceQuery;
import com.ld.cardealer.infra.port.SalesCatalogReferenceQuery;
import com.ld.cardealer.infra.port.VehicleCatalogReferenceQuery;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.master.domain.StoreBrand;
import com.ld.cardealer.master.domain.StoreSkuPrice;
import com.ld.cardealer.master.domain.VehicleSku;
import com.ld.cardealer.master.infrastructure.MasterCatalogQueryMapper;
import com.ld.cardealer.master.infrastructure.StoreBrandMapper;
import com.ld.cardealer.master.infrastructure.StoreSkuPriceMapper;
import com.ld.cardealer.master.infrastructure.VehicleSkuMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class MasterCatalogService {

    public record SkuStatusRequest(String status) {
    }

    public record StorePriceRequest(long storeId, String skuType, long skuId,
                                    long storeRetailPriceCents, String status) {
    }

    private final VehicleSkuMapper vehicleSkuMapper;
    private final StoreBrandMapper storeBrandMapper;
    private final StoreSkuPriceMapper storeSkuPriceMapper;
    private final MasterCatalogQueryMapper catalogQueryMapper;
    private final VehicleCatalogReferenceQuery vehicleCatalogQuery;
    private final SalesCatalogReferenceQuery salesCatalogQuery;
    private final AftersalesCatalogReferenceQuery aftersalesCatalogQuery;
    private final IamApprovalReferenceQuery iamReferenceQuery;
    private final AuditService auditService;

    public MasterCatalogService(VehicleSkuMapper vehicleSkuMapper,
                                StoreBrandMapper storeBrandMapper,
                                StoreSkuPriceMapper storeSkuPriceMapper,
                                MasterCatalogQueryMapper catalogQueryMapper,
                                VehicleCatalogReferenceQuery vehicleCatalogQuery,
                                SalesCatalogReferenceQuery salesCatalogQuery,
                                AftersalesCatalogReferenceQuery aftersalesCatalogQuery,
                                IamApprovalReferenceQuery iamReferenceQuery,
                                AuditService auditService) {
        this.vehicleSkuMapper = vehicleSkuMapper;
        this.storeBrandMapper = storeBrandMapper;
        this.storeSkuPriceMapper = storeSkuPriceMapper;
        this.catalogQueryMapper = catalogQueryMapper;
        this.vehicleCatalogQuery = vehicleCatalogQuery;
        this.salesCatalogQuery = salesCatalogQuery;
        this.aftersalesCatalogQuery = aftersalesCatalogQuery;
        this.iamReferenceQuery = iamReferenceQuery;
        this.auditService = auditService;
    }

    public Map<String, Object> catalog() {
        TenantContext.CurrentUser current = TenantContext.require();
        List<VehicleSku> vehicleSkus = vehicleSkuMapper.selectList(new LambdaQueryWrapper<VehicleSku>()
                .eq(VehicleSku::getTenantId, current.tenantId())
                .orderByAsc(VehicleSku::getId));
        List<Map<String, Object>> partSkus = catalogQueryMapper.listPartSkus(current.tenantId());
        List<Map<String, Object>> prices = catalogQueryMapper.listStorePrices(current.tenantId());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("vehicleSkus", vehicleSkus);
        result.put("partSkus", partSkus);
        result.put("storePrices", prices);
        return result;
    }

    @Transactional
    public VehicleSku updateVehicleSkuStatus(long skuId, String rawStatus) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireAdmin(current);
        VehicleSku sku = vehicleSkuMapper.selectById(skuId);
        if (sku == null || !sku.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Vehicle SKU not found");
        }
        String status = normalizeStatus(rawStatus);
        if ("INACTIVE".equals(status)) {
            long inStock = vehicleCatalogQuery.countActiveVehiclesBySku(current.tenantId(), skuId);
            long openOrders = salesCatalogQuery.countOpenOrdersByVehicleSku(current.tenantId(), skuId);
            if (inStock > 0 || openOrders > 0) {
                throw BizException.conflict(
                        "Cannot deactivate vehicle SKU with in-stock vehicles or open sales orders");
            }
        }
        sku.setStatus(status);
        vehicleSkuMapper.updateById(sku);
        auditService.record("WRITE", "VEHICLE_SKU_STATUS_UPDATED", "VEHICLE_SKU", skuId,
                sku.getSkuCode(), null, "Vehicle SKU status set to " + status, "SUCCESS");
        return sku;
    }

    @Transactional
    public Map<String, Object> updatePartSkuStatus(long skuId, String rawStatus) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireAdmin(current);
        Map<String, Object> row = catalogQueryMapper.findPartSku(current.tenantId(), skuId);
        if (row == null) {
            throw BizException.notFound("Part SKU not found");
        }
        String status = normalizeStatus(rawStatus);
        if ("INACTIVE".equals(status)) {
            long inStock = aftersalesCatalogQuery.countActivePartStock(current.tenantId(), skuId);
            long openOrders = aftersalesCatalogQuery.countOpenWorkOrdersByPartSku(current.tenantId(), skuId);
            if (inStock > 0 || openOrders > 0) {
                throw BizException.conflict(
                        "Cannot deactivate part SKU with stock or open work orders");
            }
        }
        catalogQueryMapper.updatePartSkuStatus(current.tenantId(), skuId, status);
        auditService.record("WRITE", "PART_SKU_STATUS_UPDATED", "PART_SKU", skuId,
                String.valueOf(row.get("sku_code")), null,
                "Part SKU status set to " + status, "SUCCESS");
        return Map.of("id", skuId, "status", status);
    }

    @Transactional
    public List<StoreSkuPrice> listStorePrices(Long storeId) {
        TenantContext.CurrentUser current = TenantContext.require();
        LambdaQueryWrapper<StoreSkuPrice> query = new LambdaQueryWrapper<StoreSkuPrice>()
                .eq(StoreSkuPrice::getTenantId, current.tenantId())
                .orderByAsc(StoreSkuPrice::getStoreId, StoreSkuPrice::getSkuType, StoreSkuPrice::getSkuId);
        if (storeId != null) {
            query.eq(StoreSkuPrice::getStoreId, storeId);
        }
        return storeSkuPriceMapper.selectList(query);
    }

    @Transactional
    public StoreSkuPrice saveStorePrice(StorePriceRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "STORE_GM", "REGION_MANAGER")) {
            throw BizException.forbidden("Current role cannot configure store prices");
        }
        if (request == null || request.storeId() <= 0 || request.skuId() <= 0) {
            throw BizException.badRequest("storeId and skuId are required");
        }
        if (!current.hasAllTenantScope() && request.storeId() != current.currentStoreId()) {
            throw BizException.forbidden("Store is outside the current user's data scope");
        }
        if (!iamReferenceQuery.storeExists(current.tenantId(), request.storeId())) {
            throw BizException.notFound("Store not found");
        }
        String skuType = request.skuType() == null ? "" : request.skuType().trim().toUpperCase();
        if (!List.of("VEHICLE_SKU", "PART_SKU", "BUNDLE").contains(skuType)) {
            throw BizException.badRequest("skuType must be VEHICLE_SKU, PART_SKU or BUNDLE");
        }
        long min;
        long max;
        String skuCode;
        long brandId;
        if ("VEHICLE_SKU".equals(skuType)) {
            VehicleSku sku = vehicleSkuMapper.selectById(request.skuId());
            if (sku == null || !sku.getTenantId().equals(current.tenantId())) {
                throw BizException.notFound("Vehicle SKU not found");
            }
            min = sku.getMinRetailPriceCents();
            max = sku.getMaxRetailPriceCents();
            skuCode = sku.getSkuCode();
            brandId = resolveVehicleBrand(current.tenantId(), sku);
        } else if ("PART_SKU".equals(skuType)) {
            Map<String, Object> row = catalogQueryMapper.findPartSkuWithBrand(
                    current.tenantId(), request.skuId());
            if (row == null) {
                throw BizException.notFound("Part SKU not found");
            }
            min = ((Number) row.get("min_retail_price_cents")).longValue();
            max = ((Number) row.get("max_retail_price_cents")).longValue();
            skuCode = String.valueOf(row.get("sku_code"));
            brandId = ((Number) row.get("brand_id")).longValue();
        } else {
            throw BizException.badRequest("BUNDLE catalog is not available in this phase");
        }
        Long storeBrand = storeBrandMapper.selectCount(new LambdaQueryWrapper<StoreBrand>()
                .eq(StoreBrand::getTenantId, current.tenantId())
                .eq(StoreBrand::getStoreId, request.storeId())
                .eq(StoreBrand::getBrandId, brandId)
                .eq(StoreBrand::getStatus, "ACTIVE"));
        if (storeBrand == null || storeBrand == 0) {
            throw BizException.forbidden("Store is not authorized for this SKU brand");
        }
        if (request.storeRetailPriceCents() < min || request.storeRetailPriceCents() > max) {
            throw BizException.badRequest("storeRetailPriceCents must be between " + min + " and " + max);
        }
        String status = request.status() == null ? "ACTIVE" : request.status().trim().toUpperCase();
        if (!List.of("ACTIVE", "INACTIVE").contains(status)) {
            throw BizException.badRequest("status must be ACTIVE or INACTIVE");
        }
        StoreSkuPrice existing = storeSkuPriceMapper.selectOne(new LambdaQueryWrapper<StoreSkuPrice>()
                .eq(StoreSkuPrice::getTenantId, current.tenantId())
                .eq(StoreSkuPrice::getStoreId, request.storeId())
                .eq(StoreSkuPrice::getSkuType, skuType)
                .eq(StoreSkuPrice::getSkuId, request.skuId()));
        LocalDateTime now = LocalDateTime.now();
        boolean isNew = existing == null;
        if (isNew) {
            existing = new StoreSkuPrice();
            existing.setId(IdWorker.getId());
            existing.setTenantId(current.tenantId());
            existing.setStoreId(request.storeId());
            existing.setSkuType(skuType);
            existing.setSkuId(request.skuId());
            existing.setCreatedAt(now);
        }
        existing.setStoreRetailPriceCents(request.storeRetailPriceCents());
        existing.setStatus(status);
        existing.setUpdatedBy(current.userId());
        existing.setUpdatedAt(now);
        if (isNew) {
            storeSkuPriceMapper.insert(existing);
        } else {
            storeSkuPriceMapper.updateById(existing);
        }
        auditService.record("WRITE", "STORE_SKU_PRICE_UPDATED", "STORE_SKU_PRICE", existing.getId(),
                skuCode, null, "Store retail price set to " + request.storeRetailPriceCents()
                        + " cents for store " + request.storeId(), "SUCCESS");
        return existing;
    }

    @Transactional
    public void deleteStorePrice(long priceId) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "STORE_GM", "REGION_MANAGER")) {
            throw BizException.forbidden("Current role cannot configure store prices");
        }
        StoreSkuPrice existing = storeSkuPriceMapper.selectById(priceId);
        if (existing == null || !existing.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Store price not found");
        }
        if (!current.hasAllTenantScope() && existing.getStoreId() != current.currentStoreId()) {
            throw BizException.forbidden("Store is outside the current user's data scope");
        }
        storeSkuPriceMapper.deleteById(priceId);
        auditService.record("WRITE", "STORE_SKU_PRICE_DELETED", "STORE_SKU_PRICE", priceId,
                null, null, "Store price deleted", "SUCCESS");
    }

    private long resolveVehicleBrand(long tenantId, VehicleSku sku) {
        Long brandId = catalogQueryMapper.findVehicleBrandId(tenantId, sku.getSpuId());
        if (brandId == null) {
            throw BizException.conflict("Vehicle SKU is not linked to a brand");
        }
        return brandId;
    }

    private String normalizeStatus(String raw) {
        String status = raw == null ? "" : raw.trim().toUpperCase();
        if (!List.of("ACTIVE", "STOP_PURCHASE", "INACTIVE").contains(status)) {
            throw BizException.badRequest("status must be ACTIVE, STOP_PURCHASE or INACTIVE");
        }
        return status;
    }

    private void requireAdmin(TenantContext.CurrentUser current) {
        if (!current.hasRole("GROUP_ADMIN")) {
            throw BizException.forbidden("Current role cannot manage catalog");
        }
    }
}
