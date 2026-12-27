package com.ld.cardealer.agent.tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.agent.tool.AgentPiiSanitizer;
import com.ld.cardealer.agent.tool.AgentToolContext;
import com.ld.cardealer.agent.tool.AgentToolResult;
import com.ld.cardealer.approval.api.ApprovalFacade;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.PageResult;
import com.ld.cardealer.finance.api.ReceivableFacade;
import com.ld.cardealer.finance.domain.Receivable;
import com.ld.cardealer.infra.integration.ContractFacade;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.master.api.CustomerFacade;
import com.ld.cardealer.master.domain.Customer;
import com.ld.cardealer.sales.application.SalesDocumentQuery;
import com.ld.cardealer.sales.application.SalesOrderService;
import com.ld.cardealer.sales.domain.SalesOrder;
import com.ld.cardealer.sales.infrastructure.SalesOrderMapper;
import com.ld.cardealer.vehicle.api.VehicleFacade;
import com.ld.cardealer.vehicle.domain.VehicleUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SalesToolsTest {

    private final AgentPiiSanitizer sanitizer = new AgentPiiSanitizer(new ObjectMapper());

    @AfterEach
    void clearTenantContext() {
        TenantContext.clear();
    }

    private AgentToolContext context(long storeId, long... allowedStores) {
        List<Long> allowed = allowedStores.length == 0
                ? List.of(storeId) : java.util.Arrays.stream(allowedStores).boxed().toList();
        TenantContext.CurrentUser user = new TenantContext.CurrentUser(
                1001L, 3002L, "sales-a1", storeId, List.of("SALES_CONSULTANT"),
                "STORE", "HUMAN", null, allowed, false);
        return new AgentToolContext(user, "demo-mcp-client", 9001L, allowed);
    }

    @Test
    void searchAppliesDefaultAndMaxPagination() {
        SalesOrderService salesOrderService = mock(SalesOrderService.class);
        CustomerFacade customerFacade = mock(CustomerFacade.class);
        when(salesOrderService.listCurrentStore(any()))
                .thenReturn(PageResult.of(List.of(), 0L, 1, 20));
        SearchSalesOrdersTool tool = new SearchSalesOrdersTool(salesOrderService, customerFacade, sanitizer);

        AgentToolResult result = tool.execute(context(1101L), Map.of());
        assertThat(result.success()).isTrue();

        ArgumentCaptor<SalesDocumentQuery> captor = ArgumentCaptor.forClass(SalesDocumentQuery.class);
        verify(salesOrderService).listCurrentStore(captor.capture());
        assertThat(captor.getValue().page().page()).isEqualTo(1);
        assertThat(captor.getValue().page().size()).isEqualTo(20);

        tool.execute(context(1101L), Map.of("page", 2, "size", 50));
        verify(salesOrderService, org.mockito.Mockito.times(2)).listCurrentStore(captor.capture());
        assertThat(captor.getValue().page().page()).isEqualTo(2);
        assertThat(captor.getValue().page().size()).isEqualTo(50);

        assertThatThrownBy(() -> tool.execute(context(1101L), Map.of("size", 51)))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getCode())
                .isEqualTo(400);
    }

    @Test
    void searchRejectsUnauthorizedStore() {
        SalesOrderService salesOrderService = mock(SalesOrderService.class);
        CustomerFacade customerFacade = mock(CustomerFacade.class);
        SearchSalesOrdersTool tool = new SearchSalesOrdersTool(salesOrderService, customerFacade, sanitizer);

        assertThatThrownBy(() -> tool.execute(context(1101L, 1101L), Map.of("storeId", 1102L)))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getCode())
                .isEqualTo(403);
        verify(salesOrderService, never()).listCurrentStore(any());
    }

    @Test
    void searchSanitizesCustomerPii() {
        SalesOrderService salesOrderService = mock(SalesOrderService.class);
        CustomerFacade customerFacade = mock(CustomerFacade.class);
        SalesOrder order = new SalesOrder();
        order.setId(7001L);
        order.setStoreId(1101L);
        order.setOrderNo("SO-7001");
        order.setCustomerId(6001L);
        order.setVin("LVIN7001");
        order.setStatus("SIGNED");
        order.setVehicleSalePriceCents(19990000L);
        order.setPaidAmountCents(5000000L);
        order.setCreatedAt(LocalDateTime.of(2026, 12, 26, 9, 30, 0));
        Customer customer = new Customer();
        customer.setId(6001L);
        customer.setCustomerName("张三");
        customer.setMobile("13812345678");
        customer.setIdCardNo("310101199001011234");
        when(salesOrderService.listCurrentStore(any()))
                .thenReturn(PageResult.of(List.of(order), 1L, 1, 20));
        when(customerFacade.requireCustomer(6001L)).thenReturn(customer);
        when(customerFacade.decryptPii(customer)).thenReturn(customer);
        SearchSalesOrdersTool tool = new SearchSalesOrdersTool(salesOrderService, customerFacade, sanitizer);

        AgentToolResult result = tool.execute(context(1101L), Map.of("keyword", "张三"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) result.data().get("items");
        assertThat(items).hasSize(1);
        assertThat(items.getFirst())
                .containsEntry("customerMobile", "138****5678")
                .containsEntry("customerIdCardNo", "3101**********1234")
                .containsEntry("orderNo", "SO-7001");
        assertThat(String.valueOf(result.data()))
                .doesNotContain("13812345678", "310101199001011234");
    }

    @Test
    void diagnoseReportsMultipleBlockersForFailedPdiContractAndReceivable() {
        DeliveryFixtures fixtures = new DeliveryFixtures();
        fixtures.unit.setPdiStatus("FAILED");
        when(fixtures.contractFacade.hasSignedContractWithLatestSupplement(1101L, 8001L)).thenReturn(false);
        when(fixtures.receivableFacade.listForOrder(1001L, 1101L, 8001L))
                .thenReturn(List.of(receivable("BALANCE", "UNPAID")));

        AgentToolResult result = fixtures.tool.execute(context(1101L), Map.of("orderId", 8001L));

        assertThat(result.success()).isTrue();
        assertThat(result.data().get("canDeliver")).isEqualTo(false);
        List<Map<String, Object>> blockers = blockers(result);
        assertThat(blockers).hasSizeGreaterThanOrEqualTo(3);
        assertThat(blockers).extracting(blocker -> blocker.get("reason"))
                .anyMatch(reason -> String.valueOf(reason).contains("PDI"))
                .anyMatch(reason -> String.valueOf(reason).contains("合同"))
                .anyMatch(reason -> String.valueOf(reason).contains("应收款项"));
        assertThat(blockers).allSatisfy(blocker -> assertThat(blocker)
                .containsKeys("checkItem", "currentStatus", "reason", "suggestedRole"));
    }

    @Test
    void diagnoseReportsFinanceApprovalAndSpecialDeliveryBlockers() {
        DeliveryFixtures fixtures = new DeliveryFixtures();
        fixtures.order.setPaymentMethod("FINANCE");
        fixtures.order.setFinanceApprovalFileId(null);
        fixtures.unit.setCertStatus("NOT_IN_STORE");
        when(fixtures.receivableFacade.listForOrder(1001L, 1101L, 8001L))
                .thenReturn(List.of(receivable("DOWN_PAYMENT", "PAID"),
                        receivable("LOAN_BALANCE", "UNPAID")));
        when(fixtures.approvalFacade.findSpecialDelivery(1101L, 8001L)).thenReturn(null);

        AgentToolResult result = fixtures.tool.execute(context(1101L), Map.of("orderNo", "SO-8001"));

        assertThat(result.data().get("canDeliver")).isEqualTo(false);
        List<Map<String, Object>> blockers = blockers(result);
        assertThat(blockers).extracting(blocker -> blocker.get("checkItem"))
                .contains("按揭批复状态", "SPECIAL_DELIVERY 特批审批", "合格证状态");
    }

    @Test
    void diagnoseCanDeliverWhenAllGuardsPass() {
        DeliveryFixtures fixtures = new DeliveryFixtures();
        when(fixtures.receivableFacade.listForOrder(1001L, 1101L, 8001L))
                .thenReturn(List.of(receivable("BALANCE", "PAID")));

        AgentToolResult result = fixtures.tool.execute(context(1101L), Map.of("orderId", 8001L));

        assertThat(result.data().get("canDeliver")).isEqualTo(true);
        assertThat(blockers(result)).isEmpty();
        verify(fixtures.approvalFacade, never()).findSpecialDelivery(anyLong(), anyLong());
    }

    @Test
    void diagnoseRejectsOrderOutsideAuthorizedStores() {
        DeliveryFixtures fixtures = new DeliveryFixtures();

        assertThatThrownBy(() -> fixtures.tool.execute(context(1102L), Map.of("orderId", 8001L)))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getCode())
                .isEqualTo(403);
        verify(fixtures.contractFacade, never())
                .hasSignedContractWithLatestSupplement(anyLong(), anyLong());
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> blockers(AgentToolResult result) {
        return (List<Map<String, Object>>) result.data().get("blockers");
    }

    private Receivable receivable(String feeCategory, String status) {
        Receivable receivable = new Receivable();
        receivable.setFeeCategory(feeCategory);
        receivable.setStatus(status);
        return receivable;
    }

    private static class DeliveryFixtures {
        final SalesOrderMapper salesOrderMapper = mock(SalesOrderMapper.class);
        final VehicleFacade vehicleFacade = mock(VehicleFacade.class);
        final ContractFacade contractFacade = mock(ContractFacade.class);
        final ReceivableFacade receivableFacade = mock(ReceivableFacade.class);
        final ApprovalFacade approvalFacade = mock(ApprovalFacade.class);
        final SalesOrder order = new SalesOrder();
        final VehicleUnit unit = new VehicleUnit();
        final DiagnoseDeliveryBlockersTool tool;

        DeliveryFixtures() {
            order.setId(8001L);
            order.setTenantId(1001L);
            order.setStoreId(1101L);
            order.setOrderNo("SO-8001");
            order.setStatus("SIGNED");
            order.setVehicleUnitId(5001L);
            order.setVin("LVIN8001");
            order.setPaymentMethod("FULL");
            unit.setId(5001L);
            unit.setTenantId(1001L);
            unit.setStoreId(1101L);
            unit.setVin("LVIN8001");
            unit.setPdiStatus("PASSED");
            unit.setCertStatus("IN_STORE");
            unit.setStatus("SALES_LOCKED");
            unit.setLockedBizType("SALES_ORDER");
            unit.setLockedBizId(8001L);

            when(salesOrderMapper.selectById(8001L)).thenReturn(order);
            when(salesOrderMapper.selectOne(any())).thenReturn(order);
            when(vehicleFacade.findForStore(1001L, 1101L, 5001L)).thenReturn(Optional.of(unit));
            when(contractFacade.hasSignedContractWithLatestSupplement(1101L, 8001L)).thenReturn(true);
            when(receivableFacade.listForOrder(1001L, 1101L, 8001L))
                    .thenReturn(List.of(receivable("BALANCE", "PAID")));
            when(approvalFacade.findSpecialDelivery(1101L, 8001L)).thenReturn(null);
            tool = new DiagnoseDeliveryBlockersTool(salesOrderMapper, vehicleFacade, contractFacade,
                    receivableFacade, approvalFacade, new AgentPiiSanitizer(new ObjectMapper()));
        }

        private static Receivable receivable(String feeCategory, String status) {
            Receivable receivable = new Receivable();
            receivable.setFeeCategory(feeCategory);
            receivable.setStatus(status);
            return receivable;
        }
    }
}
