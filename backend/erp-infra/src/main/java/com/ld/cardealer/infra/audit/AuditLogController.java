package com.ld.cardealer.infra.audit;

import com.ld.cardealer.common.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/audit-logs")
public class AuditLogController {

    private final AuditLogQueryService queryService;

    public AuditLogController(AuditLogQueryService queryService) {
        this.queryService = queryService;
    }

    @GetMapping
    public ApiResponse<AuditLogQueryService.PageResult<AuditLogQueryService.AuditLogView>> list(
            @RequestParam(required = false) String startTime,
            @RequestParam(required = false) String endTime,
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) String operatorName,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String riskLevel,
            @RequestParam(required = false) String result,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String bizNo,
            @RequestParam(required = false) String vin,
            @RequestParam(required = false) String actorType,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(queryService.list(startTime, endTime, storeId, operatorName,
                category, riskLevel, result, action, bizNo, vin, actorType, keyword, page, size));
    }

    @GetMapping("/vin/{vin}")
    public ApiResponse<List<AuditLogQueryService.AuditLogView>> vinTimeline(@PathVariable String vin) {
        return ApiResponse.ok(queryService.vinTimeline(vin));
    }

    @GetMapping("/target")
    public ApiResponse<List<AuditLogQueryService.AuditLogView>> targetTimeline(
            @RequestParam String targetType,
            @RequestParam long targetId,
            @RequestParam(required = false) Long storeId) {
        return ApiResponse.ok(queryService.targetTimeline(targetType, targetId, storeId));
    }
}
