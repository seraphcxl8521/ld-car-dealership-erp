package com.ld.cardealer.master.api;

import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.master.domain.StoreSkuPrice;
import com.ld.cardealer.master.domain.VehicleSku;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/master")
public class MasterCatalogController {

    private final MasterCatalogService catalogService;

    public MasterCatalogController(MasterCatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @GetMapping("/catalog")
    public ApiResponse<Map<String, Object>> catalog() {
        return ApiResponse.ok(catalogService.catalog());
    }

    @PostMapping("/vehicle-skus/{skuId}/status")
    public ApiResponse<VehicleSku> updateVehicleSkuStatus(
            @PathVariable long skuId, @RequestBody MasterCatalogService.SkuStatusRequest request) {
        return ApiResponse.ok(catalogService.updateVehicleSkuStatus(skuId, request.status()));
    }

    @PostMapping("/part-skus/{skuId}/status")
    public ApiResponse<Map<String, Object>> updatePartSkuStatus(
            @PathVariable long skuId, @RequestBody MasterCatalogService.SkuStatusRequest request) {
        return ApiResponse.ok(catalogService.updatePartSkuStatus(skuId, request.status()));
    }

    @GetMapping("/store-sku-prices")
    public ApiResponse<List<StoreSkuPrice>> storePrices(@RequestParam(required = false) Long storeId) {
        return ApiResponse.ok(catalogService.listStorePrices(storeId));
    }

    @PutMapping("/store-sku-prices")
    public ApiResponse<StoreSkuPrice> saveStorePrice(
            @RequestBody MasterCatalogService.StorePriceRequest request) {
        return ApiResponse.ok(catalogService.saveStorePrice(request));
    }

    @DeleteMapping("/store-sku-prices/{id}")
    public ApiResponse<Void> deleteStorePrice(@PathVariable long id) {
        catalogService.deleteStorePrice(id);
        return ApiResponse.ok(null);
    }
}
