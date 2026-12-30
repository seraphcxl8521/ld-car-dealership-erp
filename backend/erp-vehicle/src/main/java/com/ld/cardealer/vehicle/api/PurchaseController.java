package com.ld.cardealer.vehicle.api;

import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.common.PageResult;
import com.ld.cardealer.vehicle.application.PurchaseService;
import com.ld.cardealer.vehicle.application.VehicleDocumentQuery;
import com.ld.cardealer.vehicle.domain.PurchaseOrder;
import com.ld.cardealer.vehicle.domain.VehicleUnit;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

@RestController
@RequestMapping("/api/purchases")
public class PurchaseController {

    private final PurchaseService purchaseService;

    public PurchaseController(PurchaseService purchaseService) {
        this.purchaseService = purchaseService;
    }

    @GetMapping
    public ApiResponse<PageResult<PurchaseOrder>> list(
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
        return ApiResponse.ok(purchaseService.listCurrentStore(VehicleDocumentQuery.of(
                page, size, status, keyword, null, timeField, startDate, endDate,
                sortField, sortOrder, withTotal)));
    }

    @GetMapping("/export")
    public ResponseEntity<StreamingResponseBody> export(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder) {
        return purchaseService.export(VehicleDocumentQuery.of(
                null, null, status, keyword, null, timeField, startDate, endDate, sortField, sortOrder));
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

    @PostMapping("/orders/{poId}/cancel")
    public ApiResponse<PurchaseService.PurchaseDetail> cancel(
            @PathVariable long poId,
            @RequestBody(required = false) java.util.Map<String, String> body) {
        return ApiResponse.ok(purchaseService.cancel(poId, body == null ? null : body.get("reason")));
    }
}
