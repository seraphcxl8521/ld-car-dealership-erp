package com.ld.cardealer.iam.api;

import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.iam.application.AuthService;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public ApiResponse<Map<String, String>> login(@RequestBody AuthService.LoginRequest request) {
        String token = authService.login(request);
        return ApiResponse.ok(Map.of("token", token));
    }

    @GetMapping("/me")
    public ApiResponse<AuthService.SessionUser> me() {
        return ApiResponse.ok(authService.sessionUser(TenantContext.require()));
    }

    @PutMapping("/store")
    public ApiResponse<AuthService.SessionUser> switchStore(
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
            @RequestParam long storeId) {
        TenantContext.CurrentUser current = TenantContext.require();
        TenantContext.CurrentUser switched = authService.switchStore(current, storeId);
        authService.updateSessionStore(authorization.substring(7), storeId);
        TenantContext.set(switched);
        return ApiResponse.ok(authService.sessionUser(TenantContext.require()));
    }
}
