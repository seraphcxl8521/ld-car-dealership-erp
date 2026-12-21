package com.ld.cardealer.hr.integration;

import com.ld.cardealer.common.BizException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

@Component
public class DingTalkHrClient implements ExternalHrProvider {

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5)).build();
    private final boolean liveEnabled;

    public DingTalkHrClient(@Value("${erp.hr.dingtalk-live-enabled:false}") boolean liveEnabled) {
        this.liveEnabled = liveEnabled;
    }

    @Override
    public String providerType() {
        return "DINGTALK";
    }

    @Override
    public List<ExternalDepartment> fetchDepartments(long tenantId, String corpId, String appKey,
                                                     String appSecretPlain) {
        throw notConfigured("DINGTALK department");
    }

    @Override
    public List<ExternalEmployee> fetchEmployees(long tenantId, String corpId, String appKey,
                                                 String appSecretPlain) {
        throw notConfigured("DINGTALK employee");
    }

    @Override
    public List<ExternalAttendance> fetchAttendance(long tenantId, String corpId, String appKey,
                                                    String appSecretPlain, LocalDate startDate,
                                                    LocalDate endDate, List<String> extUserIds) {
        if (!liveEnabled) {
            throw notConfigured("DINGTALK attendance");
        }
        String endpoint = "https://oapi.dingtalk.com/attendance/listRecord";
        HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{}"))
                .build();
        try {
            httpClient.send(request, HttpResponse.BodyHandlers.discarding());
        } catch (Exception ex) {
            throw BizException.conflict("DINGTALK request failed: " + ex.getMessage());
        }
        return List.of();
    }

    private BizException notConfigured(String label) {
        return BizException.conflict(label + " live HTTP client requires real credentials and callback mapping");
    }
}
