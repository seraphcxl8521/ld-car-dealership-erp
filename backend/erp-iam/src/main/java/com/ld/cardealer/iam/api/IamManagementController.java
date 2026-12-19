package com.ld.cardealer.iam.api;

import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.iam.application.IamManagementService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/iam")
public class IamManagementController {

    private final IamManagementService iamManagementService;

    public IamManagementController(IamManagementService iamManagementService) {
        this.iamManagementService = iamManagementService;
    }

    @GetMapping("/users")
    public ApiResponse<List<Map<String, Object>>> users() {
        return ApiResponse.ok(iamManagementService.listUsers());
    }

    @GetMapping("/roles")
    public ApiResponse<List<Map<String, Object>>> roles() {
        return ApiResponse.ok(iamManagementService.listRoles());
    }

    @GetMapping("/stores")
    public ApiResponse<List<Map<String, Object>>> stores() {
        return ApiResponse.ok(iamManagementService.listStores());
    }

    @PostMapping("/users/{userId}/status")
    public ApiResponse<Map<String, Object>> updateStatus(@PathVariable long userId,
                                                         @RequestBody Map<String, String> body) {
        return ApiResponse.ok(iamManagementService.updateStatus(userId, body.get("status")));
    }

    @PutMapping("/users/{userId}/roles")
    public ApiResponse<Map<String, Object>> assignRoles(@PathVariable long userId,
                                                        @RequestBody RoleAssignmentRequest request) {
        return ApiResponse.ok(iamManagementService.assignRoles(userId, request.roleIds(),
                request.scopeStoreId()));
    }

    @PostMapping("/users/{userId}/kick-out")
    public ApiResponse<Map<String, Object>> kickOut(@PathVariable long userId) {
        return ApiResponse.ok(iamManagementService.kickOut(userId));
    }

    @GetMapping("/stores/{storeId}/brands")
    public ApiResponse<Map<String, Object>> storeBrands(@PathVariable long storeId) {
        return ApiResponse.ok(iamManagementService.storeBrandAuthorization(storeId));
    }

    @PutMapping("/stores/{storeId}/brands")
    public ApiResponse<Map<String, Object>> configureStoreBrands(
            @PathVariable long storeId, @RequestBody StoreBrandsRequest request) {
        return ApiResponse.ok(iamManagementService.configureStoreBrands(storeId, request.grants()));
    }

    public record RoleAssignmentRequest(List<Long> roleIds, Long scopeStoreId) {
    }

    public record StoreBrandsRequest(List<IamManagementService.StoreBrandGrant> grants) {
    }
}
