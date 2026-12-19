package com.ld.cardealer.master.api;

import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.master.domain.Customer;
import com.ld.cardealer.master.infrastructure.CustomerMapper;
import org.springframework.stereotype.Service;

@Service
public class CustomerFacade {

    private final CustomerMapper customerMapper;

    public CustomerFacade(CustomerMapper customerMapper) {
        this.customerMapper = customerMapper;
    }

    public Customer requireCustomer(long customerId) {
        TenantContext.CurrentUser current = TenantContext.require();
        Customer customer = customerMapper.selectById(customerId);
        if (customer == null || !customer.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Customer not found");
        }
        return customer;
    }
}
