package com.ld.cardealer.vehicle.api;

import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.common.PageResult;
import com.ld.cardealer.vehicle.application.VehicleDocumentQuery;
import com.ld.cardealer.vehicle.application.VehicleStocktakeService;
import com.ld.cardealer.vehicle.application.VehicleTransferService;
import com.ld.cardealer.vehicle.domain.StocktakeOrder;
import com.ld.cardealer.vehicle.domain.TransferOrder;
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
@RequestMapping("/api/vehicle-operations")
public class VehicleTransferController {

    private final VehicleTransferService transferService;
    private final VehicleStocktakeService stocktakeService;

    public VehicleTransferController(VehicleTransferService transferService,
                                     VehicleStocktakeService stocktakeService) {
        this.transferService = transferService;
        this.stocktakeService = stocktakeService;
    }

    @GetMapping("/transfers")
    public ApiResponse<PageResult<TransferOrder>> transfers(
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
        return ApiResponse.ok(transferService.list(VehicleDocumentQuery.of(
                page, size, status, keyword, direction, timeField, startDate, endDate,
                sortField, sortOrder, withTotal)));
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
        return transferService.export(VehicleDocumentQuery.of(
                null, null, status, keyword, direction, timeField, startDate, endDate, sortField, sortOrder));
    }

    @PostMapping("/transfers")
    public ApiResponse<VehicleTransferService.TransferView> createTransfer(
            @RequestBody VehicleTransferService.CreateTransferRequest request) {
        return ApiResponse.ok(transferService.create(request));
    }

    @GetMapping("/transfers/{id}")
    public ApiResponse<VehicleTransferService.TransferView> transferDetail(@PathVariable long id) {
        return ApiResponse.ok(transferService.detail(id));
    }

    @PostMapping("/transfers/{id}/submit")
    public ApiResponse<VehicleTransferService.TransferView> submitTransfer(@PathVariable long id) {
        return ApiResponse.ok(transferService.submit(id));
    }

    @PostMapping("/transfers/{id}/ship")
    public ApiResponse<VehicleTransferService.TransferView> shipTransfer(@PathVariable long id) {
        return ApiResponse.ok(transferService.ship(id));
    }

    @PostMapping("/transfers/{id}/receive")
    public ApiResponse<VehicleTransferService.TransferView> receiveTransfer(@PathVariable long id) {
        return ApiResponse.ok(transferService.receive(id));
    }

    @PostMapping("/transfers/{id}/cancel")
    public ApiResponse<VehicleTransferService.TransferView> cancelTransfer(
            @PathVariable long id, @RequestBody(required = false) java.util.Map<String, String> body) {
        return ApiResponse.ok(transferService.cancel(id, body == null ? null : body.get("reason")));
    }

    @GetMapping("/stocktakes")
    public ApiResponse<PageResult<StocktakeOrder>> stocktakes(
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
        return ApiResponse.ok(stocktakeService.list(VehicleDocumentQuery.of(
                page, size, status, keyword, null, timeField, startDate, endDate,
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
        return stocktakeService.export(VehicleDocumentQuery.of(
                null, null, status, keyword, null, timeField, startDate, endDate, sortField, sortOrder));
    }

    @PostMapping("/stocktakes")
    public ApiResponse<VehicleStocktakeService.StocktakeView> createStocktake(
            @RequestParam(defaultValue = "true") boolean blind,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(
                    iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE)
            java.time.LocalDate stocktakeDate) {
        return ApiResponse.ok(stocktakeService.create(blind, stocktakeDate));
    }

    @GetMapping("/stocktakes/{id}")
    public ApiResponse<VehicleStocktakeService.StocktakeView> stocktakeDetail(@PathVariable long id) {
        return ApiResponse.ok(stocktakeService.detail(id));
    }

    @PostMapping("/stocktakes/{id}/count")
    public ApiResponse<VehicleStocktakeService.StocktakeView> countStocktake(
            @PathVariable long id, @RequestBody VehicleStocktakeService.CountRequest request) {
        return ApiResponse.ok(stocktakeService.count(id, request));
    }

    @PostMapping("/stocktakes/{id}/complete")
    public ApiResponse<VehicleStocktakeService.StocktakeView> completeStocktake(@PathVariable long id) {
        return ApiResponse.ok(stocktakeService.complete(id));
    }

    @PostMapping("/stocktakes/{id}/cancel")
    public ApiResponse<VehicleStocktakeService.StocktakeView> cancelStocktake(@PathVariable long id) {
        return ApiResponse.ok(stocktakeService.cancel(id));
    }
}
