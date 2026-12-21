package com.ld.cardealer.hr.api;

import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.hr.application.HrDepartmentService;
import com.ld.cardealer.hr.application.HrEmployeeService;
import com.ld.cardealer.hr.domain.HrDepartment;
import com.ld.cardealer.hr.domain.HrEmployee;
import com.ld.cardealer.infra.port.HrIamLookup;
import com.ld.cardealer.infra.tenant.TenantContext;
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
@RequestMapping("/api/hr")
public class HrOrgController {

    private final HrDepartmentService departmentService;
    private final HrEmployeeService employeeService;
    private final HrIamLookup iamLookup;

    public HrOrgController(HrDepartmentService departmentService, HrEmployeeService employeeService,
                           HrIamLookup iamLookup) {
        this.departmentService = departmentService;
        this.employeeService = employeeService;
        this.iamLookup = iamLookup;
    }

    @GetMapping("/departments/tree")
    public ApiResponse<List<Map<String, Object>>> departmentTree() {
        return ApiResponse.ok(departmentService.tree());
    }

    @GetMapping("/departments")
    public ApiResponse<List<HrDepartment>> departments() {
        return ApiResponse.ok(departmentService.listFlat());
    }

    @PostMapping("/departments")
    public ApiResponse<HrDepartment> createDepartment(@RequestBody HrDepartmentService.DepartmentRequest request) {
        return ApiResponse.ok(departmentService.create(request));
    }

    @PutMapping("/departments/{id}")
    public ApiResponse<HrDepartment> updateDepartment(@PathVariable long id,
                                                      @RequestBody HrDepartmentService.DepartmentRequest request) {
        return ApiResponse.ok(departmentService.update(id, request));
    }

    @DeleteMapping("/departments/{id}")
    public ApiResponse<Void> deleteDepartment(@PathVariable long id) {
        departmentService.delete(id);
        return ApiResponse.ok(null);
    }

    @GetMapping("/employees")
    public ApiResponse<List<HrEmployee>> employees(@RequestParam(required = false) Long departmentId,
                                                   @RequestParam(required = false) Long storeId,
                                                   @RequestParam(required = false) String status) {
        return ApiResponse.ok(employeeService.list(departmentId, storeId, status));
    }

    @GetMapping("/employees/{id}")
    public ApiResponse<HrEmployee> employee(@PathVariable long id) {
        return ApiResponse.ok(employeeService.detail(id));
    }

    @PostMapping("/employees")
    public ApiResponse<HrEmployee> createEmployee(@RequestBody HrEmployeeService.EmployeeRequest request) {
        return ApiResponse.ok(employeeService.create(request));
    }

    @PutMapping("/employees/{id}")
    public ApiResponse<HrEmployee> updateEmployee(@PathVariable long id,
                                                  @RequestBody HrEmployeeService.EmployeeRequest request) {
        return ApiResponse.ok(employeeService.update(id, request));
    }

    @PostMapping("/employees/{id}/transfer")
    public ApiResponse<HrEmployee> transfer(@PathVariable long id,
                                            @RequestBody HrEmployeeService.TransferRequest request) {
        return ApiResponse.ok(employeeService.transfer(id, request));
    }

    @PostMapping("/employees/{id}/bind-account")
    public ApiResponse<HrEmployee> bindAccount(@PathVariable long id,
                                               @RequestBody HrEmployeeService.BindAccountRequest request) {
        return ApiResponse.ok(employeeService.bindAccount(id, request));
    }

    @PostMapping("/employees/{id}/resign")
    public ApiResponse<HrEmployee> resign(@PathVariable long id) {
        return ApiResponse.ok(employeeService.resign(id));
    }

    @GetMapping("/stores")
    public ApiResponse<List<HrIamLookup.StoreInfo>> stores() {
        return ApiResponse.ok(iamLookup.stores(TenantContext.tenantId()));
    }

    @GetMapping("/users")
    public ApiResponse<List<HrIamLookup.UserInfo>> users(@RequestParam(required = false) Long storeId) {
        return ApiResponse.ok(iamLookup.users(TenantContext.tenantId(), storeId));
    }
}
