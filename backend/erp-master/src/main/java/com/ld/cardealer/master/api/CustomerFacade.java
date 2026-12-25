package com.ld.cardealer.master.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.privacy.PiiCryptoService;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.master.domain.Customer;
import com.ld.cardealer.master.infrastructure.CustomerMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

@Service
public class CustomerFacade {

    private final CustomerMapper customerMapper;
    private final PiiCryptoService piiCryptoService;

    public CustomerFacade(CustomerMapper customerMapper, PiiCryptoService piiCryptoService) {
        this.customerMapper = customerMapper;
        this.piiCryptoService = piiCryptoService;
    }

    public Customer requireCustomer(long customerId) {
        TenantContext.CurrentUser current = TenantContext.require();
        Customer customer = customerMapper.selectById(customerId);
        if (customer == null || !customer.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Customer not found");
        }
        return customer;
    }

    public Customer decryptPii(Customer customer) {
        if (customer == null) {
            return null;
        }
        customer.setMobile(piiCryptoService.decrypt(customer.getMobile()));
        customer.setIdCardNo(piiCryptoService.decrypt(customer.getIdCardNo()));
        return customer;
    }

    public List<Customer> findByMobile(long tenantId, String mobile) {
        if (mobile == null || mobile.isBlank()) {
            return List.of();
        }
        String normalized = mobile.trim();
        String hash = piiCryptoService.hmacHash(normalized);
        return customerMapper.selectList(new LambdaQueryWrapper<Customer>()
                .eq(Customer::getTenantId, tenantId)
                .and(wrapper -> wrapper
                        .eq(Customer::getMobileHash, hash)
                        .or()
                        .eq(Customer::getMobile, normalized)));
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
            return decryptPii(requireCustomer(customer.getId()));
        }
        Customer customer = new Customer();
        long id = IdWorker.getId();
        customer.setId(id);
        customer.setTenantId(current.tenantId());
        customer.setCustomerNo("CUS-" + id);
        customer.setCustomerName(customerName == null || customerName.isBlank() ? "客户" : customerName.trim());
        customer.setMobile(piiCryptoService.encrypt(normalizedMobile));
        customer.setMobileHash(piiCryptoService.hmacHash(normalizedMobile));
        customer.setCustomerType("INDIVIDUAL");
        customer.setSourceStoreId(sourceStoreId);
        customer.setFirstChannelId(channelId);
        customer.setFirstCampaignId(campaignId);
        customer.setReferrerCustomerId(referrerCustomerId);
        customer.setDoNotDisturb(false);
        customer.setCreatedAt(LocalDateTime.now());
        customerMapper.insert(customer);
        return decryptPii(customer);
    }

    public Customer create(String customerName, String mobile, String idCardNo, String customerType,
                           LocalDate birthday) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (mobile == null || mobile.isBlank()) {
            throw BizException.badRequest("mobile is required");
        }
        String normalizedMobile = mobile.trim();
        List<Customer> existing = findByMobile(current.tenantId(), normalizedMobile);
        if (!existing.isEmpty()) {
            throw BizException.conflict("Customer mobile already exists");
        }
        Customer customer = new Customer();
        long id = IdWorker.getId();
        customer.setId(id);
        customer.setTenantId(current.tenantId());
        customer.setCustomerNo("CUS-" + id);
        customer.setCustomerName(customerName == null || customerName.isBlank() ? "客户" : customerName.trim());
        customer.setMobile(piiCryptoService.encrypt(normalizedMobile));
        customer.setMobileHash(piiCryptoService.hmacHash(normalizedMobile));
        String normalizedIdCard = idCardNo == null || idCardNo.isBlank() ? null : idCardNo.trim();
        customer.setIdCardNo(piiCryptoService.encrypt(normalizedIdCard));
        customer.setIdCardHash(piiCryptoService.hmacHash(normalizedIdCard));
        customer.setCustomerType(customerType == null || customerType.isBlank()
                ? "INDIVIDUAL" : customerType.trim());
        customer.setBirthday(birthday);
        customer.setDoNotDisturb(false);
        customer.setCreatedAt(LocalDateTime.now());
        customerMapper.insert(customer);
        return decryptPii(customer);
    }

    public Customer update(long customerId, String customerName, String mobile, String idCardNo,
                           String customerType, LocalDate birthday) {
        Customer customer = requireCustomer(customerId);
        boolean changed = false;
        if (customerName != null && !customerName.isBlank()
                && !customerName.trim().equals(customer.getCustomerName())) {
            customer.setCustomerName(customerName.trim());
            changed = true;
        }
        if (mobile != null && !mobile.isBlank()) {
            String normalized = mobile.trim();
            if (!piiCryptoService.isEncrypted(normalized)) {
                List<Customer> existing = findByMobile(customer.getTenantId(), normalized);
                if (existing.stream().anyMatch(item -> !item.getId().equals(customerId))) {
                    throw BizException.conflict("Customer mobile already exists");
                }
                customer.setMobile(piiCryptoService.encrypt(normalized));
                customer.setMobileHash(piiCryptoService.hmacHash(normalized));
                changed = true;
            }
        }
        if (idCardNo != null) {
            String normalized = idCardNo.isBlank() ? null : idCardNo.trim();
            if (!piiCryptoService.isEncrypted(normalized)) {
                customer.setIdCardNo(piiCryptoService.encrypt(normalized));
                customer.setIdCardHash(piiCryptoService.hmacHash(normalized));
                changed = true;
            }
        }
        if (customerType != null && !customerType.isBlank()
                && !customerType.trim().equals(customer.getCustomerType())) {
            customer.setCustomerType(customerType.trim());
            changed = true;
        }
        if (birthday != null && !birthday.equals(customer.getBirthday())) {
            customer.setBirthday(birthday);
            changed = true;
        }
        if (changed) {
            customerMapper.updateById(customer);
        }
        return decryptPii(requireCustomer(customerId));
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

    public List<Long> findIdsByKeyword(long tenantId, String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return List.of();
        }
        String k = keyword.trim();
        return customerMapper.selectList(new LambdaQueryWrapper<Customer>()
                        .select(Customer::getId)
                        .eq(Customer::getTenantId, tenantId)
                        .and(w -> w.like(Customer::getCustomerName, k)
                                .or().like(Customer::getCustomerNo, k)))
                .stream()
                .map(Customer::getId)
                .toList();
    }

    public List<Customer> findByIds(long tenantId, Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return customerMapper.selectList(new LambdaQueryWrapper<Customer>()
                .eq(Customer::getTenantId, tenantId)
                .in(Customer::getId, ids));
    }
}
