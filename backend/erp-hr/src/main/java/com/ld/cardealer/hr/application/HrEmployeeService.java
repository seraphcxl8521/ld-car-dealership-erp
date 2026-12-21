package com.ld.cardealer.hr.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.hr.domain.HrDepartment;
import com.ld.cardealer.hr.domain.HrEmployee;
import com.ld.cardealer.hr.infrastructure.HrDepartmentMapper;
import com.ld.cardealer.hr.infrastructure.HrEmployeeMapper;
import com.ld.cardealer.infra.audit.AuditService;
import com.ld.cardealer.infra.audit.AuditFieldDiff;
import com.ld.cardealer.infra.event.EmployeeResignedEvent;
import com.ld.cardealer.infra.port.HrIamLookup;
import com.ld.cardealer.infra.privacy.PiiCryptoService;
import com.ld.cardealer.infra.privacy.PiiMasking;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class HrEmployeeService {

    public record EmployeeRequest(Long departmentId, Long userId, String employeeNo,
                                  String employeeName, String mobile, String jobTitle,
                                  String employmentStatus, LocalDate hireDate,
                                  String extUserId) {
    }

    public record TransferRequest(long departmentId, String reason) {
    }

    public record BindAccountRequest(long userId, String roleCode, Long scopeStoreId) {
    }

    private final HrEmployeeMapper employeeMapper;
    private final HrDepartmentMapper departmentMapper;
    private final HrIamLookup iamLookup;
    private final PiiCryptoService piiCryptoService;
    private final AuditService auditService;
    private final HrAccessSupport accessSupport;
    private final ApplicationEventPublisher eventPublisher;
    private final JdbcTemplate jdbcTemplate;

    public HrEmployeeService(HrEmployeeMapper employeeMapper, HrDepartmentMapper departmentMapper,
                             HrIamLookup iamLookup, PiiCryptoService piiCryptoService,
                             AuditService auditService, HrAccessSupport accessSupport,
                             ApplicationEventPublisher eventPublisher, JdbcTemplate jdbcTemplate) {
        this.employeeMapper = employeeMapper;
        this.departmentMapper = departmentMapper;
        this.iamLookup = iamLookup;
        this.piiCryptoService = piiCryptoService;
        this.auditService = auditService;
        this.accessSupport = accessSupport;
        this.eventPublisher = eventPublisher;
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<HrEmployee> list(Long departmentId, Long storeId, String status) {
        TenantContext.CurrentUser current = TenantContext.require();
        LambdaQueryWrapper<HrEmployee> query = new LambdaQueryWrapper<HrEmployee>()
                .eq(HrEmployee::getTenantId, current.tenantId())
                .orderByAsc(HrEmployee::getId);
        if (departmentId != null) {
            query.eq(HrEmployee::getDepartmentId, departmentId);
        }
        if (storeId != null) {
            query.eq(HrEmployee::getStoreId, storeId);
        }
        if (status != null && !status.isBlank()) {
            query.eq(HrEmployee::getEmploymentStatus, status);
        }
        return employeeMapper.selectList(query);
    }

    public HrEmployee detail(long id) {
        TenantContext.CurrentUser current = TenantContext.require();
        return requireVisibleEmployee(current, id);
    }

    @Transactional
    public HrEmployee create(EmployeeRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        accessSupport.requireHrManager(current);
        if (request.employeeNo() == null || request.employeeNo().isBlank()
                || request.employeeName() == null || request.employeeName().isBlank()) {
            throw BizException.badRequest("employeeNo and employeeName are required");
        }
        HrDepartment department = requireDepartment(current, request.departmentId());
        accessSupport.requireStoreInScope(current, department.getStoreId());
        if ("INACTIVE".equals(department.getStatus())) {
            throw BizException.conflict("Department is inactive");
        }
        Long duplicate = employeeMapper.selectCount(new LambdaQueryWrapper<HrEmployee>()
                .eq(HrEmployee::getTenantId, current.tenantId())
                .eq(HrEmployee::getEmployeeNo, request.employeeNo().trim()));
        if (duplicate != null && duplicate > 0) {
            throw BizException.conflict("Employee number already exists");
        }
        if (request.userId() != null) {
            validateUserBinding(current, request.userId(), department.getStoreId());
            ensureUserNotBound(current.tenantId(), request.userId(), null);
        }
        HrEmployee employee = new HrEmployee();
        long id = IdWorker.getId();
        employee.setId(id);
        employee.setTenantId(current.tenantId());
        employee.setStoreId(department.getStoreId());
        employee.setDepartmentId(department.getId());
        employee.setUserId(request.userId());
        employee.setEmployeeNo(request.employeeNo().trim());
        employee.setEmployeeName(request.employeeName().trim());
        if (request.mobile() != null && !request.mobile().isBlank()) {
            String normalized = request.mobile().trim();
            employee.setMobileEncrypted(piiCryptoService.encrypt(normalized));
            employee.setMobileMasked(PiiMasking.maskMobile(normalized));
        }
        employee.setJobTitle(request.jobTitle());
        employee.setEmploymentStatus(request.employmentStatus() == null || request.employmentStatus().isBlank()
                ? "ACTIVE" : request.employmentStatus());
        employee.setHireDate(request.hireDate() == null ? LocalDate.now() : request.hireDate());
        employee.setExtUserId(request.extUserId());
        employeeMapper.insert(employee);
        auditService.record("WRITE", "HR_EMPLOYEE_CREATED", "HR_EMPLOYEE", id,
                employee.getEmployeeNo(), null, "Employee created: " + employee.getEmployeeName(), "SUCCESS");
        return employee;
    }

    @Transactional
    public HrEmployee update(long id, EmployeeRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        accessSupport.requireHrManager(current);
        HrEmployee employee = requireManagedEmployee(current, id);
        String beforeStatus = employee.getEmploymentStatus();
        String beforeJobTitle = employee.getJobTitle();
        String beforeMobileMasked = employee.getMobileMasked();
        if (request.employeeName() != null && !request.employeeName().isBlank()) {
            employee.setEmployeeName(request.employeeName().trim());
        }
        if (request.mobile() != null && !request.mobile().isBlank()) {
            String normalized = request.mobile().trim();
            employee.setMobileEncrypted(piiCryptoService.encrypt(normalized));
            employee.setMobileMasked(PiiMasking.maskMobile(normalized));
        }
        if (request.jobTitle() != null) {
            employee.setJobTitle(request.jobTitle());
        }
        if (request.hireDate() != null) {
            employee.setHireDate(request.hireDate());
        }
        if (request.extUserId() != null) {
            employee.setExtUserId(request.extUserId());
        }
        if (request.employmentStatus() != null && !request.employmentStatus().isBlank()) {
            String targetStatus = request.employmentStatus().trim().toUpperCase();
            if ("RESIGNED".equals(targetStatus) && !"RESIGNED".equals(employee.getEmploymentStatus())) {
                employee.setEmploymentStatus("RESIGNED");
                employee.setResignDate(LocalDate.now());
                publishResigned(employee);
            } else {
                employee.setEmploymentStatus(targetStatus);
            }
        }
        employeeMapper.updateById(employee);
        auditService.record("WRITE", "HR_EMPLOYEE_UPDATED", "HR_EMPLOYEE", id,
                employee.getEmployeeNo(), null, "Employee updated", "SUCCESS",
                "RESIGNED".equals(employee.getEmploymentStatus()) ? "HIGH" : "NORMAL",
                List.of(AuditFieldDiff.of("employmentStatus", "在职状态", beforeStatus, employee.getEmploymentStatus()),
                        AuditFieldDiff.of("jobTitle", "岗位", beforeJobTitle, employee.getJobTitle()),
                        AuditFieldDiff.of("mobileMasked", "手机号", beforeMobileMasked, employee.getMobileMasked())));
        return employee;
    }

    @Transactional
    public HrEmployee transfer(long id, TransferRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        accessSupport.requireHrManager(current);
        HrEmployee employee = requireManagedEmployee(current, id);
        if ("RESIGNED".equals(employee.getEmploymentStatus())) {
            throw BizException.conflict("Resigned employee cannot be transferred");
        }
        HrDepartment target = requireDepartment(current, request.departmentId());
        accessSupport.requireStoreInScope(current, target.getStoreId());
        if ("INACTIVE".equals(target.getStatus())) {
            throw BizException.conflict("Target department is inactive");
        }
        long oldStoreId = employee.getStoreId();
        long oldDepartmentId = employee.getDepartmentId();
        employee.setStoreId(target.getStoreId());
        employee.setDepartmentId(target.getId());
        employeeMapper.updateById(employee);
        auditService.record("WRITE", "HR_EMPLOYEE_TRANSFERRED", "HR_EMPLOYEE", id,
                employee.getEmployeeNo(), null,
                "Transferred from dept " + oldDepartmentId + "/store " + oldStoreId
                        + " to dept " + target.getId() + "/store " + target.getStoreId()
                        + (request.reason() == null ? "" : "; reason=" + request.reason()),
                "SUCCESS", "HIGH",
                List.of(AuditFieldDiff.of("storeId", "所属门店", oldStoreId, target.getStoreId()),
                        AuditFieldDiff.of("departmentId", "所属部门", oldDepartmentId, target.getId()),
                        AuditFieldDiff.of("reason", "调岗原因", null, request.reason())));
        return employee;
    }

    @Transactional
    public HrEmployee bindAccount(long id, BindAccountRequest request) {
        TenantContext.CurrentUser current = TenantContext.require();
        accessSupport.requireHrManager(current);
        HrEmployee employee = requireManagedEmployee(current, id);
        HrIamLookup.UserInfo user = iamLookup.user(current.tenantId(), request.userId());
        if (!"ACTIVE".equals(user.status())) {
            throw BizException.conflict("Only ACTIVE system users can be bound");
        }
        if (!current.hasAllTenantScope() && user.primaryStoreId() != null
                && user.primaryStoreId() != employee.getStoreId()) {
            throw BizException.forbidden("User belongs to another store");
        }
        ensureUserNotBound(current.tenantId(), request.userId(), employee.getId());
        iamLookup.bindUser(current.tenantId(), request.userId(), employee.getStoreId(),
                request.roleCode(), request.scopeStoreId() == null
                        ? employee.getStoreId() : request.scopeStoreId());
        employee.setUserId(request.userId());
        employeeMapper.updateById(employee);
        auditService.record("WRITE", "HR_EMPLOYEE_ACCOUNT_BOUND", "HR_EMPLOYEE", id,
                employee.getEmployeeNo(), null, "Bound sys_user " + request.userId(), "SUCCESS");
        return employee;
    }

    @Transactional
    public HrEmployee resign(long id) {
        TenantContext.CurrentUser current = TenantContext.require();
        accessSupport.requireHrManager(current);
        HrEmployee employee = requireManagedEmployee(current, id);
        if (!"RESIGNED".equals(employee.getEmploymentStatus())) {
            String beforeStatus = employee.getEmploymentStatus();
            employee.setEmploymentStatus("RESIGNED");
            employee.setResignDate(LocalDate.now());
            employeeMapper.updateById(employee);
            publishResigned(employee);
            auditService.record("WRITE", "HR_EMPLOYEE_RESIGNED", "HR_EMPLOYEE", id,
                    employee.getEmployeeNo(), null,
                    "Employee resigned; local roles preserved", "SUCCESS", "HIGH",
                    List.of(AuditFieldDiff.of("employmentStatus", "在职状态", beforeStatus, "RESIGNED"),
                            AuditFieldDiff.of("resignDate", "离职日期", null, employee.getResignDate())));
        }
        return employee;
    }

    public void markResignedFromSync(HrEmployee employee) {
        if ("RESIGNED".equals(employee.getEmploymentStatus())) {
            return;
        }
        employee.setEmploymentStatus("RESIGNED");
        employee.setResignDate(LocalDate.now());
        employeeMapper.updateById(employee);
        publishResigned(employee);
    }

    public void revokeSessionsForUser(HrEmployee employee) {
        if (employee.getUserId() != null) {
            iamLookup.revokeSessions(employee.getTenantId(), employee.getUserId());
        }
    }

    private void publishResigned(HrEmployee employee) {
        if (employee.getUserId() != null) {
            eventPublisher.publishEvent(new EmployeeResignedEvent(
                    employee.getTenantId(), employee.getId(), employee.getUserId(),
                    employee.getEmployeeNo(), employee.getEmployeeName(),
                    LocalDateTime.now().toString()));
        }
    }

    private void validateUserBinding(TenantContext.CurrentUser current, long userId, long storeId) {
        HrIamLookup.UserInfo user = iamLookup.user(current.tenantId(), userId);
        if (!"ACTIVE".equals(user.status())) {
            throw BizException.conflict("System user is not active");
        }
        if (!current.hasAllTenantScope() && user.primaryStoreId() != null && user.primaryStoreId() != storeId) {
            throw BizException.forbidden("System user belongs to another store");
        }
    }

    private void ensureUserNotBound(long tenantId, long userId, Long currentEmployeeId) {
        LambdaQueryWrapper<HrEmployee> query = new LambdaQueryWrapper<HrEmployee>()
                .eq(HrEmployee::getTenantId, tenantId)
                .eq(HrEmployee::getUserId, userId);
        if (currentEmployeeId != null) {
            query.ne(HrEmployee::getId, currentEmployeeId);
        }
        Long count = employeeMapper.selectCount(query);
        if (count != null && count > 0) {
            throw BizException.conflict("System user is already bound to another employee");
        }
    }

    private HrDepartment requireDepartment(TenantContext.CurrentUser current, Long departmentId) {
        if (departmentId == null) {
            throw BizException.badRequest("departmentId is required");
        }
        HrDepartment department = departmentMapper.selectById(departmentId);
        if (department == null || !department.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Department not found");
        }
        return department;
    }

    private HrEmployee requireManagedEmployee(TenantContext.CurrentUser current, long id) {
        HrEmployee employee = requireVisibleEmployee(current, id);
        accessSupport.requireStoreInScope(current, employee.getStoreId());
        return employee;
    }

    private HrEmployee requireVisibleEmployee(TenantContext.CurrentUser current, long id) {
        HrEmployee employee = employeeMapper.selectById(id);
        if (employee == null) {
            if (accessSupport.isEmployeeSelf(current)
                    && jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM hr_employee WHERE tenant_id = ? AND id = ?
                    """, Long.class, current.tenantId(), id) > 0) {
                auditService.record("SENSITIVE_READ", "HR_ACCESS_DENIED", "HR_EMPLOYEE", id,
                        null, null, "Employee attempted to read another employee profile", "FAIL");
            }
            throw BizException.notFound("Employee not found");
        }
        if (!employee.getTenantId().equals(current.tenantId())) {
            throw BizException.notFound("Employee not found");
        }
        if (accessSupport.isEmployeeSelf(current)
                && !Long.valueOf(current.userId()).equals(employee.getUserId())) {
            auditService.record("SENSITIVE_READ", "HR_ACCESS_DENIED", "HR_EMPLOYEE", id,
                    employee.getEmployeeNo(), null,
                    "Employee attempted to read another employee profile", "FAIL");
            throw BizException.forbidden("Employees can only view their own profile");
        }
        if (!current.hasAllTenantScope() && !accessSupport.isEmployeeSelf(current)) {
            accessSupport.requireStoreInScope(current, employee.getStoreId());
        }
        return employee;
    }
}
