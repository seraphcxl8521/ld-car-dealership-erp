package com.ld.cardealer.approval.api;

import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.common.PageRequest;
import com.ld.cardealer.common.PageResult;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.util.Map;

@RestController
@RequestMapping("/api/approvals")
public class ApprovalController {

    private final ApprovalFacade approvalFacade;

    public ApprovalController(ApprovalFacade approvalFacade) {
        this.approvalFacade = approvalFacade;
    }

    @GetMapping("/todo")
    public ApiResponse<PageResult<ApprovalFacade.ApprovalInstanceView>> todo(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String bizType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder,
            @RequestParam(required = false) Boolean withTotal) {
        return ApiResponse.ok(approvalFacade.todo(PageRequest.of(page, size),
                new ApprovalFacade.ApprovalQuery("todo", bizType, status, keyword,
                        timeField, startDate, endDate, sortField, sortOrder, withTotal)));
    }

    @GetMapping("/mine")
    public ApiResponse<PageResult<ApprovalFacade.ApprovalInstanceView>> mine(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String bizType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder,
            @RequestParam(required = false) Boolean withTotal) {
        return ApiResponse.ok(approvalFacade.mine(PageRequest.of(page, size),
                new ApprovalFacade.ApprovalQuery("mine", bizType, status, keyword,
                        timeField, startDate, endDate, sortField, sortOrder, withTotal)));
    }

    @GetMapping("/export")
    public ResponseEntity<StreamingResponseBody> export(
            @RequestParam(required = false) String scope,
            @RequestParam(required = false) String bizType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String timeField,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String sortField,
            @RequestParam(required = false) String sortOrder) {
        return approvalFacade.export(new ApprovalFacade.ApprovalQuery(scope, bizType, status,
                keyword, timeField, startDate, endDate, sortField, sortOrder));
    }

    @GetMapping("/{instanceId}")
    public ApiResponse<ApprovalFacade.ApprovalInstanceView> detail(@PathVariable long instanceId) {
        return ApiResponse.ok(approvalFacade.detail(instanceId));
    }

    @PostMapping("/{instanceId}/approve")
    public ApiResponse<Void> approve(@PathVariable long instanceId,
                                     @RequestBody(required = false) Map<String, String> body) {
        approvalFacade.act(instanceId, true, body == null ? null : body.get("comment"));
        return ApiResponse.ok(null);
    }

    @PostMapping("/{instanceId}/reject")
    public ApiResponse<Void> reject(@PathVariable long instanceId,
                                    @RequestBody(required = false) Map<String, String> body) {
        approvalFacade.act(instanceId, false, body == null ? null : body.get("comment"));
        return ApiResponse.ok(null);
    }

    @PostMapping("/{instanceId}/withdraw")
    public ApiResponse<ApprovalFacade.ApprovalResult> withdraw(
            @PathVariable long instanceId,
            @RequestBody(required = false) Map<String, String> body) {
        return ApiResponse.ok(approvalFacade.withdraw(instanceId, body == null ? null : body.get("reason")));
    }

    @PostMapping("/{instanceId}/cancel")
    public ApiResponse<ApprovalFacade.ApprovalResult> cancel(
            @PathVariable long instanceId,
            @RequestBody(required = false) Map<String, String> body) {
        return ApiResponse.ok(approvalFacade.cancel(instanceId, body == null ? null : body.get("reason")));
    }
}
