package com.ld.cardealer.aftersales.api;

import com.ld.cardealer.aftersales.application.AftersalesInventoryService;
import com.ld.cardealer.aftersales.application.AftersalesDocumentQuery;
import com.ld.cardealer.aftersales.application.AftersalesPurchaseService;
import com.ld.cardealer.aftersales.application.AftersalesReversalService;
import com.ld.cardealer.aftersales.application.AftersalesService;
import com.ld.cardealer.aftersales.application.AftersalesStocktakeService;
import com.ld.cardealer.aftersales.application.AftersalesTransferService;
import com.ld.cardealer.aftersales.domain.AftReception;
import com.ld.cardealer.aftersales.domain.AftWorkOrder;
import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.common.PageResult;
import com.ld.cardealer.approval.api.ApprovalFacade;
import com.ld.cardealer.infra.integration.ContractFacade;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/aftersales")
public class AftersalesController {

    private final AftersalesService aftersalesService;
    private final AftersalesInventoryService inventoryService;
    private final AftersalesTransferService transferService;
    private final AftersalesStocktakeService stocktakeService;
    private final AftersalesReversalService reversalService;
    private final AftersalesPurchaseService purchaseService;
    private final ApprovalFacade approvalFacade;

    public AftersalesController(AftersalesService aftersalesService,
                                AftersalesInventoryService inventoryService,
                                AftersalesTransferService transferService,
                                AftersalesStocktakeService stocktakeService,
                                AftersalesReversalService reversalService,
                                AftersalesPurchaseService purchaseService,
                                ApprovalFacade approvalFacade) {
        this.aftersalesService = aftersalesService;
        this.inventoryService = inventoryService;
        this.transferService = transferService;
        this.stocktakeService = stocktakeService;
        this.reversalService = reversalService;
        this.purchaseService = purchaseService;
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
    public ApiResponse<PageResult<AftReception>> listReceptions(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder,
            @RequestParam(required = false) Boolean withTotal) {
        return ApiResponse.ok(aftersalesService.listReceptions(AftersalesDocumentQuery.of(
                page, size, status, keyword, timeField, startDate, endDate,
                sortField, sortOrder, withTotal)));
    }

    @GetMapping("/receptions/export")
    public ResponseEntity<StreamingResponseBody> exportReceptions(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder) {
        return aftersalesService.exportReceptions(AftersalesDocumentQuery.of(
                null, null, status, keyword, timeField, startDate, endDate, sortField, sortOrder));
    }

    @PostMapping("/work-orders")
    public ApiResponse<AftWorkOrder> createWorkOrder(
            @RequestBody AftersalesService.CreateWorkOrderRequest request) {
        return ApiResponse.ok(aftersalesService.createWorkOrder(request));
    }

    @GetMapping("/work-orders")
    public ApiResponse<PageResult<AftWorkOrder>> listWorkOrders(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long serviceAdvisorId,
            @RequestParam(required = false) String orderType,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder,
            @RequestParam(required = false) Boolean withTotal) {
        return ApiResponse.ok(aftersalesService.listWorkOrders(AftersalesDocumentQuery.of(
                page, size, status, keyword, timeField, startDate, endDate,
                sortField, sortOrder, withTotal),
                serviceAdvisorId, orderType));
    }

    @GetMapping("/work-orders/export")
    public ResponseEntity<StreamingResponseBody> exportWorkOrders(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long serviceAdvisorId,
            @RequestParam(required = false) String orderType,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder) {
        return aftersalesService.exportWorkOrders(AftersalesDocumentQuery.of(
                null, null, status, keyword, timeField, startDate, endDate, sortField, sortOrder),
                serviceAdvisorId, orderType);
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

    @GetMapping("/work-orders/{woId}/contracts")
    public ApiResponse<List<ContractFacade.ContractView>> contracts(
            @PathVariable long woId,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        return ApiResponse.ok(aftersalesService.contracts(woId, timeField, startDate, endDate));
    }

    @PostMapping("/work-orders/{woId}/contracts/sign")
    public ApiResponse<ContractFacade.ContractView> signContract(
            @PathVariable long woId, @RequestParam(defaultValue = "MAIN") String contractType) {
        return ApiResponse.ok(aftersalesService.signContract(woId, contractType));
    }

    @PostMapping("/work-orders/{woId}/contracts/void")
    public ApiResponse<ContractFacade.ContractView> voidContract(
            @PathVariable long woId, @RequestParam(defaultValue = "MAIN") String contractType) {
        return ApiResponse.ok(aftersalesService.voidContract(woId, contractType));
    }

    @PostMapping("/receptions/{receptionId}/cancel")
    public ApiResponse<AftReception> cancelReception(@PathVariable long receptionId) {
        return ApiResponse.ok(aftersalesService.cancelReception(receptionId));
    }

    @PostMapping("/work-orders/{woId}/cancel")
    public ApiResponse<AftWorkOrder> cancelWorkOrder(@PathVariable long woId) {
        return ApiResponse.ok(aftersalesService.cancelWorkOrder(woId));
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

    @GetMapping("/transfers")
    public ApiResponse<PageResult<Map<String, Object>>> transfers(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String direction,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder,
            @RequestParam(required = false) Boolean withTotal) {
        return ApiResponse.ok(transferService.list(AftersalesDocumentQuery.of(
                page, size, status, keyword, timeField, startDate, endDate,
                sortField, sortOrder, withTotal), direction));
    }

    @GetMapping("/transfers/export")
    public ResponseEntity<StreamingResponseBody> exportTransfers(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String direction,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder) {
        return transferService.export(AftersalesDocumentQuery.of(
                null, null, status, keyword, timeField, startDate, endDate, sortField, sortOrder), direction);
    }

    @PostMapping("/transfers")
    public ApiResponse<AftersalesTransferService.TransferView> createTransfer(
            @RequestBody AftersalesTransferService.CreateTransferRequest request) {
        return ApiResponse.ok(transferService.create(request));
    }

    @GetMapping("/transfers/{id}")
    public ApiResponse<AftersalesTransferService.TransferView> transferDetail(@PathVariable long id) {
        return ApiResponse.ok(transferService.detail(id));
    }

    @PostMapping("/transfers/{id}/approve")
    public ApiResponse<AftersalesTransferService.TransferView> approveTransfer(@PathVariable long id) {
        return ApiResponse.ok(transferService.approve(id, true));
    }

    @PostMapping("/transfers/{id}/reject")
    public ApiResponse<AftersalesTransferService.TransferView> rejectTransfer(@PathVariable long id) {
        return ApiResponse.ok(transferService.approve(id, false));
    }

    @PostMapping("/transfers/{id}/ship")
    public ApiResponse<AftersalesTransferService.TransferView> shipTransfer(@PathVariable long id) {
        return ApiResponse.ok(transferService.ship(id));
    }

    @PostMapping("/transfers/{id}/receive")
    public ApiResponse<AftersalesTransferService.TransferView> receiveTransfer(@PathVariable long id) {
        return ApiResponse.ok(transferService.receive(id));
    }

    @PostMapping("/transfers/{id}/cancel")
    public ApiResponse<AftersalesTransferService.TransferView> cancelTransfer(
            @PathVariable long id, @RequestBody(required = false) Map<String, String> body) {
        return ApiResponse.ok(transferService.cancel(id, body == null ? null : body.get("reason")));
    }

    @GetMapping("/stocktakes")
    public ApiResponse<PageResult<Map<String, Object>>> stocktakes(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder,
            @RequestParam(required = false) Boolean withTotal) {
        return ApiResponse.ok(stocktakeService.list(AftersalesDocumentQuery.of(
                page, size, status, keyword, timeField, startDate, endDate,
                sortField, sortOrder, withTotal)));
    }

    @GetMapping("/stocktakes/export")
    public ResponseEntity<StreamingResponseBody> exportStocktakes(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder) {
        return stocktakeService.export(AftersalesDocumentQuery.of(
                null, null, status, keyword, timeField, startDate, endDate, sortField, sortOrder));
    }

    @PostMapping("/stocktakes")
    public ApiResponse<AftersalesStocktakeService.StocktakeView> createStocktake(
            @RequestBody AftersalesStocktakeService.CreateStocktakeRequest request) {
        return ApiResponse.ok(stocktakeService.create(request));
    }

    @GetMapping("/stocktakes/{id}")
    public ApiResponse<AftersalesStocktakeService.StocktakeView> stocktakeDetail(@PathVariable long id) {
        return ApiResponse.ok(stocktakeService.detail(id));
    }

    @PostMapping("/stocktakes/{id}/count")
    public ApiResponse<AftersalesStocktakeService.StocktakeView> countStocktake(
            @PathVariable long id, @RequestBody AftersalesStocktakeService.CountRequest request) {
        return ApiResponse.ok(stocktakeService.count(id, request));
    }

    @PostMapping("/stocktakes/{id}/submit")
    public ApiResponse<AftersalesStocktakeService.StocktakeView> submitStocktake(@PathVariable long id) {
        return ApiResponse.ok(stocktakeService.submit(id));
    }

    @PostMapping("/stocktakes/{id}/cancel")
    public ApiResponse<AftersalesStocktakeService.StocktakeView> cancelStocktake(
            @PathVariable long id, @RequestBody(required = false) Map<String, String> body) {
        return ApiResponse.ok(stocktakeService.cancel(id, body == null ? null : body.get("reason")));
    }

    @GetMapping("/work-orders/{woId}/reversals")
    public ApiResponse<List<Map<String, Object>>> reversals(
            @PathVariable long woId,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        return ApiResponse.ok(reversalService.list(woId, timeField, startDate, endDate));
    }

    @PostMapping("/work-orders/{woId}/reversal")
    public ApiResponse<AftersalesReversalService.ReversalView> requestReversal(
            @PathVariable long woId, @RequestBody AftersalesReversalService.CreateReversalRequest request) {
        return ApiResponse.ok(reversalService.request(woId, request));
    }

    @PostMapping("/reversals/{id}/invoice-red-flush")
    public ApiResponse<AftersalesReversalService.ReversalView> registerInvoiceRedFlush(
            @PathVariable long id, @RequestBody Map<String, String> body) {
        return ApiResponse.ok(reversalService.registerInvoiceRedFlush(id, body.get("note")));
    }

    @GetMapping("/purchase-orders")
    public ApiResponse<PageResult<Map<String, Object>>> purchaseOrders(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long supplierId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder,
            @RequestParam(required = false) Boolean withTotal) {
        return ApiResponse.ok(purchaseService.list(AftersalesDocumentQuery.of(
                page, size, status, keyword, timeField, startDate, endDate,
                sortField, sortOrder, withTotal), supplierId));
    }

    @GetMapping("/purchase-orders/export")
    public ResponseEntity<StreamingResponseBody> exportPurchaseOrders(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long supplierId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder) {
        return purchaseService.export(AftersalesDocumentQuery.of(
                null, null, status, keyword, timeField, startDate, endDate, sortField, sortOrder), supplierId);
    }

    @PostMapping("/purchase-orders")
    public ApiResponse<AftersalesPurchaseService.PurchaseView> createPurchase(
            @RequestBody AftersalesPurchaseService.CreatePurchaseRequest request) {
        return ApiResponse.ok(purchaseService.create(request));
    }

    @GetMapping("/purchase-orders/{id}")
    public ApiResponse<AftersalesPurchaseService.PurchaseView> purchaseDetail(@PathVariable long id) {
        return ApiResponse.ok(purchaseService.detail(id));
    }

    @GetMapping("/purchase-orders/{id}/receipts")
    public ApiResponse<List<Map<String, Object>>> purchaseReceipts(
            @PathVariable long id,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        return ApiResponse.ok(purchaseService.receipts(id, timeField, startDate, endDate));
    }

    @GetMapping("/purchase-orders/{id}/returns")
    public ApiResponse<List<Map<String, Object>>> purchaseReturns(
            @PathVariable long id,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        return ApiResponse.ok(purchaseService.returns(id, timeField, startDate, endDate));
    }

    @PostMapping("/purchase-orders/{id}/submit")
    public ApiResponse<AftersalesPurchaseService.PurchaseView> submitPurchase(@PathVariable long id) {
        return ApiResponse.ok(purchaseService.submit(id));
    }

    @PostMapping("/purchase-orders/{id}/cancel")
    public ApiResponse<AftersalesPurchaseService.PurchaseView> cancelPurchase(
            @PathVariable long id, @RequestBody(required = false) Map<String, String> body) {
        return ApiResponse.ok(purchaseService.cancel(id, body == null ? null : body.get("reason")));
    }

    @PostMapping("/purchase-orders/{id}/receipts")
    public ApiResponse<Map<String, Object>> receivePurchase(
            @PathVariable long id, @RequestBody AftersalesPurchaseService.ReceiveRequest request) {
        return ApiResponse.ok(purchaseService.receive(id, request));
    }

    @PostMapping("/purchase-orders/{id}/returns")
    public ApiResponse<Map<String, Object>> returnPurchase(
            @PathVariable long id, @RequestBody AftersalesPurchaseService.ReturnRequest request) {
        return ApiResponse.ok(purchaseService.returnParts(id, request));
    }
}
