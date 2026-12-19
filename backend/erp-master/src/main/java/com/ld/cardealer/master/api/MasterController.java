package com.ld.cardealer.master.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.privacy.PiiMasking;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.master.domain.Customer;
import com.ld.cardealer.master.domain.CustomerVehicle;
import com.ld.cardealer.master.domain.Supplier;
import com.ld.cardealer.master.domain.VehicleSku;
import com.ld.cardealer.master.infrastructure.CustomerMapper;
import com.ld.cardealer.master.infrastructure.CustomerVehicleMapper;
import com.ld.cardealer.master.infrastructure.VehicleSkuMapper;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/master")
public class MasterController {

    private final VehicleSkuMapper vehicleSkuMapper;
    private final CustomerMapper customerMapper;
    private final CustomerVehicleMapper customerVehicleMapper;
    private final SupplierFacade supplierFacade;
    private final CustomerFacade customerFacade;
    private final AuditService auditService;
    private final JdbcTemplate jdbcTemplate;

    public MasterController(VehicleSkuMapper vehicleSkuMapper, CustomerMapper customerMapper,
                            CustomerVehicleMapper customerVehicleMapper,
                            SupplierFacade supplierFacade, CustomerFacade customerFacade,
                            AuditService auditService,
                            JdbcTemplate jdbcTemplate) {
        this.vehicleSkuMapper = vehicleSkuMapper;
        this.customerMapper = customerMapper;
        this.customerVehicleMapper = customerVehicleMapper;
        this.supplierFacade = supplierFacade;
        this.customerFacade = customerFacade;
        this.auditService = auditService;
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping("/vehicle-skus")
    public ApiResponse<List<VehicleSku>> vehicleSkus() {
        return ApiResponse.ok(vehicleSkuMapper.selectList(
                new LambdaQueryWrapper<VehicleSku>().orderByAsc(VehicleSku::getId)));
    }

    @GetMapping("/customers")
    public ApiResponse<List<Customer>> customers() {
        List<Customer> customers = customerMapper.selectList(
                new LambdaQueryWrapper<Customer>().orderByAsc(Customer::getId));
        for (Customer customer : customers) {
            customerFacade.decryptPii(customer);
            customer.setMobile(PiiMasking.maskMobile(customer.getMobile()));
            customer.setIdCardNo(PiiMasking.maskIdCard(customer.getIdCardNo()));
        }
        return ApiResponse.ok(customers);
    }

    @PostMapping("/customers")
    public ApiResponse<Customer> createCustomer(@RequestBody CustomerRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "STORE_GM", "SALES_MANAGER", "SALES_CONSULTANT")) {
            throw BizException.forbidden("Current role cannot create customers");
        }
        Customer customer = customerFacade.create(request.customerName(), request.mobile(),
                request.idCardNo(), request.customerType(), request.birthday());
        auditService.record("WRITE", "CUSTOMER_CREATED", "CUSTOMER", customer.getId(),
                customer.getCustomerNo(), null, "Customer created", "SUCCESS");
        return ApiResponse.ok(masked(customer));
    }

    @PutMapping("/customers/{id}")
    public ApiResponse<Customer> updateCustomer(@PathVariable long id,
                                                @RequestBody CustomerRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (!current.hasAnyRole("GROUP_ADMIN", "STORE_GM", "SALES_MANAGER", "SALES_CONSULTANT")) {
            throw BizException.forbidden("Current role cannot update customers");
        }
        Customer customer = customerFacade.update(id, request.customerName(), request.mobile(),
                request.idCardNo(), request.customerType(), request.birthday());
        auditService.record("WRITE", "CUSTOMER_UPDATED", "CUSTOMER", customer.getId(),
                customer.getCustomerNo(), null, "Customer updated", "SUCCESS");
        return ApiResponse.ok(masked(customer));
    }

    public record CustomerRequest(String customerName, String mobile, String idCardNo,
                                  String customerType, LocalDate birthday) {
    }

    private Customer masked(Customer customer) {
        customer.setMobile(PiiMasking.maskMobile(customer.getMobile()));
        customer.setIdCardNo(PiiMasking.maskIdCard(customer.getIdCardNo()));
        return customer;
    }

    @GetMapping("/customers/{id}/pii")
    public ApiResponse<Customer> customerPii(@PathVariable long id) {
        TenantContext.CurrentUser current = TenantContext.require();
        Customer customer = customerMapper.selectById(id);
        if (customer == null || !customer.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Customer not found");
        }
        if (!canRevealPii(current, customer)) {
            throw BizException.forbidden("Current role cannot reveal customer PII");
        }
        customerFacade.decryptPii(customer);
        auditService.record("SENSITIVE_READ", "CUSTOMER_PII_REVEALED", "CUSTOMER", customer.getId(),
                customer.getCustomerNo(), null, "Customer PII revealed", "SUCCESS");
        return ApiResponse.ok(customer);
    }

    private boolean canRevealPii(TenantContext.CurrentUser current, Customer customer) {
        if (current.hasAnyRole("GROUP_ADMIN", "STORE_GM", "STORE_FINANCE",
                "GROUP_FINANCE", "SALES_MANAGER")) {
            return true;
        }
        if (!current.hasRole("SALES_CONSULTANT")) {
            return false;
        }
        Long owned = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM crm_lead
                WHERE tenant_id = ? AND customer_id = ? AND owner_user_id = ?
                """, Long.class, current.tenantId(), customer.getId(), current.userId());
        return owned != null && owned > 0;
    }

    @GetMapping("/customer-vehicles/{vin}")
    public ApiResponse<CustomerVehicle> customerVehicleByVin(@PathVariable String vin) {
        CustomerVehicle vehicle = customerVehicleMapper.selectOne(
                new LambdaQueryWrapper<CustomerVehicle>().eq(CustomerVehicle::getVin, vin));
        return ApiResponse.ok(vehicle);
    }

    @GetMapping("/suppliers")
    public ApiResponse<List<Supplier>> suppliers(@RequestParam(required = false) String status) {
        return ApiResponse.ok(supplierFacade.list(status));
    }

    @PostMapping("/suppliers")
    public ApiResponse<Supplier> createSupplier(@RequestBody SupplierFacade.SupplierRequest request) {
        return ApiResponse.ok(supplierFacade.create(request));
    }

    @PutMapping("/suppliers/{id}")
    public ApiResponse<Supplier> updateSupplier(@PathVariable long id,
                                                @RequestBody SupplierFacade.SupplierRequest request) {
        return ApiResponse.ok(supplierFacade.update(id, request));
    }
}
