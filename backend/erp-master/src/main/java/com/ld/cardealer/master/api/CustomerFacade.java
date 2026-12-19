package com.ld.cardealer.master.api;

import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.master.domain.Customer;
import com.ld.cardealer.master.infrastructure.CustomerMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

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

    public List<Customer> findByMobile(long tenantId, String mobile) {
        return customerMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Customer>()
                .eq(Customer::getTenantId, tenantId)
                .eq(Customer::getMobile, mobile));
    }

    public Customer requireOrCreateByMobile(String customerName, String mobile, Long sourceStoreId,
                                            Long channelId, Long campaignId, Long referrerCustomerId) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (mobile == null || mobile.isBlank()) {
            throw BizException.badRequest("mobile is required");
        }
        String normalizedMobile = mobile.trim();
        List<Customer> existing = findByMobile(current.tenantId(), normalizedMobile);
        if (!existing.isEmpty()) {
            Customer customer = existing.getFirst();
            updateFirstTouchIfBlank(customer, sourceStoreId, channelId, campaignId, referrerCustomerId);
            return requireCustomer(customer.getId());
        }
        Customer customer = new Customer();
        long id = com.baomidou.mybatisplus.core.toolkit.IdWorker.getId();
        customer.setId(id);
        customer.setTenantId(current.tenantId());
        customer.setCustomerNo("CUS-" + id);
        customer.setCustomerName(customerName == null || customerName.isBlank() ? "客户" : customerName.trim());
        customer.setMobile(normalizedMobile);
        customer.setCustomerType("INDIVIDUAL");
        customer.setSourceStoreId(sourceStoreId);
        customer.setFirstChannelId(channelId);
        customer.setFirstCampaignId(campaignId);
        customer.setReferrerCustomerId(referrerCustomerId);
        customer.setDoNotDisturb(false);
        customer.setCreatedAt(LocalDateTime.now());
        customerMapper.insert(customer);
        return customer;
    }

    public void updateFirstTouchIfBlank(Customer customer, Long sourceStoreId, Long channelId,
                                        Long campaignId, Long referrerCustomerId) {
        boolean changed = false;
        if (customer.getSourceStoreId() == null && sourceStoreId != null) {
            customer.setSourceStoreId(sourceStoreId);
            changed = true;
        }
        if (customer.getFirstChannelId() == null && channelId != null) {
            customer.setFirstChannelId(channelId);
            changed = true;
        }
        if (customer.getFirstCampaignId() == null && campaignId != null) {
            customer.setFirstCampaignId(campaignId);
            changed = true;
        }
        if (customer.getReferrerCustomerId() == null && referrerCustomerId != null) {
            customer.setReferrerCustomerId(referrerCustomerId);
            changed = true;
        }
        if (changed) {
            customerMapper.updateById(customer);
        }
    }

    public void setDoNotDisturb(long customerId, boolean value) {
        Customer customer = requireCustomer(customerId);
        customer.setDoNotDisturb(value);
        customerMapper.updateById(customer);
    }

    public void updateServiceProfile(long customerId, LocalDate birthday, String customerName) {
        Customer customer = requireCustomer(customerId);
        boolean changed = false;
        if (birthday != null && !birthday.equals(customer.getBirthday())) {
            customer.setBirthday(birthday);
            changed = true;
        }
        if (customerName != null && !customerName.isBlank()
                && !customerName.equals(customer.getCustomerName())) {
            customer.setCustomerName(customerName.trim());
            changed = true;
        }
        if (changed) {
            customerMapper.updateById(customer);
        }
    }
}
