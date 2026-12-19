package com.ld.cardealer.master.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ld.cardealer.common.ApiResponse;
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

import java.util.List;

@RestController
@RequestMapping("/api/master")
public class MasterController {

    private final VehicleSkuMapper vehicleSkuMapper;
    private final CustomerMapper customerMapper;
    private final CustomerVehicleMapper customerVehicleMapper;
    private final SupplierFacade supplierFacade;

    public MasterController(VehicleSkuMapper vehicleSkuMapper, CustomerMapper customerMapper,
                            CustomerVehicleMapper customerVehicleMapper,
                            SupplierFacade supplierFacade) {
        this.vehicleSkuMapper = vehicleSkuMapper;
        this.customerMapper = customerMapper;
        this.customerVehicleMapper = customerVehicleMapper;
        this.supplierFacade = supplierFacade;
    }

    @GetMapping("/vehicle-skus")
    public ApiResponse<List<VehicleSku>> vehicleSkus() {
        return ApiResponse.ok(vehicleSkuMapper.selectList(
                new LambdaQueryWrapper<VehicleSku>().orderByAsc(VehicleSku::getId)));
    }

    @GetMapping("/customers")
    public ApiResponse<List<Customer>> customers() {
        return ApiResponse.ok(customerMapper.selectList(
                new LambdaQueryWrapper<Customer>().orderByAsc(Customer::getId)));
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
