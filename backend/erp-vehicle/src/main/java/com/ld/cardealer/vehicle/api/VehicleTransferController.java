package com.ld.cardealer.vehicle.api;

import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.vehicle.application.VehicleStocktakeService;
import com.ld.cardealer.vehicle.application.VehicleTransferService;
import com.ld.cardealer.vehicle.domain.StocktakeOrder;
import com.ld.cardealer.vehicle.domain.TransferOrder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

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
    public ApiResponse<List<TransferOrder>> transfers() {
        return ApiResponse.ok(transferService.list());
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

    @GetMapping("/stocktakes")
    public ApiResponse<List<StocktakeOrder>> stocktakes() {
        return ApiResponse.ok(stocktakeService.list());
    }

    @PostMapping("/stocktakes")
    public ApiResponse<VehicleStocktakeService.StocktakeView> createStocktake(
            @RequestParam(defaultValue = "true") boolean blind) {
        return ApiResponse.ok(stocktakeService.create(blind));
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
}
