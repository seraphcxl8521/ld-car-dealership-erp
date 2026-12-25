package com.ld.cardealer.sales.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDate;
import java.time.LocalDateTime;

@TableName("sal_order")
public class SalesOrder {

    private Long id;
    private Long tenantId;
    private Long storeId;
    private String orderNo;
    private Long customerId;
    private Long salesConsultantId;
    private Long vehicleUnitId;
    private Long vehicleSkuId;
    private String vin;
    private Long vehicleSalePriceCents;
    private Long paidAmountCents;
    private String status;
    private String orderMode;
    private String paymentMethod;
    private Long financeApprovalFileId;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
    private LocalDateTime deliveredAt;
    private LocalDateTime signedAt;
    private LocalDateTime depositPaidAt;
    private LocalDateTime fullPaidAt;
    private LocalDateTime deliveryApprovedAt;
    private LocalDate expectedDeliveryDate;
    private LocalDateTime cancelledAt;
    private Long leadId;
    private Long sourceChannelId;
    private Long sourceCampaignId;
    private Long referrerCustomerId;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public Long getStoreId() {
        return storeId;
    }

    public void setStoreId(Long storeId) {
        this.storeId = storeId;
    }

    public String getOrderNo() {
        return orderNo;
    }

    public void setOrderNo(String orderNo) {
        this.orderNo = orderNo;
    }

    public Long getCustomerId() {
        return customerId;
    }

    public void setCustomerId(Long customerId) {
        this.customerId = customerId;
    }

    public Long getSalesConsultantId() {
        return salesConsultantId;
    }

    public void setSalesConsultantId(Long salesConsultantId) {
        this.salesConsultantId = salesConsultantId;
    }

    public Long getVehicleUnitId() {
        return vehicleUnitId;
    }

    public void setVehicleUnitId(Long vehicleUnitId) {
        this.vehicleUnitId = vehicleUnitId;
    }

    public Long getVehicleSkuId() {
        return vehicleSkuId;
    }

    public void setVehicleSkuId(Long vehicleSkuId) {
        this.vehicleSkuId = vehicleSkuId;
    }

    public String getVin() {
        return vin;
    }

    public void setVin(String vin) {
        this.vin = vin;
    }

    public Long getVehicleSalePriceCents() {
        return vehicleSalePriceCents;
    }

    public void setVehicleSalePriceCents(Long vehicleSalePriceCents) {
        this.vehicleSalePriceCents = vehicleSalePriceCents;
    }

    public Long getPaidAmountCents() {
        return paidAmountCents;
    }

    public void setPaidAmountCents(Long paidAmountCents) {
        this.paidAmountCents = paidAmountCents;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getOrderMode() {
        return orderMode;
    }

    public void setOrderMode(String orderMode) {
        this.orderMode = orderMode;
    }

    public String getPaymentMethod() {
        return paymentMethod;
    }

    public void setPaymentMethod(String paymentMethod) {
        this.paymentMethod = paymentMethod;
    }

    public Long getFinanceApprovalFileId() {
        return financeApprovalFileId;
    }

    public void setFinanceApprovalFileId(Long financeApprovalFileId) {
        this.financeApprovalFileId = financeApprovalFileId;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getDeliveredAt() {
        return deliveredAt;
    }

    public void setDeliveredAt(LocalDateTime deliveredAt) {
        this.deliveredAt = deliveredAt;
    }

    public LocalDateTime getSignedAt() { return signedAt; }
    public void setSignedAt(LocalDateTime signedAt) { this.signedAt = signedAt; }
    public LocalDateTime getDepositPaidAt() { return depositPaidAt; }
    public void setDepositPaidAt(LocalDateTime depositPaidAt) { this.depositPaidAt = depositPaidAt; }
    public LocalDateTime getFullPaidAt() { return fullPaidAt; }
    public void setFullPaidAt(LocalDateTime fullPaidAt) { this.fullPaidAt = fullPaidAt; }
    public LocalDateTime getDeliveryApprovedAt() { return deliveryApprovedAt; }
    public void setDeliveryApprovedAt(LocalDateTime deliveryApprovedAt) { this.deliveryApprovedAt = deliveryApprovedAt; }
    public LocalDate getExpectedDeliveryDate() { return expectedDeliveryDate; }
    public void setExpectedDeliveryDate(LocalDate expectedDeliveryDate) { this.expectedDeliveryDate = expectedDeliveryDate; }
    public LocalDateTime getCancelledAt() { return cancelledAt; }
    public void setCancelledAt(LocalDateTime cancelledAt) { this.cancelledAt = cancelledAt; }

    public Long getLeadId() { return leadId; }
    public void setLeadId(Long leadId) { this.leadId = leadId; }
    public Long getSourceChannelId() { return sourceChannelId; }
    public void setSourceChannelId(Long sourceChannelId) { this.sourceChannelId = sourceChannelId; }
    public Long getSourceCampaignId() { return sourceCampaignId; }
    public void setSourceCampaignId(Long sourceCampaignId) { this.sourceCampaignId = sourceCampaignId; }
    public Long getReferrerCustomerId() { return referrerCustomerId; }
    public void setReferrerCustomerId(Long referrerCustomerId) { this.referrerCustomerId = referrerCustomerId; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
