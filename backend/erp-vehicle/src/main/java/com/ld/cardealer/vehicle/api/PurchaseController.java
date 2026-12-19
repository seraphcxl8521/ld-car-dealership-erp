package com.ld.cardealer.vehicle.api;

import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.vehicle.application.PurchaseService;
import com.ld.cardealer.vehicle.domain.PurchaseOrder;
import com.ld.cardealer.vehicle.domain.VehicleUnit;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/purchases")
public class PurchaseController {

    private final PurchaseService purchaseService;

    public PurchaseController(PurchaseService purchaseService) {
        this.purchaseService = purchaseService;
    }

    @GetMapping
    public ApiResponse<List<PurchaseOrder>> list() {
        return ApiResponse.ok(purchaseService.listCurrentStore());
    }

    @PostMapping("/inbound")
    public ApiResponse<VehicleUnit> inbound(@RequestBody PurchaseService.InboundRequest request) {
        return ApiResponse.ok(purchaseService.inbound(request));
    }

    @PostMapping("/orders")
    public ApiResponse<PurchaseService.PurchaseDetail> createOrder(
            @RequestBody PurchaseService.CreatePurchaseRequest request) {
        return ApiResponse.ok(purchaseService.create(request));
    }

    @GetMapping("/orders/{poId}")
    public ApiResponse<PurchaseService.PurchaseDetail> detail(@PathVariable long poId) {
        return ApiResponse.ok(purchaseService.detail(poId));
    }

    @PostMapping("/orders/{poId}/submit")
    public ApiResponse<PurchaseService.PurchaseDetail> submit(@PathVariable long poId) {
        return ApiResponse.ok(purchaseService.submit(poId));
    }

    @PostMapping("/orders/{poId}/receive")
    public ApiResponse<PurchaseService.PurchaseDetail> receive(
            @PathVariable long poId, @RequestBody(required = false) PurchaseService.ReceiveRequest request) {
        return ApiResponse.ok(purchaseService.receive(poId, request));
    }
}
