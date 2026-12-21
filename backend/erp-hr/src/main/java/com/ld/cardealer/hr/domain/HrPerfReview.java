package com.ld.cardealer.hr.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("hr_perf_review")
public class HrPerfReview {
    private Long id;
    private Long tenantId;
    private Long storeId;
    private Long departmentId;
    private Long planId;
    private String periodType;
    private String periodKey;
    private Long employeeId;
    private String reviewNo;
    private String status;
    private Long approvalInstanceId;
    private BigDecimal selfEvalScore;
    private String selfEvalComment;
    private BigDecimal systemTotalScore;
    private String systemGrade;
    private String finalGrade;
    private String calibrationReason;
    private Boolean snapshotFrozen;
    private LocalDateTime confirmedAt;
    private Long confirmedBy;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
    public Long getStoreId() { return storeId; }
    public void setStoreId(Long storeId) { this.storeId = storeId; }
    public Long getDepartmentId() { return departmentId; }
    public void setDepartmentId(Long departmentId) { this.departmentId = departmentId; }
    public Long getPlanId() { return planId; }
    public void setPlanId(Long planId) { this.planId = planId; }
    public String getPeriodType() { return periodType; }
    public void setPeriodType(String periodType) { this.periodType = periodType; }
    public String getPeriodKey() { return periodKey; }
    public void setPeriodKey(String periodKey) { this.periodKey = periodKey; }
    public Long getEmployeeId() { return employeeId; }
    public void setEmployeeId(Long employeeId) { this.employeeId = employeeId; }
    public String getReviewNo() { return reviewNo; }
    public void setReviewNo(String reviewNo) { this.reviewNo = reviewNo; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Long getApprovalInstanceId() { return approvalInstanceId; }
    public void setApprovalInstanceId(Long approvalInstanceId) { this.approvalInstanceId = approvalInstanceId; }
    public BigDecimal getSelfEvalScore() { return selfEvalScore; }
    public void setSelfEvalScore(BigDecimal selfEvalScore) { this.selfEvalScore = selfEvalScore; }
    public String getSelfEvalComment() { return selfEvalComment; }
    public void setSelfEvalComment(String selfEvalComment) { this.selfEvalComment = selfEvalComment; }
    public BigDecimal getSystemTotalScore() { return systemTotalScore; }
    public void setSystemTotalScore(BigDecimal systemTotalScore) { this.systemTotalScore = systemTotalScore; }
    public String getSystemGrade() { return systemGrade; }
    public void setSystemGrade(String systemGrade) { this.systemGrade = systemGrade; }
    public String getFinalGrade() { return finalGrade; }
    public void setFinalGrade(String finalGrade) { this.finalGrade = finalGrade; }
    public String getCalibrationReason() { return calibrationReason; }
    public void setCalibrationReason(String calibrationReason) { this.calibrationReason = calibrationReason; }
    public Boolean getSnapshotFrozen() { return snapshotFrozen; }
    public void setSnapshotFrozen(Boolean snapshotFrozen) { this.snapshotFrozen = snapshotFrozen; }
    public LocalDateTime getConfirmedAt() { return confirmedAt; }
    public void setConfirmedAt(LocalDateTime confirmedAt) { this.confirmedAt = confirmedAt; }
    public Long getConfirmedBy() { return confirmedBy; }
    public void setConfirmedBy(Long confirmedBy) { this.confirmedBy = confirmedBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
