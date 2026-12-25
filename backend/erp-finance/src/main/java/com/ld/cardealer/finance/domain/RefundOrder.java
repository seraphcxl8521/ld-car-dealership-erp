package com.ld.cardealer.finance.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("fin_refund_order")
public class RefundOrder {

    private Long id;
    private Long tenantId;
    private Long storeId;
    private String refundNo;
    private String bizType;
    private Long bizId;
    private Long arId;
    private Long origPayOrderId;
    private Long approvalInstanceId;
    private Long refundCents;
    private Long penaltyCents;
    private String reason;
    private String payChannel;
    private String status;
    private String extRefundNo;
    private Long createdBy;
    private LocalDateTime approvedAt;
    private LocalDateTime refundedAt;
    private String accountingPeriod;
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
    public String getRefundNo() { return refundNo; }
    public void setRefundNo(String refundNo) { this.refundNo = refundNo; }
    public String getBizType() { return bizType; }
    public void setBizType(String bizType) { this.bizType = bizType; }
    public Long getBizId() { return bizId; }
    public void setBizId(Long bizId) { this.bizId = bizId; }
    public Long getArId() { return arId; }
    public void setArId(Long arId) { this.arId = arId; }
    public Long getOrigPayOrderId() { return origPayOrderId; }
    public void setOrigPayOrderId(Long origPayOrderId) { this.origPayOrderId = origPayOrderId; }
    public Long getApprovalInstanceId() { return approvalInstanceId; }
    public void setApprovalInstanceId(Long approvalInstanceId) { this.approvalInstanceId = approvalInstanceId; }
    public Long getRefundCents() { return refundCents; }
    public void setRefundCents(Long refundCents) { this.refundCents = refundCents; }
    public Long getPenaltyCents() { return penaltyCents; }
    public void setPenaltyCents(Long penaltyCents) { this.penaltyCents = penaltyCents; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getPayChannel() { return payChannel; }
    public void setPayChannel(String payChannel) { this.payChannel = payChannel; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getExtRefundNo() { return extRefundNo; }
    public void setExtRefundNo(String extRefundNo) { this.extRefundNo = extRefundNo; }
    public Long getCreatedBy() { return createdBy; }
    public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }
    public LocalDateTime getApprovedAt() { return approvedAt; }
    public void setApprovedAt(LocalDateTime approvedAt) { this.approvedAt = approvedAt; }
    public LocalDateTime getRefundedAt() { return refundedAt; }
    public void setRefundedAt(LocalDateTime refundedAt) { this.refundedAt = refundedAt; }
    public String getAccountingPeriod() { return accountingPeriod; }
    public void setAccountingPeriod(String accountingPeriod) { this.accountingPeriod = accountingPeriod; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
