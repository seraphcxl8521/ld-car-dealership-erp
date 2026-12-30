package com.ld.cardealer.crm.application;

import com.ld.cardealer.infra.port.ActiveTenantQuery;
import com.ld.cardealer.infra.tenant.TenantContext;
import org.springframework.beans.factory.annotation.Value;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

@Component
public class CrmCareTaskScheduler {

    private final ActiveTenantQuery activeTenantQuery;
    private final CrmCareService careService;
    private final boolean autoScan;

    public CrmCareTaskScheduler(ActiveTenantQuery activeTenantQuery, CrmCareService careService,
                                @Value("${demo.crm.care-scan-enabled:true}") boolean autoScan) {
        this.activeTenantQuery = activeTenantQuery;
        this.careService = careService;
        this.autoScan = autoScan;
    }

    @Scheduled(cron = "${demo.crm.care-scan-cron:0 0 6 * * *}")
    @SchedulerLock(name = "erp:crm:care-scan", lockAtMostFor = "PT15M", lockAtLeastFor = "PT10S")
    public void dailyScan() {
        if (!autoScan) {
            return;
        }
        scanAllTenants(LocalDate.now());
    }

    public int scanAllTenants(LocalDate today) {
        List<Long> tenantIds = activeTenantQuery.activeTenantIds();
        int total = 0;
        TenantContext.CurrentUser previous = TenantContext.peek();
        try {
            for (Long tenantId : tenantIds) {
                TenantContext.set(new TenantContext.CurrentUser(tenantId, 0L, "SYSTEM", 0L,
                        List.of("SYSTEM"), "ALL_TENANT", "SYSTEM", null));
                total += careService.scanPeriodicTasks(today);
            }
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
        return total;
    }
}
