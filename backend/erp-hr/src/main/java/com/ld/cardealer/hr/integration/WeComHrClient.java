package com.ld.cardealer.hr.integration;

import com.ld.cardealer.common.BizException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

@Component
public class WeComHrClient implements ExternalHrProvider {

    private final boolean liveEnabled;

    public WeComHrClient(@Value("${erp.hr.wecom-live-enabled:false}") boolean liveEnabled) {
        this.liveEnabled = liveEnabled;
    }

    @Override
    public String providerType() {
        return "WECOM";
    }

    @Override
    public List<ExternalDepartment> fetchDepartments(long tenantId, String corpId, String appKey,
                                                     String appSecretPlain) {
        throw notConfigured("WECOM department");
    }

    @Override
    public List<ExternalEmployee> fetchEmployees(long tenantId, String corpId, String appKey,
                                                 String appSecretPlain) {
        throw notConfigured("WECOM employee");
    }

    @Override
    public List<ExternalAttendance> fetchAttendance(long tenantId, String corpId, String appKey,
                                                    String appSecretPlain, LocalDate startDate,
                                                    LocalDate endDate, List<String> extUserIds) {
        if (!liveEnabled) {
            throw notConfigured("WECOM attendance");
        }
        throw notConfigured("WECOM attendance");
    }

    private BizException notConfigured(String label) {
        return BizException.conflict(label + " live HTTP client requires real credentials and callback mapping");
    }
}
