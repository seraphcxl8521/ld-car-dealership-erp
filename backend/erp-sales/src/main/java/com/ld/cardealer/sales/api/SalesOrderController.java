package com.ld.cardealer.sales.api;

import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.sales.application.SalesOrderService;
import com.ld.cardealer.sales.domain.SalesOrder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/sales-orders")
public class SalesOrderController {

    private final SalesOrderService salesOrderService;

    public SalesOrderController(SalesOrderService salesOrderService) {
        this.salesOrderService = salesOrderService;
    }

    @GetMapping
    public ApiResponse<List<SalesOrder>> list() {
        return ApiResponse.ok(salesOrderService.listCurrentStore());
    }

    @GetMapping("/{orderId}")
    public ApiResponse<SalesOrderService.OrderViewWithVehicle> detail(@PathVariable long orderId) {
        return ApiResponse.ok(salesOrderService.detail(orderId));
    }

    @PostMapping
    public ApiResponse<SalesOrder> create(@RequestBody SalesOrderService.CreateOrderRequest request) {
        return ApiResponse.ok(salesOrderService.create(request));
    }

    @PostMapping("/{orderId}/deliver")
    public ApiResponse<SalesOrderService.DeliveryResult> deliver(@PathVariable long orderId) {
        return ApiResponse.ok(salesOrderService.deliver(orderId));
    }

    @PostMapping("/{orderId}/special-delivery")
    public ApiResponse<com.ld.cardealer.infra.approval.ApprovalFacade.ApprovalResult> requestSpecialDelivery(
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
