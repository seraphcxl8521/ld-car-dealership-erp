package com.ld.cardealer.master.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.master.domain.StoreBrand;
import com.ld.cardealer.master.domain.StoreSkuPrice;
import com.ld.cardealer.master.domain.VehicleSku;
import com.ld.cardealer.master.infrastructure.StoreBrandMapper;
import com.ld.cardealer.master.infrastructure.StoreSkuPriceMapper;
import com.ld.cardealer.master.infrastructure.VehicleSkuMapper;
import org.springframework.jdbc.core.JdbcTemplate;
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
    private final JdbcTemplate jdbcTemplate;
    private final AuditService auditService;

    public MasterCatalogService(VehicleSkuMapper vehicleSkuMapper,
                                StoreBrandMapper storeBrandMapper,
                                StoreSkuPriceMapper storeSkuPriceMapper,
                                JdbcTemplate jdbcTemplate, AuditService auditService) {
        this.vehicleSkuMapper = vehicleSkuMapper;
        this.storeBrandMapper = storeBrandMapper;
        this.storeSkuPriceMapper = storeSkuPriceMapper;
        this.jdbcTemplate = jdbcTemplate;
        this.auditService = auditService;
    }

    public Map<String, Object> catalog() {
        TenantContext.CurrentUser current = TenantContext.require();
        List<VehicleSku> vehicleSkus = vehicleSkuMapper.selectList(new LambdaQueryWrapper<VehicleSku>()
                .eq(VehicleSku::getTenantId, current.tenantId())
                .orderByAsc(VehicleSku::getId));
        List<Map<String, Object>> partSkus = jdbcTemplate.queryForList("""
                SELECT id, sku_code, sku_name, retail_price_cents, min_retail_price_cents,
                       max_retail_price_cents, ref_cost_cents, approval_status, status
                FROM mst_part_sku WHERE tenant_id = ? ORDER BY id
                """, current.tenantId());
        List<Map<String, Object>> prices = jdbcTemplate.queryForList("""
                SELECT id, store_id, sku_type, sku_id, store_retail_price_cents, status,
                       updated_by, created_at, updated_at
                FROM mst_store_sku_price WHERE tenant_id = ? ORDER BY store_id, sku_type, sku_id
                """, current.tenantId());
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
            Long inStock = jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM veh_vehicle_unit
                    WHERE tenant_id = ? AND vehicle_sku_id = ?
                      AND status NOT IN ('DELIVERED', 'CANCELLED')
                    """, Long.class, current.tenantId(), skuId);
            Long openOrders = jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM sal_order
                    WHERE tenant_id = ? AND vehicle_sku_id = ?
                      AND status NOT IN ('DELIVERED', 'CANCELLED')
                    """, Long.class, current.tenantId(), skuId);
            if ((inStock != null && inStock > 0) || (openOrders != null && openOrders > 0)) {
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
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT id, sku_code, status FROM mst_part_sku WHERE tenant_id = ? AND id = ?
                """, current.tenantId(), skuId);
        if (rows.isEmpty()) {
            throw BizException.notFound("Part SKU not found");
        }
        String status = normalizeStatus(rawStatus);
        if ("INACTIVE".equals(status)) {
            Long inStock = jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM aft_part_stock
                    WHERE tenant_id = ? AND part_sku_id = ? AND on_hand_qty > 0
                    """, Long.class, current.tenantId(), skuId);
            Long openOrders = jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM aft_work_order_part p
                    JOIN aft_work_order w ON w.id = p.wo_id AND w.tenant_id = p.tenant_id
                    WHERE p.tenant_id = ? AND p.part_sku_id = ?
                      AND w.status NOT IN ('CLOSED', 'CANCELLED')
                    """, Long.class, current.tenantId(), skuId);
            if ((inStock != null && inStock > 0) || (openOrders != null && openOrders > 0)) {
                throw BizException.conflict(
                        "Cannot deactivate part SKU with stock or open work orders");
            }
        }
        jdbcTemplate.update("""
                UPDATE mst_part_sku SET status = ? WHERE tenant_id = ? AND id = ?
                """, status, current.tenantId(), skuId);
        auditService.record("WRITE", "PART_SKU_STATUS_UPDATED", "PART_SKU", skuId,
                String.valueOf(rows.getFirst().get("sku_code")), null,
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
        Long storeExists = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_store WHERE tenant_id = ? AND id = ?
                """, Long.class, current.tenantId(), request.storeId());
        if (storeExists == null || storeExists == 0) {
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
            List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                    SELECT k.sku_code, k.min_retail_price_cents, k.max_retail_price_cents, s.brand_id
                    FROM mst_part_sku k
                    JOIN mst_part_spu s ON s.id = k.spu_id AND s.tenant_id = k.tenant_id
                    WHERE k.tenant_id = ? AND k.id = ?
                    """, current.tenantId(), request.skuId());
            if (rows.isEmpty()) {
                throw BizException.notFound("Part SKU not found");
            }
            Map<String, Object> row = rows.getFirst();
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
        Long brandId = jdbcTemplate.queryForObject("""
                SELECT b.id FROM mst_vehicle_spu s
                JOIN mst_brand b ON b.id = s.brand_id AND b.tenant_id = s.tenant_id
                WHERE s.tenant_id = ? AND s.id = ?
                """, Long.class, tenantId, sku.getSpuId());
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
