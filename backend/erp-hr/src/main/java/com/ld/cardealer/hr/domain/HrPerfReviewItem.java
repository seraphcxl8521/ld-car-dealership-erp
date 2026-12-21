package com.ld.cardealer.hr.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("hr_perf_review_item")
public class HrPerfReviewItem {
    private Long id;
    private Long tenantId;
    private Long storeId;
    private Long reviewId;
    private Long planItemId;
    private String itemCode;
    private String itemName;
    private String sourceType;
    private String scoringMode;
    private String direction;
    private BigDecimal weight;
    private BigDecimal targetValue;
    private BigDecimal actualValue;
    private BigDecimal score;
    private BigDecimal capScore;
    private BigDecimal weightedScore;
    private BigDecimal deductionScore;
    private String manualComment;
    private Boolean snapshotFlag;
    private String snapshotValueJson;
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
    public Long getReviewId() { return reviewId; }
    public void setReviewId(Long reviewId) { this.reviewId = reviewId; }
    public Long getPlanItemId() { return planItemId; }
    public void setPlanItemId(Long planItemId) { this.planItemId = planItemId; }
    public String getItemCode() { return itemCode; }
    public void setItemCode(String itemCode) { this.itemCode = itemCode; }
    public String getItemName() { return itemName; }
    public void setItemName(String itemName) { this.itemName = itemName; }
    public String getSourceType() { return sourceType; }
    public void setSourceType(String sourceType) { this.sourceType = sourceType; }
    public String getScoringMode() { return scoringMode; }
    public void setScoringMode(String scoringMode) { this.scoringMode = scoringMode; }
    public String getDirection() { return direction; }
    public void setDirection(String direction) { this.direction = direction; }
    public BigDecimal getWeight() { return weight; }
    public void setWeight(BigDecimal weight) { this.weight = weight; }
    public BigDecimal getTargetValue() { return targetValue; }
    public void setTargetValue(BigDecimal targetValue) { this.targetValue = targetValue; }
    public BigDecimal getActualValue() { return actualValue; }
    public void setActualValue(BigDecimal actualValue) { this.actualValue = actualValue; }
    public BigDecimal getScore() { return score; }
    public void setScore(BigDecimal score) { this.score = score; }
    public BigDecimal getCapScore() { return capScore; }
    public void setCapScore(BigDecimal capScore) { this.capScore = capScore; }
    public BigDecimal getWeightedScore() { return weightedScore; }
    public void setWeightedScore(BigDecimal weightedScore) { this.weightedScore = weightedScore; }
    public BigDecimal getDeductionScore() { return deductionScore; }
    public void setDeductionScore(BigDecimal deductionScore) { this.deductionScore = deductionScore; }
    public String getManualComment() { return manualComment; }
    public void setManualComment(String manualComment) { this.manualComment = manualComment; }
    public Boolean getSnapshotFlag() { return snapshotFlag; }
    public void setSnapshotFlag(Boolean snapshotFlag) { this.snapshotFlag = snapshotFlag; }
    public String getSnapshotValueJson() { return snapshotValueJson; }
    public void setSnapshotValueJson(String snapshotValueJson) { this.snapshotValueJson = snapshotValueJson; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
