package com.ld.cardealer.finance.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("fin_reconciliation_diff")
public class ReconciliationDiff {

    private Long id;
    private Long tenantId;
    private Long storeId;
    private Long batchId;
    private String diffType;
    private String payOrderNo;
    private String extTradeNo;
    private Long channelAmountCents;
    private Long localAmountCents;
    private String handleStatus;
    private String handleAction;
    private String handleRemark;
    private Long handledBy;
    private LocalDateTime handledAt;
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
    public Long getBatchId() { return batchId; }
    public void setBatchId(Long batchId) { this.batchId = batchId; }
    public String getDiffType() { return diffType; }
    public void setDiffType(String diffType) { this.diffType = diffType; }
    public String getPayOrderNo() { return payOrderNo; }
    public void setPayOrderNo(String payOrderNo) { this.payOrderNo = payOrderNo; }
    public String getExtTradeNo() { return extTradeNo; }
    public void setExtTradeNo(String extTradeNo) { this.extTradeNo = extTradeNo; }
    public Long getChannelAmountCents() { return channelAmountCents; }
    public void setChannelAmountCents(Long channelAmountCents) { this.channelAmountCents = channelAmountCents; }
    public Long getLocalAmountCents() { return localAmountCents; }
    public void setLocalAmountCents(Long localAmountCents) { this.localAmountCents = localAmountCents; }
    public String getHandleStatus() { return handleStatus; }
    public void setHandleStatus(String handleStatus) { this.handleStatus = handleStatus; }
    public String getHandleAction() { return handleAction; }
    public void setHandleAction(String handleAction) { this.handleAction = handleAction; }
    public String getHandleRemark() { return handleRemark; }
    public void setHandleRemark(String handleRemark) { this.handleRemark = handleRemark; }
    public Long getHandledBy() { return handledBy; }
    public void setHandledBy(Long handledBy) { this.handledBy = handledBy; }
    public LocalDateTime getHandledAt() { return handledAt; }
    public void setHandledAt(LocalDateTime handledAt) { this.handledAt = handledAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
