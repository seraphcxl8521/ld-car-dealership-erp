package com.ld.cardealer.hr.application;

import com.ld.cardealer.approval.api.ApprovalGuard;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.hr.domain.HrPerfReview;
import com.ld.cardealer.hr.infrastructure.HrPerfReviewMapper;
import org.springframework.stereotype.Component;

@Component
public class HrPerformanceApprovalGuard implements ApprovalGuard {

    private final HrPerfReviewMapper reviewMapper;

    public HrPerformanceApprovalGuard(HrPerfReviewMapper reviewMapper) {
        this.reviewMapper = reviewMapper;
    }

    @Override
    public String bizType() {
        return "HR_PERFORMANCE";
    }

    @Override
    public void beforeApprove(long tenantId, long storeId, String bizType, long bizId, long instanceId) {
        HrPerfReview review = reviewMapper.selectById(bizId);
        if (review == null || !review.getTenantId().equals(tenantId)) {
            throw BizException.notFound("Performance review not found");
        }
        if (!"PENDING_APPROVAL".equals(review.getStatus())) {
            throw BizException.conflict("Performance review is not pending approval");
        }
    }
}
