package com.ld.cardealer.iam.api;

import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.iam.application.AuthService;
import com.ld.cardealer.infra.audit.AuditFieldDiff;
import com.ld.cardealer.infra.audit.AuditService;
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

import java.util.List;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final AuditService auditService;

    public AuthController(AuthService authService, AuditService auditService) {
        this.authService = authService;
        this.auditService = auditService;
    }

    @PostMapping("/login")
    public ApiResponse<AuthService.LoginResponse> login(@RequestBody AuthService.LoginRequest request) {
        return ApiResponse.ok(authService.login(request));
    }

    @PostMapping("/refresh")
    public ApiResponse<AuthService.LoginResponse> refresh(@RequestBody AuthService.RefreshRequest request) {
        return ApiResponse.ok(authService.refresh(request.refreshToken()));
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        TenantContext.CurrentUser current = TenantContext.require();
        authService.logout(authorization.substring(7));
        auditService.record("AUTH", "AUTH_LOGOUT", "AUTH", current.userId(), null, null,
                "Logout succeeded; session revoked", "SUCCESS", "NORMAL", null);
        return ApiResponse.ok(null);
    }

    @PostMapping("/change-password")
    public ApiResponse<Void> changePassword(@RequestBody AuthService.ChangePasswordRequest request) {
        authService.changePassword(TenantContext.require(), request);
        return ApiResponse.ok(null);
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
        auditService.record("AUTH", "AUTH_SWITCH_STORE", "STORE", storeId, null, null,
                "Switched store from " + current.currentStoreId() + " to " + storeId,
                "SUCCESS", "NORMAL",
                List.of(AuditFieldDiff.of("storeId", "切换门店", current.currentStoreId(), storeId)));
        return ApiResponse.ok(authService.sessionUser(TenantContext.require()));
    }
}
