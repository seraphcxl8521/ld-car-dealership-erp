package com.ld.cardealer.platform.api;

import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.platform.application.SupportGrantService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/support-grants")
public class SupportGrantController {

    private final SupportGrantService supportGrantService;

    public SupportGrantController(SupportGrantService supportGrantService) {
        this.supportGrantService = supportGrantService;
    }

    @GetMapping
    public ApiResponse<List<SupportGrantService.GrantView>> list() {
        return ApiResponse.ok(supportGrantService.listForCurrentTenant());
    }

    @PostMapping
    public ApiResponse<SupportGrantService.GrantView> create(
            @RequestBody SupportGrantService.CreateGrantRequest request) {
        return ApiResponse.ok(supportGrantService.createForCurrentTenant(request));
    }

    @PostMapping("/{grantId}/revoke")
    public ApiResponse<SupportGrantService.GrantView> revoke(@PathVariable long grantId) {
        return ApiResponse.ok(supportGrantService.revokeForCurrentTenant(grantId));
    }

    @GetMapping("/audits")
    public ApiResponse<List<Map<String, Object>>> audits() {
        return ApiResponse.ok(supportGrantService.supportAuditsForCurrentTenant());
    }
}
