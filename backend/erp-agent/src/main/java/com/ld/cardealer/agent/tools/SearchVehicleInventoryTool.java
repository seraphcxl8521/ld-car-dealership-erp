package com.ld.cardealer.agent.tools;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiTool;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.core.tool.PaginationGuard;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.master.domain.VehicleSku;
import com.ld.cardealer.master.domain.VehicleSpu;
import com.ld.cardealer.master.infrastructure.VehicleSkuMapper;
import com.ld.cardealer.master.infrastructure.VehicleSpuMapper;
import com.ld.cardealer.vehicle.domain.VehicleUnit;
import com.ld.cardealer.vehicle.infrastructure.VehicleMapper;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class SearchVehicleInventoryTool implements AiTool {

    private static final String INPUT_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "storeId": {
                  "type": "integer",
                  "description": "可选门店 ID，必须在 Agent 授权门店子集内"
                },
                "brandId": {
                  "type": "integer",
                  "description": "可选品牌 ID"
                },
                "keyword": {
                  "type": "string",
                  "description": "可选 VIN 关键词"
                },
                "status": {
                  "type": "string",
                  "description": "可选车辆状态，如 IN_STOCK、SALES_LOCKED"
                },
                "minAgeDays": {
                  "type": "integer",
                  "minimum": 0,
                  "description": "最小库龄天数"
                },
                "page": {
                  "type": "integer",
                  "minimum": 1,
                  "default": 1,
                  "description": "页码，默认 1"
                },
                "size": {
                  "type": "integer",
                  "minimum": 1,
                  "maximum": 50,
                  "default": 20,
                  "description": "每页条数，默认 20，最大 50"
                }
              }
            }
            """;

    private final VehicleMapper vehicleMapper;
    private final VehicleSkuMapper vehicleSkuMapper;
    private final VehicleSpuMapper vehicleSpuMapper;
    private final PiiSanitizer sanitizer;

    public SearchVehicleInventoryTool(VehicleMapper vehicleMapper, VehicleSkuMapper vehicleSkuMapper,
                                      VehicleSpuMapper vehicleSpuMapper, PiiSanitizer sanitizer) {
        this.vehicleMapper = vehicleMapper;
        this.vehicleSkuMapper = vehicleSkuMapper;
        this.vehicleSpuMapper = vehicleSpuMapper;
        this.sanitizer = sanitizer;
    }

    @Override
    public String name() {
        return "search_vehicle_inventory";
    }

    @Override
    public String title() {
        return "检索整车库存摘要";
    }

    @Override
    public String description() {
        return "按门店、品牌、关键词、状态与库龄分页检索在库整车脱敏摘要，无底价权限自动裁剪采购价";
    }

    @Override
    public AiToolRiskLevel riskLevel() {
        return AiToolRiskLevel.L1_READ;
    }

    @Override
    public String inputSchemaJson() {
        return INPUT_SCHEMA;
    }

    @Override
    public List<String> requiredAuthorities() {
        return List.of();
    }

    @Override
    public ToolExecutionResult execute(AiToolContext context, Map<String, Object> arguments) {
        TenantContext.CurrentUser current = AgentToolSupport.currentUser(context);
        PaginationGuard.Page page = PaginationGuard.resolve(arguments);
        List<Long> allowedStores = AgentToolSupport.allowedStoreIds(context);
        Long storeId = optionalLong(arguments, "storeId");
        if (storeId != null) {
            AgentToolSupport.requireStore(context, storeId);
        }
        Long brandId = optionalLong(arguments, "brandId");
        String keyword = optionalString(arguments, "keyword");
        String status = optionalString(arguments, "status");
        Integer minAgeDays = optionalInt(arguments, "minAgeDays");
        if (minAgeDays != null && minAgeDays < 0) {
            throw BizException.badRequest("minAgeDays must not be negative");
        }
        List<Long> brandSkuIds = brandId == null ? null : skuIdsForBrand(current.tenantId(), brandId);
        if (brandSkuIds != null && brandSkuIds.isEmpty()) {
            return ToolExecutionResult.ok(emptyPage(page, arguments));
        }
        LambdaQueryWrapper<VehicleUnit> query = new LambdaQueryWrapper<>();
        query.eq(VehicleUnit::getTenantId, current.tenantId());
        if (storeId != null) {
            query.eq(VehicleUnit::getStoreId, storeId);
        } else if (!allowedStores.isEmpty()) {
            query.in(VehicleUnit::getStoreId, allowedStores);
        } else if (!current.permittedStoreIds().isEmpty()) {
            query.in(VehicleUnit::getStoreId, current.permittedStoreIds());
        } else {
            query.eq(VehicleUnit::getStoreId, current.currentStoreId());
        }
        query.ne(VehicleUnit::getStatus, "DELIVERED");
        if (status != null) {
            query.eq(VehicleUnit::getStatus, status);
        }
        if (keyword != null) {
            query.like(VehicleUnit::getVin, keyword);
        }
        if (minAgeDays != null) {
            query.le(VehicleUnit::getInboundAt,
                    LocalDate.now().minusDays(minAgeDays).atTime(LocalTime.MAX));
        }
        if (brandSkuIds != null) {
            query.in(VehicleUnit::getVehicleSkuId, brandSkuIds);
        }
        Long total = vehicleMapper.selectCount(query);
        long totalCount = total == null ? 0L : total;
        query.orderByAsc(VehicleUnit::getId);
        query.last("LIMIT " + page.size() + " OFFSET " + page.offset());
        List<VehicleUnit> units = vehicleMapper.selectList(query);
        boolean costVisible = current.canViewVehicleCost();
        List<Map<String, Object>> items = new ArrayList<>();
        if (units != null) {
            for (VehicleUnit unit : units) {
                items.add(vehicleSummary(unit, costVisible));
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("page", page.page());
        data.put("size", page.size());
        data.put("total", totalCount);
        data.put("items", items);
        return ToolExecutionResult.ok(sanitizer.sanitizeMap(data));
    }

    private List<Long> skuIdsForBrand(long tenantId, long brandId) {
        List<VehicleSpu> spus = vehicleSpuMapper.selectList(new LambdaQueryWrapper<VehicleSpu>()
                .eq(VehicleSpu::getTenantId, tenantId)
                .eq(VehicleSpu::getBrandId, brandId));
        if (spus == null || spus.isEmpty()) {
            return List.of();
        }
        List<Long> spuIds = spus.stream().map(VehicleSpu::getId).toList();
        List<VehicleSku> skus = vehicleSkuMapper.selectList(new LambdaQueryWrapper<VehicleSku>()
                .eq(VehicleSku::getTenantId, tenantId)
                .in(VehicleSku::getSpuId, spuIds));
        if (skus == null || skus.isEmpty()) {
            return List.of();
        }
        return skus.stream().map(VehicleSku::getId).toList();
    }

    private Map<String, Object> emptyPage(PaginationGuard.Page page, Map<String, Object> arguments) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("page", page.page());
        data.put("size", page.size());
        data.put("total", 0L);
        data.put("items", List.of());
        return sanitizer.sanitizeMap(data);
    }

    private Map<String, Object> vehicleSummary(VehicleUnit unit, boolean costVisible) {
        LocalDateTime inboundAt = unit.getInboundAt();
        long ageDays = inboundAt == null ? 0L : Math.max(0L,
                ChronoUnit.DAYS.between(inboundAt.toLocalDate(), LocalDate.now()));
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", unit.getId());
        row.put("storeId", unit.getStoreId());
        row.put("vin", unit.getVin());
        row.put("vehicleSkuId", unit.getVehicleSkuId());
        row.put("status", unit.getStatus());
        row.put("damageStatus", unit.getDamageStatus());
        row.put("pdiStatus", unit.getPdiStatus());
        row.put("certStatus", unit.getCertStatus());
        row.put("lockedBizType", unit.getLockedBizType());
        row.put("lockedBizId", unit.getLockedBizId());
        row.put("lockExpireAt", unit.getLockExpireAt());
        row.put("inboundAt", inboundAt);
        row.put("ageDays", ageDays);
        row.put("ageWarning", ageDays > 90 ? "DANGER" : ageDays > 60 ? "WARNING" : "NORMAL");
        if (costVisible) {
            row.put("purchasePriceCents", unit.getPurchasePriceCents());
        }
        return row;
    }

    private String optionalString(Map<String, Object> arguments, String key) {
        Object raw = arguments == null ? null : arguments.get(key);
        if (raw == null) {
            return null;
        }
        String text = String.valueOf(raw).trim();
        return text.isEmpty() ? null : text;
    }

    private Long optionalLong(Map<String, Object> arguments, String key) {
        Object raw = arguments == null ? null : arguments.get(key);
        if (raw == null || (raw instanceof String text && text.isBlank())) {
            return null;
        }
        if (raw instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(raw).trim());
        } catch (NumberFormatException ex) {
            throw BizException.badRequest(key + " must be numeric");
        }
    }

    private Integer optionalInt(Map<String, Object> arguments, String key) {
        Object raw = arguments == null ? null : arguments.get(key);
        if (raw == null || (raw instanceof String text && text.isBlank())) {
            return null;
        }
        if (raw instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(raw).trim());
        } catch (NumberFormatException ex) {
            throw BizException.badRequest(key + " must be numeric");
        }
    }
}
