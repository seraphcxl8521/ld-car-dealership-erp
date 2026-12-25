package com.ld.cardealer.finance.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("fin_invoice_record")
public class InvoiceRecord {

    private Long id;
    private Long tenantId;
    private Long storeId;
    private String bizType;
    private Long bizId;
    private String invoiceType;
    private String invoiceCode;
    private String invoiceNo;
    private String buyerName;
    private String buyerTaxNo;
    private Long amountCents;
    private Long taxCents;
    private Long fileId;
    private String status;
    private LocalDateTime issuedAt;
    private String accountingPeriod;
    private LocalDateTime voidedAt;
    private LocalDateTime redDashedAt;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    private String invoiceDirection;
    private Long originalInvoiceId;
    private String provider;
    private String externalInvoiceNo;
    private String archiveRef;
    private String redFlushReason;
    private String actionReason;
    private String actionPeriod;
    private String externalActionNo;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
    public Long getStoreId() { return storeId; }
    public void setStoreId(Long storeId) { this.storeId = storeId; }
    public String getBizType() { return bizType; }
    public void setBizType(String bizType) { this.bizType = bizType; }
    public Long getBizId() { return bizId; }
    public void setBizId(Long bizId) { this.bizId = bizId; }
    public String getInvoiceType() { return invoiceType; }
    public void setInvoiceType(String invoiceType) { this.invoiceType = invoiceType; }
    public String getInvoiceCode() { return invoiceCode; }
    public void setInvoiceCode(String invoiceCode) { this.invoiceCode = invoiceCode; }
    public String getInvoiceNo() { return invoiceNo; }
    public void setInvoiceNo(String invoiceNo) { this.invoiceNo = invoiceNo; }
    public String getBuyerName() { return buyerName; }
    public void setBuyerName(String buyerName) { this.buyerName = buyerName; }
    public String getBuyerTaxNo() { return buyerTaxNo; }
    public void setBuyerTaxNo(String buyerTaxNo) { this.buyerTaxNo = buyerTaxNo; }
    public Long getAmountCents() { return amountCents; }
    public void setAmountCents(Long amountCents) { this.amountCents = amountCents; }
    public Long getTaxCents() { return taxCents; }
    public void setTaxCents(Long taxCents) { this.taxCents = taxCents; }
    public Long getFileId() { return fileId; }
    public void setFileId(Long fileId) { this.fileId = fileId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public LocalDateTime getIssuedAt() { return issuedAt; }
    public void setIssuedAt(LocalDateTime issuedAt) { this.issuedAt = issuedAt; }
    public LocalDateTime getVoidedAt() { return voidedAt; }
    public void setVoidedAt(LocalDateTime voidedAt) { this.voidedAt = voidedAt; }
    public LocalDateTime getRedDashedAt() { return redDashedAt; }
    public void setRedDashedAt(LocalDateTime redDashedAt) { this.redDashedAt = redDashedAt; }
    public String getAccountingPeriod() { return accountingPeriod; }
    public void setAccountingPeriod(String accountingPeriod) { this.accountingPeriod = accountingPeriod; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public String getInvoiceDirection() { return invoiceDirection; }
    public void setInvoiceDirection(String invoiceDirection) { this.invoiceDirection = invoiceDirection; }
    public Long getOriginalInvoiceId() { return originalInvoiceId; }
    public void setOriginalInvoiceId(Long originalInvoiceId) { this.originalInvoiceId = originalInvoiceId; }
    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }
    public String getExternalInvoiceNo() { return externalInvoiceNo; }
    public void setExternalInvoiceNo(String externalInvoiceNo) { this.externalInvoiceNo = externalInvoiceNo; }
    public String getArchiveRef() { return archiveRef; }
    public void setArchiveRef(String archiveRef) { this.archiveRef = archiveRef; }
    public String getRedFlushReason() { return redFlushReason; }
    public void setRedFlushReason(String redFlushReason) { this.redFlushReason = redFlushReason; }
    public String getActionReason() { return actionReason; }
    public void setActionReason(String actionReason) { this.actionReason = actionReason; }
    public String getActionPeriod() { return actionPeriod; }
    public void setActionPeriod(String actionPeriod) { this.actionPeriod = actionPeriod; }
    public String getExternalActionNo() { return externalActionNo; }
    public void setExternalActionNo(String externalActionNo) { this.externalActionNo = externalActionNo; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
