package com.ld.cardealer.aftersales.api;

import com.ld.cardealer.aftersales.application.AftersalesInventoryService;
import com.ld.cardealer.aftersales.application.AftersalesService;
import com.ld.cardealer.aftersales.domain.AftReception;
import com.ld.cardealer.aftersales.domain.AftWorkOrder;
import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.infra.approval.ApprovalFacade;
import com.ld.cardealer.infra.integration.ContractFacade;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/aftersales")
public class AftersalesController {

    private final AftersalesService aftersalesService;
    private final AftersalesInventoryService inventoryService;
    private final ApprovalFacade approvalFacade;

    public AftersalesController(AftersalesService aftersalesService,
                                AftersalesInventoryService inventoryService,
                                ApprovalFacade approvalFacade) {
        this.aftersalesService = aftersalesService;
        this.inventoryService = inventoryService;
        this.approvalFacade = approvalFacade;
    }

    @GetMapping("/labor-catalog")
    public ApiResponse<List<AftersalesService.LaborCatalogItem>> laborCatalog() {
        return ApiResponse.ok(aftersalesService.laborCatalog());
    }

    @PostMapping("/receptions")
    public ApiResponse<AftReception> createReception(
            @RequestBody AftersalesService.CreateReceptionRequest request) {
        return ApiResponse.ok(aftersalesService.createReception(request));
    }

    @GetMapping("/receptions")
    public ApiResponse<List<AftReception>> listReceptions() {
        return ApiResponse.ok(aftersalesService.listReceptions());
    }

    @PostMapping("/work-orders")
    public ApiResponse<AftWorkOrder> createWorkOrder(
            @RequestBody AftersalesService.CreateWorkOrderRequest request) {
        return ApiResponse.ok(aftersalesService.createWorkOrder(request));
    }

    @GetMapping("/work-orders")
    public ApiResponse<List<AftWorkOrder>> listWorkOrders() {
        return ApiResponse.ok(aftersalesService.listWorkOrders());
    }

    @GetMapping("/work-orders/{woId}")
    public ApiResponse<AftersalesService.DetailView> detail(@PathVariable long woId) {
        return ApiResponse.ok(aftersalesService.detail(woId));
    }

    @PostMapping("/work-orders/{woId}/quote")
    public ApiResponse<AftWorkOrder> quote(@PathVariable long woId) {
        return ApiResponse.ok(aftersalesService.quote(woId));
    }

    @PostMapping("/work-orders/{woId}/contracts")
    public ApiResponse<ContractFacade.ContractView> createContract(
            @PathVariable long woId, @RequestParam(defaultValue = "MAIN") String contractType) {
        return ApiResponse.ok(aftersalesService.createContract(woId, contractType));
    }

    @PostMapping("/work-orders/{woId}/contracts/sign")
    public ApiResponse<ContractFacade.ContractView> signContract(
            @PathVariable long woId, @RequestParam(defaultValue = "MAIN") String contractType) {
        return ApiResponse.ok(aftersalesService.signContract(woId, contractType));
    }

    @PostMapping("/work-orders/{woId}/dispatch")
    public ApiResponse<AftWorkOrder> dispatch(@PathVariable long woId,
                                              @RequestBody(required = false) AftersalesService.DispatchRequest request) {
        return ApiResponse.ok(aftersalesService.dispatch(woId,
                request == null ? new AftersalesService.DispatchRequest(0) : request));
    }

    @PostMapping("/work-orders/{woId}/start")
    public ApiResponse<AftWorkOrder> start(@PathVariable long woId) {
        return ApiResponse.ok(aftersalesService.start(woId));
    }

    @PostMapping("/work-orders/{woId}/issue")
    public ApiResponse<Void> issue(@PathVariable long woId,
                                   @RequestBody List<AftersalesInventoryService.IssueLine> lines) {
        inventoryService.issue(woId, lines);
        return ApiResponse.ok(null);
    }

    @PostMapping("/work-orders/{woId}/return")
    public ApiResponse<Void> returnParts(@PathVariable long woId,
                                         @RequestBody List<AftersalesInventoryService.ReturnLine> lines) {
        inventoryService.returnParts(woId, lines);
        return ApiResponse.ok(null);
    }

    @PostMapping("/work-orders/{woId}/addenda")
    public ApiResponse<AftWorkOrder> addAddendum(@PathVariable long woId,
                                                 @RequestBody AftersalesService.AddAddendumRequest request) {
        return ApiResponse.ok(aftersalesService.addAddendum(woId, request));
    }

    @PostMapping("/work-orders/{woId}/addenda/confirm")
    public ApiResponse<AftWorkOrder> confirmAddendum(@PathVariable long woId) {
        return ApiResponse.ok(aftersalesService.confirmAddendum(woId));
    }

    @PostMapping("/work-orders/{woId}/labor/{laborId}/complete")
    public ApiResponse<AftWorkOrder> completeLabor(@PathVariable long woId, @PathVariable long laborId) {
        return ApiResponse.ok(aftersalesService.completeLabor(woId, laborId));
    }

    @PostMapping("/work-orders/{woId}/discount")
    public ApiResponse<AftWorkOrder> requestDiscount(@PathVariable long woId,
                                                     @RequestBody AftersalesService.DiscountRequest request) {
        return ApiResponse.ok(aftersalesService.requestDiscount(woId, request));
    }

    @PostMapping("/work-orders/{woId}/qc")
    public ApiResponse<AftWorkOrder> qc(@PathVariable long woId) {
        return ApiResponse.ok(aftersalesService.qc(woId));
    }

    @PostMapping("/work-orders/{woId}/settle")
    public ApiResponse<AftWorkOrder> settle(@PathVariable long woId) {
        return ApiResponse.ok(aftersalesService.settle(woId));
    }

    @PostMapping("/work-orders/{woId}/claim-doc")
    public ApiResponse<AftWorkOrder> attachClaimDoc(@PathVariable long woId,
                                                    @RequestBody Map<String, Long> body) {
        Long fileId = body.get("fileId");
        if (fileId == null) {
            throw com.ld.cardealer.common.BizException.badRequest("fileId is required");
        }
        return ApiResponse.ok(aftersalesService.attachClaimDoc(woId, fileId));
    }

    @PostMapping("/work-orders/{woId}/close")
    public ApiResponse<AftWorkOrder> close(@PathVariable long woId) {
        return ApiResponse.ok(aftersalesService.close(woId));
    }

    @PostMapping("/approvals/{instanceId}/approve")
    public ApiResponse<Void> approve(@PathVariable long instanceId,
                                     @RequestBody(required = false) Map<String, String> body) {
        approvalFacade.act(instanceId, true, body == null ? null : body.get("comment"));
        return ApiResponse.ok(null);
    }

    @PostMapping("/approvals/{instanceId}/reject")
    public ApiResponse<Void> reject(@PathVariable long instanceId,
                                    @RequestBody(required = false) Map<String, String> body) {
        approvalFacade.act(instanceId, false, body == null ? null : body.get("comment"));
        return ApiResponse.ok(null);
    }

    @GetMapping("/parts/stocks")
    public ApiResponse<List<AftersalesInventoryService.StockView>> stocks() {
        return ApiResponse.ok(inventoryService.listStock());
    }

    @GetMapping("/parts/stocks/{partSkuId}/batches")
    public ApiResponse<List<AftersalesInventoryService.BatchView>> batches(@PathVariable long partSkuId) {
        return ApiResponse.ok(inventoryService.listBatches(partSkuId));
    }
}
