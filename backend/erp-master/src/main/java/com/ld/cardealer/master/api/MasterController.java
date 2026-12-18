package com.ld.cardealer.master.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.master.domain.Customer;
import com.ld.cardealer.master.domain.CustomerVehicle;
import com.ld.cardealer.master.domain.VehicleModel;
import com.ld.cardealer.master.infrastructure.CustomerMapper;
import com.ld.cardealer.master.infrastructure.CustomerVehicleMapper;
import com.ld.cardealer.master.infrastructure.VehicleModelMapper;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/master")
public class MasterController {

    private final VehicleModelMapper vehicleModelMapper;
    private final CustomerMapper customerMapper;
    private final CustomerVehicleMapper customerVehicleMapper;

    public MasterController(VehicleModelMapper vehicleModelMapper, CustomerMapper customerMapper,
                            CustomerVehicleMapper customerVehicleMapper) {
        this.vehicleModelMapper = vehicleModelMapper;
        this.customerMapper = customerMapper;
        this.customerVehicleMapper = customerVehicleMapper;
    }

    @GetMapping("/vehicle-models")
    public ApiResponse<List<VehicleModel>> models() {
        return ApiResponse.ok(vehicleModelMapper.selectList(
                new LambdaQueryWrapper<VehicleModel>().orderByAsc(VehicleModel::getId)));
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
}
