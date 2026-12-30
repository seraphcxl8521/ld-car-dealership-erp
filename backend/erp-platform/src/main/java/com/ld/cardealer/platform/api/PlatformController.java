package com.ld.cardealer.platform.api;

import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.platform.application.PlatformAuthService;
import com.ld.cardealer.platform.application.PlatformPlanService;
import com.ld.cardealer.platform.application.PlatformTenantService;
import com.ld.cardealer.platform.application.SupportGrantService;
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
@RequestMapping("/api/platform")
public class PlatformController {

    private final PlatformAuthService authService;
    private final PlatformTenantService tenantService;
    private final PlatformPlanService planService;
    private final SupportGrantService supportGrantService;

    public PlatformController(PlatformAuthService authService, PlatformTenantService tenantService,
                              PlatformPlanService planService, SupportGrantService supportGrantService) {
        this.authService = authService;
        this.tenantService = tenantService;
        this.planService = planService;
        this.supportGrantService = supportGrantService;
    }

    @PostMapping("/auth/login")
    public ApiResponse<Map<String, String>> login(@RequestBody PlatformAuthService.LoginRequest request) {
        return ApiResponse.ok(Map.of("token", authService.login(request)));
    }

    @GetMapping("/auth/me")
    public ApiResponse<PlatformAuthService.PlatformSessionUser> me() {
        return ApiResponse.ok(authService.me());
    }

    @PostMapping("/auth/change-password")
    public ApiResponse<Void> changePassword(@RequestBody PlatformAuthService.ChangePasswordRequest request) {
        authService.changePassword(request);
        return ApiResponse.ok(null);
    }

    @GetMapping("/tenants")
    public ApiResponse<List<PlatformTenantService.TenantRow>> tenants() {
        return ApiResponse.ok(tenantService.list());
    }

    @PostMapping("/tenants")
    public ApiResponse<PlatformTenantService.TenantRow> createTenant(
            @RequestBody PlatformTenantService.CreateTenantRequest request) {
        return ApiResponse.ok(tenantService.create(request));
    }

    @GetMapping("/tenants/{tenantId}")
    public ApiResponse<PlatformTenantService.TenantDetail> tenantDetail(@PathVariable long tenantId) {
        return ApiResponse.ok(tenantService.detail(tenantId));
    }

    @PutMapping("/tenants/{tenantId}")
    public ApiResponse<PlatformTenantService.TenantRow> updateTenant(
            @PathVariable long tenantId,
            @RequestBody PlatformTenantService.UpdateTenantRequest request) {
        return ApiResponse.ok(tenantService.update(tenantId, request));
    }

    @PostMapping("/tenants/{tenantId}/suspend")
    public ApiResponse<PlatformTenantService.TenantRow> suspend(@PathVariable long tenantId) {
        return ApiResponse.ok(tenantService.suspend(tenantId));
    }

    @PostMapping("/tenants/{tenantId}/resume")
    public ApiResponse<PlatformTenantService.TenantRow> resume(@PathVariable long tenantId) {
        return ApiResponse.ok(tenantService.resume(tenantId));
    }

    @GetMapping("/plans")
    public ApiResponse<List<Map<String, Object>>> plans() {
        return ApiResponse.ok(planService.list());
    }

    @PostMapping("/plans")
    public ApiResponse<Map<String, Object>> createPlan(@RequestBody PlatformPlanService.PlanRequest request) {
        return ApiResponse.ok(planService.create(request));
    }

    @PutMapping("/plans/{planId}")
    public ApiResponse<Map<String, Object>> updatePlan(@PathVariable long planId,
                                                       @RequestBody PlatformPlanService.PlanRequest request) {
        return ApiResponse.ok(planService.update(planId, request));
    }

    @GetMapping("/support-grants")
    public ApiResponse<List<SupportGrantService.GrantView>> supportGrants(
            @RequestParam(required = false) Long tenantId) {
        return ApiResponse.ok(supportGrantService.listAll(tenantId));
    }

    @PostMapping("/support-grants/{grantId}/impersonate")
    public ApiResponse<SupportGrantService.ImpersonateResult> impersonate(@PathVariable long grantId) {
        return ApiResponse.ok(supportGrantService.impersonate(grantId));
    }
}
