package com.ld.cardealer.agent.tools;

import com.cxl.ai.copilot.core.error.AiException;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.security.PiiSanitizer;
import com.cxl.ai.copilot.core.tool.AiToolChannel;
import com.cxl.ai.copilot.core.tool.AiToolContext;
import com.cxl.ai.copilot.core.tool.AiToolRiskLevel;
import com.cxl.ai.copilot.mcp.gateway.ToolExecutionResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.finance.domain.VehicleCostItem;
import com.ld.cardealer.finance.infrastructure.VehicleCostItemMapper;
import com.ld.cardealer.infra.audit.AuditLogQueryService;
import com.ld.cardealer.infra.audit.AuditLogQueryService.AuditLogView;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.master.infrastructure.VehicleSkuMapper;
import com.ld.cardealer.master.infrastructure.VehicleSpuMapper;
import com.ld.cardealer.sales.domain.SalesOrder;
import com.ld.cardealer.sales.infrastructure.SalesDocumentQueryMapper;
import com.ld.cardealer.sales.infrastructure.SalesOrderMapper;
import com.ld.cardealer.vehicle.domain.VehicleUnit;
import com.ld.cardealer.vehicle.infrastructure.VehicleMapper;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class VehicleToolsTest {

    private final PiiSanitizer sanitizer = new PiiSanitizer(new ObjectMapper());

    @Test
    void traceRejectsStoreOutsideAuthorizedSubset() {
        VehicleMapper vehicleMapper = mock(VehicleMapper.class);
        SalesOrderMapper orderMapper = mock(SalesOrderMapper.class);
        SalesDocumentQueryMapper documentMapper = mock(SalesDocumentQueryMapper.class);
        VehicleCostItemMapper costMapper = mock(VehicleCostItemMapper.class);
        AuditLogQueryService auditService = mock(AuditLogQueryService.class);
        when(vehicleMapper.selectOne(any())).thenReturn(vehicle(1L, 1102L, "L6TESTVIN00000001"));
        TraceVehicleByVinTool tool = new TraceVehicleByVinTool(
                vehicleMapper, orderMapper, documentMapper, costMapper, auditService, sanitizer);
        AiToolContext context = context(List.of("STORE_GM"), List.of(1101L));

        assertThatThrownBy(() -> tool.execute(context, Map.of("vin", "L6TESTVIN00000001")))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("authorized Agent store subset")
                .extracting(ex -> ((BizException) ex).getCode()).isEqualTo(403);
        verifyNoInteractions(orderMapper, documentMapper, costMapper, auditService);
    }

    @Test
    void traceCropsCostFieldsAndMasksPiiForNonCostRole() {
        VehicleMapper vehicleMapper = mock(VehicleMapper.class);
        SalesOrderMapper orderMapper = mock(SalesOrderMapper.class);
        SalesDocumentQueryMapper documentMapper = mock(SalesDocumentQueryMapper.class);
        VehicleCostItemMapper costMapper = mock(VehicleCostItemMapper.class);
        AuditLogQueryService auditService = mock(AuditLogQueryService.class);
        VehicleUnit unit = vehicle(1L, 1101L, "L6TESTVIN00000002");
        when(vehicleMapper.selectOne(any())).thenReturn(unit);
        when(orderMapper.selectList(any())).thenReturn(List.of());
        when(documentMapper.listDeliveries(anyLong(), anyLong(), isNull(), any(), isNull(),
                isNull(), isNull(), isNull(), isNull(), anyInt(), anyLong(), isNull(), anyBoolean())).thenReturn(List.of());
        List<AuditLogView> auditRows = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            auditRows.add(auditRow(i, "客户手机 13812345678 交车跟进"));
        }
        when(auditService.vinTimeline("L6TESTVIN00000002")).thenReturn(auditRows);
        TraceVehicleByVinTool tool = new TraceVehicleByVinTool(
                vehicleMapper, orderMapper, documentMapper, costMapper, auditService, sanitizer);
        AiToolContext context = context(List.of("SALES_CONSULTANT"), List.of(1101L));
        assertThat(tool.name()).isEqualTo("trace_vehicle_by_vin");
        assertThat(tool.riskLevel()).isEqualTo(AiToolRiskLevel.L1_READ);

        ToolExecutionResult result = tool.execute(context, Map.of("vin", "L6TESTVIN00000002"));
        Map<String, Object> data = dataMap(result);

        assertThat(result.success()).isTrue();
        assertThat(data).doesNotContainKeys("costAndMargin");
        String body = String.valueOf(data);
        assertThat(body).doesNotContain("purchasePriceCents", "snapshotCostCents",
                "dynamicCostCents", "snapshotGrossMarginCents", "dynamicGrossMarginCents",
                "13812345678").contains("138****5678");
        List<?> trail = (List<?>) data.get("auditTrail");
        assertThat(trail).hasSize(20);
        verifyNoInteractions(costMapper);
    }

    @Test
    void traceReturnsDualCaliberMarginForCostRole() {
        VehicleMapper vehicleMapper = mock(VehicleMapper.class);
        SalesOrderMapper orderMapper = mock(SalesOrderMapper.class);
        SalesDocumentQueryMapper documentMapper = mock(SalesDocumentQueryMapper.class);
        VehicleCostItemMapper costMapper = mock(VehicleCostItemMapper.class);
        AuditLogQueryService auditService = mock(AuditLogQueryService.class);
        when(vehicleMapper.selectOne(any())).thenReturn(vehicle(1L, 1101L, "L6TESTVIN00000003"));
        SalesOrder order = new SalesOrder();
        order.setId(10L);
        order.setOrderNo("SO-1");
        order.setStatus("DELIVERED");
        order.setVin("L6TESTVIN00000003");
        order.setVehicleSalePriceCents(16_000_000L);
        order.setDeliveredAt(LocalDateTime.of(2026, 12, 10, 10, 0));
        when(orderMapper.selectList(any())).thenReturn(List.of(order));
        Map<String, Object> delivery = new LinkedHashMap<>();
        delivery.put("id", 20L);
        delivery.put("order_id", 10L);
        delivery.put("vin", "L6TESTVIN00000003");
        delivery.put("accounting_period", "2026-12");
        when(documentMapper.listDeliveries(anyLong(), anyLong(), isNull(), any(), isNull(),
                isNull(), isNull(), isNull(), isNull(), anyInt(), anyLong(), isNull(), anyBoolean())).thenReturn(List.of(delivery));
        when(costMapper.selectList(any())).thenReturn(List.of(
                costItem(14_000_000L, "ADD", "2026-11"),
                costItem(500_000L, "ADD", "2026-12"),
                costItem(100_000L, "DEDUCT", "2026-12")));
        when(auditService.vinTimeline("L6TESTVIN00000003")).thenReturn(List.of());
        TraceVehicleByVinTool tool = new TraceVehicleByVinTool(
                vehicleMapper, orderMapper, documentMapper, costMapper, auditService, sanitizer);
        AiToolContext context = context(List.of("STORE_GM"), List.of(1101L));

        ToolExecutionResult result = tool.execute(context, Map.of("vin", "L6TESTVIN00000003"));

        assertThat(result.success()).isTrue();
        @SuppressWarnings("unchecked")
        Map<String, Object> margin = (Map<String, Object>) dataMap(result).get("costAndMargin");
        assertThat(margin).containsEntry("purchasePriceCents", 14_500_000L)
                .containsEntry("revenueCents", 16_000_000L)
                .containsEntry("snapshotCostCents", 14_400_000L)
                .containsEntry("dynamicCostCents", 14_400_000L)
                .containsEntry("snapshotGrossMarginCents", 1_600_000L)
                .containsEntry("dynamicGrossMarginCents", 1_600_000L);
    }

    @Test
    void searchInventoryEnforcesPaginationCapAndStoreSubset() {
        VehicleMapper vehicleMapper = mock(VehicleMapper.class);
        SearchVehicleInventoryTool tool = new SearchVehicleInventoryTool(
                vehicleMapper, mock(VehicleSkuMapper.class), mock(VehicleSpuMapper.class), sanitizer);
        AiToolContext context = context(List.of("STORE_GM"), List.of(1101L));
        assertThat(tool.name()).isEqualTo("search_vehicle_inventory");
        assertThat(tool.riskLevel()).isEqualTo(AiToolRiskLevel.L1_READ);

        assertThatThrownBy(() -> tool.execute(context, Map.of("size", 51)))
                .isInstanceOf(AiException.class)
                .hasMessageContaining("50");
        assertThatThrownBy(() -> tool.execute(context, Map.of("storeId", 1102)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("authorized Agent store subset")
                .extracting(ex -> ((BizException) ex).getCode()).isEqualTo(403);
        verifyNoInteractions(vehicleMapper);
    }

    @Test
    void searchInventoryCropsPurchasePriceForNonCostRoleAndKeepsPagination() {
        VehicleMapper vehicleMapper = mock(VehicleMapper.class);
        VehicleUnit unit = vehicle(1L, 1101L, "L6TESTVIN00000004");
        when(vehicleMapper.selectCount(any())).thenReturn(60L);
        when(vehicleMapper.selectList(any())).thenReturn(List.of(unit));
        SearchVehicleInventoryTool tool = new SearchVehicleInventoryTool(
                vehicleMapper, mock(VehicleSkuMapper.class), mock(VehicleSpuMapper.class), sanitizer);
        AiToolContext context = context(List.of("SALES_CONSULTANT"), List.of(1101L));

        ToolExecutionResult result = tool.execute(context, Map.of("page", 2, "size", 20, "keyword", "L6TEST"));
        Map<String, Object> data = dataMap(result);

        assertThat(result.success()).isTrue();
        assertThat(data).containsEntry("page", 2)
                .containsEntry("size", 20)
                .containsEntry("total", 60L);
        List<?> items = (List<?>) data.get("items");
        assertThat(items).hasSize(1);
        @SuppressWarnings("unchecked")
        Map<String, Object> item = (Map<String, Object>) items.getFirst();
        assertThat(item).containsEntry("vin", "L6TESTVIN00000004")
                .doesNotContainKey("purchasePriceCents");
        assertThat(String.valueOf(result.data())).doesNotContain("14500000");
    }

    @Test
    void searchInventoryIncludesPurchasePriceForCostRole() {
        VehicleMapper vehicleMapper = mock(VehicleMapper.class);
        VehicleUnit unit = vehicle(1L, 1101L, "L6TESTVIN00000005");
        when(vehicleMapper.selectCount(any())).thenReturn(1L);
        when(vehicleMapper.selectList(any())).thenReturn(List.of(unit));
        SearchVehicleInventoryTool tool = new SearchVehicleInventoryTool(
                vehicleMapper, mock(VehicleSkuMapper.class), mock(VehicleSpuMapper.class), sanitizer);
        AiToolContext context = context(List.of("STORE_GM"), List.of(1101L));

        ToolExecutionResult result = tool.execute(context, Map.of("storeId", 1101));

        @SuppressWarnings("unchecked")
        Map<String, Object> item = (Map<String, Object>) ((List<?>) dataMap(result).get("items")).getFirst();
        assertThat(item).containsEntry("purchasePriceCents", 14_500_000L);
        verify(vehicleMapper).selectList(any());
    }

    private VehicleUnit vehicle(long id, long storeId, String vin) {
        VehicleUnit unit = new VehicleUnit();
        unit.setId(id);
        unit.setTenantId(1001L);
        unit.setStoreId(storeId);
        unit.setVin(vin);
        unit.setVehicleSkuId(4001L);
        unit.setPurchasePriceCents(14_500_000L);
        unit.setStatus("IN_STOCK");
        unit.setDamageStatus("NONE");
        unit.setPdiStatus("PASSED");
        unit.setCertStatus("IN_STORE");
        unit.setInboundAt(LocalDateTime.now().minusDays(70));
        return unit;
    }

    private VehicleCostItem costItem(long amountCents, String direction, String period) {
        VehicleCostItem item = new VehicleCostItem();
        item.setId(1L);
        item.setTenantId(1001L);
        item.setStoreId(1101L);
        item.setVehicleUnitId(1L);
        item.setAmountCents(amountCents);
        item.setDirection(direction);
        item.setAccountingPeriod(period);
        return item;
    }

    private AuditLogView auditRow(long id, String summary) {
        return new AuditLogView(id, 1001L, 1101L, "WRITE", "LOW", 3002L, "李销售",
                "VEHICLE_PDI_PASSED", "VEHICLE_UNIT", 1L, "BO-1", "L6TESTVIN00000002",
                summary, "SUCCESS", "AGENT", 3002L, "127.0.0.1", "trace-1",
                List.of(), "2026-12-26 10:00:00");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> dataMap(ToolExecutionResult result) {
        return (Map<String, Object>) result.data();
    }

    private AiToolContext context(List<String> roles, List<Long> allowedStores) {
        java.util.Set<String> stores = allowedStores.stream().map(String::valueOf)
                .collect(java.util.stream.Collectors.toCollection(java.util.LinkedHashSet::new));
        PrincipalContext principal = new PrincipalContext(
                "1001", "3002", PrincipalContext.DEFAULT_AUDIENCE,
                java.util.Set.copyOf(roles), Map.of("store", stores), false, PrincipalContext.ActorType.AGENT);
        return new AiToolContext(principal, AiToolChannel.MCP, "demo-client", "9001");
    }
}
