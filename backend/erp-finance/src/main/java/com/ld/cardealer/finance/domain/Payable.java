package com.ld.cardealer.finance.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDate;
import java.time.LocalDateTime;

@TableName("fin_payable")
public class Payable {

    private Long id;
    private Long tenantId;
    private Long storeId;
    private String payableNo;
    private Long supplierId;
    private String bizType;
    private Long bizId;
    private Long originalAmountCents;
    private Long adjustedAmountCents;
    private Long paidAmountCents;
    private String status;
    private LocalDate dueDate;
    private LocalDateTime paidAt;
    private LocalDateTime closedAt;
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
    public String getPayableNo() { return payableNo; }
    public void setPayableNo(String payableNo) { this.payableNo = payableNo; }
    public Long getSupplierId() { return supplierId; }
    public void setSupplierId(Long supplierId) { this.supplierId = supplierId; }
    public String getBizType() { return bizType; }
    public void setBizType(String bizType) { this.bizType = bizType; }
    public Long getBizId() { return bizId; }
    public void setBizId(Long bizId) { this.bizId = bizId; }
    public Long getOriginalAmountCents() { return originalAmountCents; }
    public void setOriginalAmountCents(Long originalAmountCents) { this.originalAmountCents = originalAmountCents; }
    public Long getAdjustedAmountCents() { return adjustedAmountCents; }
    public void setAdjustedAmountCents(Long adjustedAmountCents) { this.adjustedAmountCents = adjustedAmountCents; }
    public Long getPaidAmountCents() { return paidAmountCents; }
    public void setPaidAmountCents(Long paidAmountCents) { this.paidAmountCents = paidAmountCents; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public LocalDate getDueDate() { return dueDate; }
    public void setDueDate(LocalDate dueDate) { this.dueDate = dueDate; }
    public LocalDateTime getPaidAt() { return paidAt; }
    public void setPaidAt(LocalDateTime paidAt) { this.paidAt = paidAt; }
    public LocalDateTime getClosedAt() { return closedAt; }
    public void setClosedAt(LocalDateTime closedAt) { this.closedAt = closedAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
