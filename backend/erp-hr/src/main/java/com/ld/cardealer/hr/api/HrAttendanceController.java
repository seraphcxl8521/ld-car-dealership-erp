package com.ld.cardealer.hr.api;

import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.hr.application.HrAttendanceService;
import com.ld.cardealer.hr.application.HrSyncConfigService;
import com.ld.cardealer.hr.application.HrSyncService;
import com.ld.cardealer.hr.domain.HrAttendanceDaily;
import com.ld.cardealer.hr.domain.HrAttendancePeriodLock;
import com.ld.cardealer.hr.domain.HrExtSyncLog;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/hr")
public class HrAttendanceController {

    private final HrSyncConfigService syncConfigService;
    private final HrSyncService syncService;
    private final HrAttendanceService attendanceService;

    public HrAttendanceController(HrSyncConfigService syncConfigService, HrSyncService syncService,
                                  HrAttendanceService attendanceService) {
        this.syncConfigService = syncConfigService;
        this.syncService = syncService;
        this.attendanceService = attendanceService;
    }

    @GetMapping("/sync-config")
    public ApiResponse<Map<String, Object>> currentConfig() {
        return ApiResponse.ok(syncConfigService.current());
    }

    @GetMapping("/sync-configs")
    public ApiResponse<List<Map<String, Object>>> configs() {
        return ApiResponse.ok(syncConfigService.list());
    }

    @PostMapping("/sync-config")
    public ApiResponse<Map<String, Object>> saveConfig(
            @RequestBody HrSyncConfigService.SyncConfigRequest request) {
        return ApiResponse.ok(syncConfigService.save(request));
    }

    @PostMapping("/sync/organization")
    public ApiResponse<HrExtSyncLog> triggerOrgSync(
            @RequestBody(required = false) Map<String, Object> body) {
        Long storeId = body == null || body.get("storeId") == null ? null
                : ((Number) body.get("storeId")).longValue();
        return ApiResponse.ok(syncService.triggerOrgSync(storeId));
    }

    @PostMapping("/sync/attendance")
    public ApiResponse<HrExtSyncLog> triggerAttendanceSync(
            @RequestBody HrSyncService.SyncRequest request) {
        return ApiResponse.ok(syncService.triggerAttendanceSync(request));
    }

    @GetMapping("/sync-logs")
    public ApiResponse<List<HrExtSyncLog>> syncLogs(@RequestParam(required = false) Long storeId) {
        return ApiResponse.ok(syncService.logs(storeId));
    }

    @GetMapping("/attendance")
    public ApiResponse<List<HrAttendanceDaily>> attendance(
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) Long employeeId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) String adjustStatus) {
        return ApiResponse.ok(attendanceService.list(
                new HrAttendanceService.AttendanceQuery(storeId, employeeId, startDate, endDate, adjustStatus)));
    }

    @GetMapping("/attendance/{id}")
    public ApiResponse<HrAttendanceDaily> attendanceDetail(@PathVariable long id) {
        return ApiResponse.ok(attendanceService.detail(id));
    }

    @PostMapping("/attendance/{id}/adjust")
    public ApiResponse<HrAttendanceDaily> adjust(@PathVariable long id,
                                                 @RequestBody HrAttendanceService.AdjustRequest request) {
        return ApiResponse.ok(attendanceService.adjust(id, request));
    }

    @PostMapping("/attendance/manual")
    public ApiResponse<HrAttendanceDaily> manual(
            @RequestBody HrAttendanceService.ManualAttendanceRequest request) {
        return ApiResponse.ok(attendanceService.recordManual(request));
    }

    @GetMapping("/attendance/locks")
    public ApiResponse<List<HrAttendancePeriodLock>> locks(
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) String yearMonth) {
        return ApiResponse.ok(attendanceService.locks(storeId, yearMonth));
    }

    @PostMapping("/attendance/locks")
    public ApiResponse<HrAttendancePeriodLock> lock(
            @RequestBody HrAttendanceService.LockRequest request) {
        return ApiResponse.ok(attendanceService.lock(request));
    }

    @PostMapping("/attendance/locks/unlock")
    public ApiResponse<HrAttendancePeriodLock> unlock(
            @RequestBody HrAttendanceService.UnlockRequest request) {
        return ApiResponse.ok(attendanceService.unlock(request));
    }
}
