package com.ld.cardealer.vehicle.api;

import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.vehicle.application.VehicleService;
import com.ld.cardealer.vehicle.domain.VehicleUnit;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/vehicles")
public class VehicleController {

    private final VehicleService vehicleService;

    public VehicleController(VehicleService vehicleService) {
        this.vehicleService = vehicleService;
    }

    @GetMapping
    public ApiResponse<List<VehicleUnit>> list() {
        return ApiResponse.ok(vehicleService.listCurrentStore());
    }

    @GetMapping("/{vehicleId}")
    public ApiResponse<Map<String, Object>> get(@PathVariable long vehicleId) {
        return ApiResponse.ok(vehicleService.getById(vehicleId));
    }

    @PostMapping("/{vehicleId}/pdi")
    public ApiResponse<VehicleUnit> markPdi(@PathVariable long vehicleId,
                                            @RequestParam String status) {
        return ApiResponse.ok(vehicleService.markPdi(vehicleId, status));
    }

    @PostMapping("/{vehicleId}/damage")
    public ApiResponse<VehicleUnit> markDamage(@PathVariable long vehicleId,
                                               @RequestParam String status) {
        return ApiResponse.ok(vehicleService.markDamage(vehicleId, status));
    }

    @PostMapping("/{vehicleId}/certificate/redeem")
    public ApiResponse<VehicleUnit> redeemCertificate(@PathVariable long vehicleId) {
        return ApiResponse.ok(vehicleService.redeemCertificate(vehicleId));
    }

    @PostMapping("/{vehicleId}/certificate/handover")
    public ApiResponse<VehicleUnit> handoverCertificate(@PathVariable long vehicleId) {
        return ApiResponse.ok(vehicleService.handoverCertificate(vehicleId));
    }
}
