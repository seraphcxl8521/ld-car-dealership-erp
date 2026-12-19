package com.ld.cardealer.approval.api;

import com.ld.cardealer.approval.application.ApprovalRuleService;
import com.ld.cardealer.approval.domain.AprRule;
import com.ld.cardealer.common.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/approvals/rules")
public class ApprovalRuleController {

    private final ApprovalRuleService ruleService;

    public ApprovalRuleController(ApprovalRuleService ruleService) {
        this.ruleService = ruleService;
    }

    @GetMapping
    public ApiResponse<List<AprRule>> list() {
        return ApiResponse.ok(ruleService.listRules());
    }

    @PostMapping
    public ApiResponse<AprRule> create(@RequestBody ApprovalRuleService.RuleRequest request) {
        return ApiResponse.ok(ruleService.createRule(request));
    }

    @PutMapping("/{id}")
    public ApiResponse<AprRule> update(@PathVariable long id,
                                       @RequestBody ApprovalRuleService.RuleRequest request) {
        return ApiResponse.ok(ruleService.updateRule(id, request));
    }
}
