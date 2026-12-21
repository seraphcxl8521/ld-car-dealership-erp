package com.ld.cardealer.hr.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.hr.domain.HrDepartment;
import com.ld.cardealer.hr.domain.HrEmployee;
import com.ld.cardealer.hr.infrastructure.HrDepartmentMapper;
import com.ld.cardealer.hr.infrastructure.HrEmployeeMapper;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.port.HrIamLookup;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class HrDepartmentService {

    public record DepartmentRequest(Long storeId, Long parentId, String deptCode, String deptName,
                                    Long managerEmployeeId, String extDeptId, Integer sortOrder,
                                    String status) {
    }

    private final HrDepartmentMapper departmentMapper;
    private final HrEmployeeMapper employeeMapper;
    private final HrIamLookup iamLookup;
    private final AuditService auditService;
    private final HrAccessSupport accessSupport;

    public HrDepartmentService(HrDepartmentMapper departmentMapper, HrEmployeeMapper employeeMapper,
                               HrIamLookup iamLookup, AuditService auditService,
                               HrAccessSupport accessSupport) {
        this.departmentMapper = departmentMapper;
        this.employeeMapper = employeeMapper;
        this.iamLookup = iamLookup;
        this.auditService = auditService;
        this.accessSupport = accessSupport;
    }

    public List<Map<String, Object>> tree() {
        TenantContext.CurrentUser current = TenantContext.require();
        List<HrDepartment> departments = departmentMapper.selectList(
                new LambdaQueryWrapper<HrDepartment>()
                        .orderByAsc(HrDepartment::getStoreId)
                        .orderByAsc(HrDepartment::getParentId)
                        .orderByAsc(HrDepartment::getSortOrder)
                        .orderByAsc(HrDepartment::getId));
        Map<Long, Map<String, Object>> nodes = new LinkedHashMap<>();
        for (HrDepartment dept : departments) {
            Map<String, Object> node = new LinkedHashMap<>();
            node.put("id", dept.getId());
            node.put("tenantId", dept.getTenantId());
            node.put("storeId", dept.getStoreId());
            node.put("parentId", dept.getParentId());
            node.put("treePath", dept.getTreePath());
            node.put("deptCode", dept.getDeptCode());
            node.put("deptName", dept.getDeptName());
            node.put("managerEmployeeId", dept.getManagerEmployeeId());
            node.put("extDeptId", dept.getExtDeptId());
            node.put("sortOrder", dept.getSortOrder());
            node.put("status", dept.getStatus());
            node.put("children", new ArrayList<Map<String, Object>>());
            nodes.put(dept.getId(), node);
        }
        List<Map<String, Object>> roots = new ArrayList<>();
        for (HrDepartment dept : departments) {
            Map<String, Object> node = nodes.get(dept.getId());
            if (dept.getParentId() == 0L || !nodes.containsKey(dept.getParentId())) {
                roots.add(node);
            } else {
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> children =
                        (List<Map<String, Object>>) nodes.get(dept.getParentId()).get("children");
                children.add(node);
            }
        }
        return roots;
    }

    public List<HrDepartment> listFlat() {
        return departmentMapper.selectList(new LambdaQueryWrapper<HrDepartment>()
                .orderByAsc(HrDepartment::getStoreId)
                .orderByAsc(HrDepartment::getParentId)
                .orderByAsc(HrDepartment::getSortOrder));
    }

    @Transactional
    public HrDepartment create(DepartmentRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        accessSupport.requireHrManager(current);
        if (request.deptCode() == null || request.deptCode().isBlank()
                || request.deptName() == null || request.deptName().isBlank()) {
            throw BizException.badRequest("deptCode and deptName are required");
        }
        long storeId = request.storeId() == null ? 0L : request.storeId();
        if (storeId != 0L) {
            iamLookup.store(current.tenantId(), storeId);
            accessSupport.requireStoreInScope(current, storeId);
        } else {
            accessSupport.requireHrAdmin(current);
        }
        Long duplicate = departmentMapper.selectCount(new LambdaQueryWrapper<HrDepartment>()
                .eq(HrDepartment::getTenantId, current.tenantId())
                .eq(HrDepartment::getDeptCode, request.deptCode().trim()));
        if (duplicate != null && duplicate > 0) {
            throw BizException.conflict("Department code already exists");
        }
        long parentId = request.parentId() == null ? 0L : request.parentId();
        HrDepartment parent = null;
        if (parentId != 0L) {
            parent = departmentMapper.selectById(parentId);
            if (parent == null || !parent.getTenantId().equals(current.tenantId())) {
                throw BizException.notFound("Parent department not found");
            }
            if (parent.getStoreId() != storeId) {
                throw BizException.conflict("Parent department belongs to a different store");
            }
        }
        long id = IdWorker.getId();
        HrDepartment department = new HrDepartment();
        department.setId(id);
        department.setTenantId(current.tenantId());
        department.setStoreId(storeId);
        department.setParentId(parentId);
        department.setTreePath(parent == null ? "/" + id : parent.getTreePath() + "/" + id);
        department.setDeptCode(request.deptCode().trim());
        department.setDeptName(request.deptName().trim());
        department.setManagerEmployeeId(request.managerEmployeeId());
        department.setExtDeptId(request.extDeptId());
        department.setSortOrder(request.sortOrder() == null ? 0 : request.sortOrder());
        department.setStatus(request.status() == null || request.status().isBlank()
                ? "ACTIVE" : request.status());
        departmentMapper.insert(department);
        auditService.record("WRITE", "HR_DEPARTMENT_CREATED", "HR_DEPARTMENT", id,
                department.getDeptCode(), null, "Department created: " + department.getDeptName(), "SUCCESS");
        return department;
    }

    @Transactional
    public HrDepartment update(long id, DepartmentRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        accessSupport.requireHrManager(current);
        HrDepartment department = requireDepartment(current, id);
        if (department.getStoreId() != 0L) {
            accessSupport.requireStoreInScope(current, department.getStoreId());
        } else {
            accessSupport.requireHrAdmin(current);
        }
        if (request.deptName() != null && !request.deptName().isBlank()) {
            department.setDeptName(request.deptName().trim());
        }
        if (request.managerEmployeeId() != null) {
            department.setManagerEmployeeId(request.managerEmployeeId());
        }
        if (request.extDeptId() != null) {
            department.setExtDeptId(request.extDeptId());
        }
        if (request.sortOrder() != null) {
            department.setSortOrder(request.sortOrder());
        }
        if (request.status() != null && !request.status().isBlank()) {
            department.setStatus(request.status());
        }
        if (request.parentId() != null && !request.parentId().equals(department.getParentId())) {
            long newParentId = request.parentId();
            if (newParentId == id) {
                throw BizException.conflict("Department cannot be its own parent");
            }
            String oldTreePath = department.getTreePath();
            String newTreePath;
            if (newParentId != 0L) {
                HrDepartment parent = requireDepartment(current, newParentId);
                if (parent.getStoreId() != department.getStoreId()) {
                    throw BizException.conflict("Parent department belongs to a different store");
                }
                if (parent.getTreePath().startsWith(department.getTreePath() + "/")
                        || parent.getTreePath().equals(department.getTreePath())) {
                    throw BizException.conflict("Cannot move department under its descendant");
                }
                department.setParentId(newParentId);
                newTreePath = parent.getTreePath() + "/" + id;
            } else {
                department.setParentId(0L);
                newTreePath = "/" + id;
            }
            department.setTreePath(newTreePath);
            if (!newTreePath.equals(oldTreePath)) {
                List<HrDepartment> descendants = departmentMapper.selectList(
                        new LambdaQueryWrapper<HrDepartment>()
                                .eq(HrDepartment::getTenantId, current.tenantId())
                                .likeRight(HrDepartment::getTreePath, oldTreePath + "/"));
                for (HrDepartment descendant : descendants) {
                    descendant.setTreePath(newTreePath + descendant.getTreePath().substring(oldTreePath.length()));
                    departmentMapper.updateById(descendant);
                }
            }
        }
        departmentMapper.updateById(department);
        auditService.record("WRITE", "HR_DEPARTMENT_UPDATED", "HR_DEPARTMENT", id,
                department.getDeptCode(), null, "Department updated: " + department.getDeptName(), "SUCCESS");
        return department;
    }

    @Transactional
    public void delete(long id) {
        TenantContext.CurrentUser current = TenantContext.require();
        accessSupport.requireHrManager(current);
        HrDepartment department = requireDepartment(current, id);
        if (department.getStoreId() != 0L) {
            accessSupport.requireStoreInScope(current, department.getStoreId());
        } else {
            accessSupport.requireHrAdmin(current);
        }
        Long childCount = departmentMapper.selectCount(new LambdaQueryWrapper<HrDepartment>()
                .eq(HrDepartment::getTenantId, current.tenantId())
                .eq(HrDepartment::getParentId, id));
        if (childCount != null && childCount > 0) {
            throw BizException.conflict("Cannot delete department with sub-departments");
        }
        Long activeEmployees = employeeMapper.selectCount(new LambdaQueryWrapper<HrEmployee>()
                .eq(HrEmployee::getTenantId, current.tenantId())
                .eq(HrEmployee::getDepartmentId, id)
                .ne(HrEmployee::getEmploymentStatus, "RESIGNED"));
        if (activeEmployees != null && activeEmployees > 0) {
            throw BizException.conflict("Cannot delete department with active employees");
        }
        departmentMapper.deleteById(id);
        auditService.record("WRITE", "HR_DEPARTMENT_DELETED", "HR_DEPARTMENT", id,
                department.getDeptCode(), null, "Department deleted: " + department.getDeptName(), "SUCCESS");
    }

    public HrDepartment requireDepartment(TenantContext.CurrentUser current, long id) {
        HrDepartment department = departmentMapper.selectById(id);
        if (department == null || !department.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Department not found");
        }
        return department;
    }
}
