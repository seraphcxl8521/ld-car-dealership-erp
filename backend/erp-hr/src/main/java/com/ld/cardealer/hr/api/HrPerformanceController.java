package com.ld.cardealer.hr.api;

import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.common.PageRequest;
import com.ld.cardealer.common.PageResult;
import com.ld.cardealer.hr.application.HrPerformanceService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.util.List;

@RestController
@RequestMapping("/api/hr/performance")
public class HrPerformanceController {

    private final HrPerformanceService performanceService;

    public HrPerformanceController(HrPerformanceService performanceService) {
        this.performanceService = performanceService;
    }

    @GetMapping("/plans")
    public ApiResponse<List<HrPerformanceService.PlanView>> plans() {
        return ApiResponse.ok(performanceService.listPlans());
    }

    @GetMapping("/plans/{planId}")
    public ApiResponse<HrPerformanceService.PlanView> planDetail(@PathVariable long planId) {
        return ApiResponse.ok(performanceService.planDetail(planId));
    }

    @PostMapping("/plans")
    public ApiResponse<HrPerformanceService.PlanView> createPlan(
            @RequestBody HrPerformanceService.PlanRequest request) {
        return ApiResponse.ok(performanceService.createPlan(request));
    }

    @PutMapping("/plans/{planId}")
    public ApiResponse<HrPerformanceService.PlanView> updatePlan(
            @PathVariable long planId, @RequestBody HrPerformanceService.PlanRequest request) {
        return ApiResponse.ok(performanceService.updatePlan(planId, request));
    }

    @DeleteMapping("/plans/{planId}")
    public ApiResponse<Void> deletePlan(@PathVariable long planId) {
        performanceService.deletePlan(planId);
        return ApiResponse.ok(null);
    }

    @PostMapping("/reviews/generate")
    public ApiResponse<List<HrPerformanceService.ReviewView>> generate(
            @RequestBody HrPerformanceService.GenerateRequest request) {
        return ApiResponse.ok(performanceService.generateReviews(request));
    }

    @GetMapping("/reviews")
    public ApiResponse<PageResult<HrPerformanceService.ReviewView>> reviews(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String periodKey,
            @RequestParam(required = false) Long employeeId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder,
            @RequestParam(required = false) Boolean withTotal) {
        return ApiResponse.ok(performanceService.listReviews(PageRequest.of(page, size),
                new HrPerformanceService.ReviewQuery(periodKey, employeeId, status, keyword,
                        timeField, startDate, endDate, sortField, sortOrder, withTotal)));
    }

    @GetMapping("/reviews/export")
    public ResponseEntity<StreamingResponseBody> exportReviews(
            @RequestParam(required = false) String periodKey,
            @RequestParam(required = false) Long employeeId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder) {
        return performanceService.exportReviews(new HrPerformanceService.ReviewQuery(periodKey,
                employeeId, status, keyword, timeField, startDate, endDate, sortField, sortOrder));
    }

    @GetMapping("/reviews/{reviewId}")
    public ApiResponse<HrPerformanceService.ReviewView> reviewDetail(@PathVariable long reviewId) {
        return ApiResponse.ok(performanceService.reviewDetail(reviewId));
    }

    @PostMapping("/reviews/{reviewId}/refresh")
    public ApiResponse<HrPerformanceService.ReviewView> refresh(@PathVariable long reviewId) {
        return ApiResponse.ok(performanceService.refreshMetrics(reviewId));
    }

    @PostMapping("/reviews/{reviewId}/self-eval")
    public ApiResponse<HrPerformanceService.ReviewView> selfEval(
            @PathVariable long reviewId,
            @RequestBody HrPerformanceService.SelfEvalRequest request) {
        return ApiResponse.ok(performanceService.submitSelfEval(reviewId, request));
    }

    @PostMapping("/reviews/{reviewId}/manager-eval")
    public ApiResponse<HrPerformanceService.ReviewView> managerEval(
            @PathVariable long reviewId,
            @RequestBody HrPerformanceService.ManagerScoreRequest request) {
        return ApiResponse.ok(performanceService.managerScore(reviewId, request));
    }

    @PostMapping("/reviews/{reviewId}/submit")
    public ApiResponse<HrPerformanceService.ReviewView> submit(@PathVariable long reviewId) {
        return ApiResponse.ok(performanceService.submitForApproval(reviewId));
    }

    @PostMapping("/reviews/{reviewId}/calibrate")
    public ApiResponse<HrPerformanceService.ReviewView> calibrate(
            @PathVariable long reviewId,
            @RequestBody HrPerformanceService.CalibrationRequest request) {
        return ApiResponse.ok(performanceService.calibrate(reviewId, request));
    }
}
