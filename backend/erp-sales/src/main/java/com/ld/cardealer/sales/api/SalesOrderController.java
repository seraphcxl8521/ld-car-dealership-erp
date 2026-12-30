package com.ld.cardealer.sales.api;

import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.common.PageResult;
import com.ld.cardealer.sales.application.SalesDocumentQuery;
import com.ld.cardealer.sales.application.SalesOrderService;
import com.ld.cardealer.sales.domain.SalesOrder;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/sales-orders")
public class SalesOrderController {

    private final SalesOrderService salesOrderService;

    public SalesOrderController(SalesOrderService salesOrderService) {
        this.salesOrderService = salesOrderService;
    }

    @GetMapping
    public ApiResponse<PageResult<SalesOrder>> list(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long salesConsultantId,
            @RequestParam(required = false) String orderMode,
            @RequestParam(required = false) String paymentMethod,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder,
            @RequestParam(required = false) Boolean withTotal) {
        return ApiResponse.ok(salesOrderService.listCurrentStore(SalesDocumentQuery.of(
                page, size, status, keyword, salesConsultantId, orderMode, paymentMethod,
                timeField, startDate, endDate, sortField, sortOrder, withTotal)));
    }

    @GetMapping("/export")
    public ResponseEntity<StreamingResponseBody> export(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long salesConsultantId,
            @RequestParam(required = false) String orderMode,
            @RequestParam(required = false) String paymentMethod,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder) {
        return salesOrderService.exportOrders(SalesDocumentQuery.of(
                null, null, status, keyword, salesConsultantId, orderMode, paymentMethod,
                timeField, startDate, endDate, sortField, sortOrder));
    }

    @GetMapping("/{orderId}")
    public ApiResponse<SalesOrderService.OrderViewWithVehicle> detail(@PathVariable long orderId) {
        return ApiResponse.ok(salesOrderService.detail(orderId));
    }

    @GetMapping("/delivery-records")
    public ApiResponse<PageResult<Map<String, Object>>> deliveryRecords(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String accountingPeriod,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder,
            @RequestParam(required = false) Boolean withTotal) {
        return ApiResponse.ok(salesOrderService.listDeliveries(SalesDocumentQuery.forDelivery(
                page, size, keyword, accountingPeriod, timeField, startDate, endDate,
                sortField, sortOrder, withTotal)));
    }

    @GetMapping("/delivery-records/export")
    public ResponseEntity<StreamingResponseBody> exportDeliveryRecords(
            @RequestParam(required = false) String accountingPeriod,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder) {
        return salesOrderService.exportDeliveries(SalesDocumentQuery.forDelivery(
                null, null, keyword, accountingPeriod, timeField, startDate, endDate, sortField, sortOrder));
    }

    @GetMapping("/{orderId}/contracts")
    public ApiResponse<List<com.ld.cardealer.infra.integration.ContractFacade.ContractView>> contracts(
            @PathVariable long orderId,
            @org.springframework.web.bind.annotation.RequestParam(required = false) String timeField,
            @org.springframework.web.bind.annotation.RequestParam(required = false) String startDate,
            @org.springframework.web.bind.annotation.RequestParam(required = false) String endDate) {
        return ApiResponse.ok(salesOrderService.listContracts(orderId, timeField, startDate, endDate));
    }

    @PostMapping
    public ApiResponse<SalesOrder> create(@RequestBody SalesOrderService.CreateOrderRequest request) {
        return ApiResponse.ok(salesOrderService.create(request));
    }

    @PostMapping("/{orderId}/deliver")
    public ApiResponse<SalesOrderService.DeliveryResult> deliver(@PathVariable long orderId) {
        return ApiResponse.ok(salesOrderService.deliver(orderId));
    }

    @PostMapping("/{orderId}/sign")
    public ApiResponse<SalesOrder> sign(@PathVariable long orderId) {
        return ApiResponse.ok(salesOrderService.sign(orderId));
    }

    @PostMapping("/{orderId}/contracts/void")
    public ApiResponse<com.ld.cardealer.infra.integration.ContractFacade.ContractView> voidContract(
            @PathVariable long orderId,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue = "MAIN") String contractType) {
        return ApiResponse.ok(salesOrderService.voidContract(orderId, contractType));
    }

    @PutMapping("/{orderId}/price")
    public ApiResponse<SalesOrder> updatePrice(@PathVariable long orderId,
                                               @RequestBody SalesOrderService.PriceChangeRequest request) {
        return ApiResponse.ok(salesOrderService.updatePrice(orderId, request));
    }

    @PostMapping("/{orderId}/allocate-vehicle")
    public ApiResponse<SalesOrder> allocateVehicle(@PathVariable long orderId,
                                                   @RequestBody java.util.Map<String, Long> body) {
        Long vehicleId = body == null ? null : body.get("vehicleId");
        if (vehicleId == null) {
            throw com.ld.cardealer.common.BizException.badRequest("vehicleId is required");
        }
        return ApiResponse.ok(salesOrderService.allocateVehicle(orderId, vehicleId));
    }

    @PostMapping("/{orderId}/cancel-request")
    public ApiResponse<com.ld.cardealer.approval.api.ApprovalFacade.ApprovalResult> cancelRequest(
            @PathVariable long orderId,
            @RequestBody(required = false) SalesOrderService.CancelRequest request) {
        return ApiResponse.ok(salesOrderService.requestCancel(orderId, request));
    }

    @PostMapping("/{orderId}/special-delivery")
    public ApiResponse<com.ld.cardealer.approval.api.ApprovalFacade.ApprovalResult> requestSpecialDelivery(
            @PathVariable long orderId,
            @RequestBody SpecialDeliveryRequest request) {
        return ApiResponse.ok(salesOrderService.requestSpecialDelivery(orderId, request.exceptionTypes()));
    }

    @PostMapping("/special-delivery/{instanceId}/approve")
    public ApiResponse<Void> approveSpecialDelivery(@PathVariable long instanceId,
                                                    @RequestBody ApprovalAction request) {
        salesOrderService.approveSpecialDelivery(instanceId, true, request.comment());
        return ApiResponse.ok(null);
    }

    @PostMapping("/special-delivery/{instanceId}/reject")
    public ApiResponse<Void> rejectSpecialDelivery(@PathVariable long instanceId,
                                                   @RequestBody ApprovalAction request) {
        salesOrderService.approveSpecialDelivery(instanceId, false, request.comment());
        return ApiResponse.ok(null);
    }

    public record SpecialDeliveryRequest(List<String> exceptionTypes) {
    }

    public record ApprovalAction(String comment) {
    }
}
