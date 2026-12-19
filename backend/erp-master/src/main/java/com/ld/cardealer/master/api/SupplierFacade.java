package com.ld.cardealer.master.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.master.domain.Supplier;
import com.ld.cardealer.master.infrastructure.SupplierMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class SupplierFacade {

    public record SupplierRequest(String supplierCode, String supplierName, String status) {
    }

    private final SupplierMapper supplierMapper;
    private final AuditService auditService;

    public SupplierFacade(SupplierMapper supplierMapper, AuditService auditService) {
        this.supplierMapper = supplierMapper;
        this.auditService = auditService;
    }

    public List<Supplier> list(String status) {
        TenantContext.CurrentUser current = TenantContext.require();
        LambdaQueryWrapper<Supplier> query = new LambdaQueryWrapper<Supplier>()
                .eq(Supplier::getTenantId, current.tenantId())
                .orderByAsc(Supplier::getSupplierCode);
        if (status != null && !status.isBlank()) {
            query.eq(Supplier::getStatus, normalizeStatus(status));
        }
        return supplierMapper.selectList(query);
    }

    public Supplier requireActive(long tenantId, long supplierId) {
        Supplier supplier = supplierMapper.selectById(supplierId);
        if (supplier == null || !supplier.getTenantId().equals(tenantId)) {
            throw BizException.notFound("Supplier not found");
        }
        if (!"ACTIVE".equals(supplier.getStatus())) {
            throw BizException.conflict("Supplier is not ACTIVE");
        }
        return supplier;
    }

    @Transactional
    public Supplier create(SupplierRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireAdmin(current);
        String code = requireText(request.supplierCode(), "supplierCode");
        String name = requireText(request.supplierName(), "supplierName");
        String status = normalizeStatus(request.status() == null ? "ACTIVE" : request.status());
        Long existing = supplierMapper.selectCount(new LambdaQueryWrapper<Supplier>()
                .eq(Supplier::getTenantId, current.tenantId())
                .eq(Supplier::getSupplierCode, code));
        if (existing != null && existing > 0) {
            throw BizException.conflict("Supplier code already exists");
        }
        Supplier supplier = new Supplier();
        supplier.setId(IdWorker.getId());
        supplier.setTenantId(current.tenantId());
        supplier.setSupplierCode(code);
        supplier.setSupplierName(name);
        supplier.setStatus(status);
        supplier.setCreatedAt(LocalDateTime.now());
        supplier.setUpdatedAt(LocalDateTime.now());
        supplierMapper.insert(supplier);
        auditService.record("WRITE", "SUPPLIER_CREATED", "SUPPLIER", supplier.getId(),
                supplier.getSupplierCode(), null, "Supplier created: " + supplier.getSupplierName(), "SUCCESS");
        return supplier;
    }

    @Transactional
    public Supplier update(long id, SupplierRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        requireAdmin(current);
        Supplier supplier = supplierMapper.selectById(id);
        if (supplier == null || !supplier.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Supplier not found");
        }
        String code = requireText(request.supplierCode(), "supplierCode");
        String name = requireText(request.supplierName(), "supplierName");
        String status = normalizeStatus(request.status() == null ? supplier.getStatus() : request.status());
        Long existing = supplierMapper.selectCount(new LambdaQueryWrapper<Supplier>()
                .eq(Supplier::getTenantId, current.tenantId())
                .eq(Supplier::getSupplierCode, code)
                .ne(Supplier::getId, id));
        if (existing != null && existing > 0) {
            throw BizException.conflict("Supplier code already exists");
        }
        supplier.setSupplierCode(code);
        supplier.setSupplierName(name);
        supplier.setStatus(status);
        supplier.setUpdatedAt(LocalDateTime.now());
        supplierMapper.updateById(supplier);
        auditService.record("WRITE", "SUPPLIER_UPDATED", "SUPPLIER", supplier.getId(),
                supplier.getSupplierCode(), null, "Supplier updated: " + supplier.getSupplierName(), "SUCCESS");
        return supplier;
    }

    private void requireAdmin(TenantContext.CurrentUser current) {
        if (!current.hasRole("GROUP_ADMIN")) {
            throw BizException.forbidden("Current role cannot manage suppliers");
        }
    }

    private String normalizeStatus(String raw) {
        if (!"ACTIVE".equals(raw) && !"INACTIVE".equals(raw)) {
            throw BizException.badRequest("Supplier status must be ACTIVE or INACTIVE");
        }
        return raw;
    }

    private String requireText(String raw, String field) {
        if (raw == null || raw.isBlank()) {
            throw BizException.badRequest(field + " is required");
        }
        return raw.trim();
    }
}
