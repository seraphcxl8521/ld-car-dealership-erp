package com.ld.cardealer.agent.tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.aftersales.application.AftersalesDocumentQuery;
import com.ld.cardealer.aftersales.application.AftersalesService;
import com.ld.cardealer.aftersales.domain.AftWorkOrder;
import com.ld.cardealer.agent.tool.AgentPiiSanitizer;
import com.ld.cardealer.agent.tool.AgentToolContext;
import com.ld.cardealer.agent.tool.AgentToolResult;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.common.PageResult;
import com.ld.cardealer.crm.application.CrmAcquisitionService;
import com.ld.cardealer.crm.application.CrmCareService;
import com.ld.cardealer.crm.domain.CrmCareTask;
import com.ld.cardealer.crm.domain.CrmLead;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AftersalesAndCrmToolsTest {

    private AftersalesService aftersalesService;
    private CrmAcquisitionService acquisitionService;
    private CrmCareService careService;
    private AgentPiiSanitizer sanitizer;
    private SearchAftersalesWorkOrdersTool aftersalesTool;
    private SearchCrmLeadsAndCareTool crmTool;
    private TenantContext.CurrentUser currentUser;
    private AgentToolContext context;

    @BeforeEach
    void setUp() {
        aftersalesService = mock(AftersalesService.class);
        acquisitionService = mock(CrmAcquisitionService.class);
        careService = mock(CrmCareService.class);
        sanitizer = new AgentPiiSanitizer(new ObjectMapper());
        aftersalesTool = new SearchAftersalesWorkOrdersTool(aftersalesService, sanitizer);
        crmTool = new SearchCrmLeadsAndCareTool(acquisitionService, careService, sanitizer);
        currentUser = new TenantContext.CurrentUser(
                1L, 100L, "tester", 10L, List.of("STORE_GM"), "STORE", "AGENT", 100L,
                List.of(10L, 20L), false);
        TenantContext.set(currentUser);
        context = new AgentToolContext(currentUser, "client-a", 1L, List.of(10L, 20L));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void aftersalesToolRejectsSizeAboveGuardLimit() {
        assertThatThrownBy(() -> aftersalesTool.execute(context, args("size", 51)))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(400));
        assertThatThrownBy(() -> aftersalesTool.execute(context, args("size", 200)))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(400));
        verifyNoInteractions(aftersalesService);
    }

    @Test
    void aftersalesToolRejectsUnauthorizedStore() {
        AgentToolContext restricted = new AgentToolContext(currentUser, "client-a", 1L, List.of(10L));
        assertThatThrownBy(() -> aftersalesTool.execute(restricted, args("storeId", 20L)))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(403));
        verifyNoInteractions(aftersalesService);
    }

    @Test
    @SuppressWarnings("unchecked")
    void aftersalesToolAppliesDefaultPaginationFiltersAndMasksPii() {
        AftWorkOrder order = new AftWorkOrder();
        order.setId(1L);
        order.setWoNo("WO202612260001");
        order.setStatus("IN_REPAIR");
        order.setVin("LBV12345678901234");
        order.setPlateNo("粤A12345");
        order.setStoreId(10L);
        order.setCustomerName("张三");
        order.setCustomerMobileMasked("13812341234");
        order.setLaborTotalCents(10000L);
        order.setPartTotalCents(20000L);
        order.setReceivableTotalCents(30000L);
        when(aftersalesService.listWorkOrders(any(AftersalesDocumentQuery.class), any(), any()))
                .thenReturn(PageResult.of(List.of(order), 1L, 1, 20,
                        Map.of("totalCount", 1L)));

        AgentToolResult result = aftersalesTool.execute(context,
                args("workOrderNo", "WO202612260001", "status", "IN_REPAIR"));

        ArgumentCaptor<AftersalesDocumentQuery> captor =
                ArgumentCaptor.forClass(AftersalesDocumentQuery.class);
        verify(aftersalesService).listWorkOrders(captor.capture(), any(), any());
        AftersalesDocumentQuery query = captor.getValue();
        assertThat(query.page().page()).isEqualTo(1);
        assertThat(query.page().size()).isEqualTo(20);
        assertThat(query.keyword()).isEqualTo("WO202612260001");
        assertThat(query.status()).isEqualTo("IN_REPAIR");

        assertThat(result.success()).isTrue();
        assertThat(result.data().get("total")).isEqualTo(1L);
        List<Map<String, Object>> items = (List<Map<String, Object>>) result.data().get("items");
        assertThat(items).hasSize(1);
        assertThat(items.getFirst().get("woNo")).isEqualTo("WO202612260001");
        assertThat(items.getFirst().get("customerMobile")).isEqualTo("138****1234");
        assertThat(String.valueOf(result.data())).doesNotContain("13812341234");
    }

    @Test
    @SuppressWarnings("unchecked")
    void aftersalesToolUsesRequestedStoreWithinAllowedSubsetAndRestoresContext() {
        when(aftersalesService.listWorkOrders(any(AftersalesDocumentQuery.class), any(), any()))
                .thenAnswer(invocation -> {
                    assertThat(TenantContext.require().currentStoreId()).isEqualTo(20L);
                    return PageResult.of(List.of(), 0L, 2, 50);
                });

        AgentToolResult result = aftersalesTool.execute(context,
                args("storeId", 20L, "vin", "LBV12345678901234", "page", 2, "size", 50));

        assertThat(result.success()).isTrue();
        assertThat(result.data().get("page")).isEqualTo(2);
        assertThat(result.data().get("size")).isEqualTo(50);
        assertThat(TenantContext.require().currentStoreId()).isEqualTo(10L);
    }

    @Test
    void crmToolValidatesType() {
        assertThatThrownBy(() -> crmTool.execute(context, args()))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(400));
        assertThatThrownBy(() -> crmTool.execute(context, args("type", "UNKNOWN")))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(400));
        verifyNoInteractions(acquisitionService, careService);
    }

    @Test
    void crmToolRejectsUnauthorizedStore() {
        AgentToolContext restricted = new AgentToolContext(currentUser, "client-a", 1L, List.of(10L));
        assertThatThrownBy(() -> crmTool.execute(restricted, args("type", "LEADS", "storeId", 20L)))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(403));
        verifyNoInteractions(acquisitionService, careService);
    }

    @Test
    void crmToolRejectsSizeAboveGuardLimit() {
        assertThatThrownBy(() -> crmTool.execute(context, args("type", "LEADS", "size", 51)))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(400));
        verifyNoInteractions(acquisitionService, careService);
    }

    @Test
    void crmToolSearchesLeadsAndMasksPii() {
        CrmLead lead = new CrmLead();
        lead.setId(11L);
        lead.setLeadNo("LEAD202612260001");
        lead.setCustomerId(301L);
        lead.setCustomerName("李四");
        lead.setMobile("13912345678");
        lead.setStoreId(10L);
        lead.setStatus("FOLLOWING");
        lead.setOwnerUserId(100L);
        CrmAcquisitionService.LeadView view = new CrmAcquisitionService.LeadView(
                lead, "13912345678", List.of(), List.of());
        when(acquisitionService.listLeads(any(), any()))
                .thenReturn(PageResult.of(List.of(view), 1L, 1, 20));

        AgentToolResult result = crmTool.execute(context,
                args("type", "LEADS", "status", "FOLLOWING", "keyword", "李"));

        ArgumentCaptor<CrmAcquisitionService.LeadQuery> queryCaptor =
                ArgumentCaptor.forClass(CrmAcquisitionService.LeadQuery.class);
        verify(acquisitionService).listLeads(any(), queryCaptor.capture());
        assertThat(queryCaptor.getValue().status()).isEqualTo("FOLLOWING");
        assertThat(queryCaptor.getValue().keyword()).isEqualTo("李");

        assertThat(result.success()).isTrue();
        assertThat(result.data().get("type")).isEqualTo("LEADS");
        List<Map<String, Object>> items = (List<Map<String, Object>>) result.data().get("items");
        assertThat(items).hasSize(1);
        assertThat(items.getFirst().get("leadNo")).isEqualTo("LEAD202612260001");
        assertThat(items.getFirst().get("mobile")).isEqualTo("139****5678");
        assertThat(String.valueOf(result.data())).doesNotContain("13912345678");
    }

    @Test
    @SuppressWarnings("unchecked")
    void crmToolSearchesCareTasksWithStoreFilterAndDefaultPagination() {
        CrmCareTask task = new CrmCareTask();
        task.setId(21L);
        task.setTaskNo("CARE202612260001");
        task.setCareType("FIRST_MAINTENANCE");
        task.setStoreId(20L);
        task.setVin("LBV12345678901234");
        task.setStatus("PENDING");
        when(careService.listTasks(any(), any()))
                .thenAnswer(invocation -> {
                    assertThat(TenantContext.require().currentStoreId()).isEqualTo(20L);
                    return PageResult.of(List.of(task), 1L, 1, 20);
                });

        AgentToolResult result = crmTool.execute(context,
                args("type", "CARE_TASKS", "storeId", 20L, "status", "PENDING"));

        ArgumentCaptor<CrmCareService.TaskQuery> queryCaptor =
                ArgumentCaptor.forClass(CrmCareService.TaskQuery.class);
        verify(careService).listTasks(any(), queryCaptor.capture());
        assertThat(queryCaptor.getValue().storeId()).isEqualTo(20L);
        assertThat(queryCaptor.getValue().status()).isEqualTo("PENDING");
        assertThat(TenantContext.require().currentStoreId()).isEqualTo(10L);

        assertThat(result.success()).isTrue();
        assertThat(result.data().get("type")).isEqualTo("CARE_TASKS");
        assertThat(result.data().get("page")).isEqualTo(1);
        assertThat(result.data().get("size")).isEqualTo(20);
        List<Map<String, Object>> items = (List<Map<String, Object>>) result.data().get("items");
        assertThat(items).hasSize(1);
        assertThat(items.getFirst().get("taskNo")).isEqualTo("CARE202612260001");
    }

    private Map<String, Object> args(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            map.put(String.valueOf(pairs[i]), pairs[i + 1]);
        }
        return map;
    }
}
