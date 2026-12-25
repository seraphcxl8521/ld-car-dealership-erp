package com.ld.cardealer.aftersales.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("aft_work_order")
public class AftWorkOrder {

    private Long id;
    private Long tenantId;
    private Long storeId;
    private String woNo;
    private Long receptionId;
    private Long origWoId;
    private Long customerId;
    private Long customerVehicleId;
    private String vin;
    private String plateNo;
    private Long serviceAdvisorId;
    private String repairType;
    private Boolean isWaitingParts;
    private Boolean hasPendingAddendum;
    private Long claimDocFileId;
    private Long laborTotalCents;
    private Long partTotalCents;
    private Long discountCents;
    private Long discountApprovalId;
    private Long receivableTotalCents;
    private Long paidTotalCents;
    private String status;
    private LocalDateTime dispatchedAt;
    private LocalDateTime repairStartedAt;
    private LocalDateTime promisedFinishAt;
    private Long qcBy;
    private LocalDateTime qcAt;
    private LocalDateTime settledAt;
    private LocalDateTime closedAt;
    private LocalDateTime cancelledAt;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
    @TableField(exist = false)
    private String customerName;
    @TableField(exist = false)
    private Long partCostTotalCents;
    @TableField(exist = false)
    private String customerMobileMasked;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
    public Long getStoreId() { return storeId; }
    public void setStoreId(Long storeId) { this.storeId = storeId; }
    public String getWoNo() { return woNo; }
    public void setWoNo(String woNo) { this.woNo = woNo; }
    public Long getReceptionId() { return receptionId; }
    public void setReceptionId(Long receptionId) { this.receptionId = receptionId; }
    public Long getOrigWoId() { return origWoId; }
    public void setOrigWoId(Long origWoId) { this.origWoId = origWoId; }
    public Long getCustomerId() { return customerId; }
    public void setCustomerId(Long customerId) { this.customerId = customerId; }
    public Long getCustomerVehicleId() { return customerVehicleId; }
    public void setCustomerVehicleId(Long customerVehicleId) { this.customerVehicleId = customerVehicleId; }
    public String getVin() { return vin; }
    public void setVin(String vin) { this.vin = vin; }
    public String getPlateNo() { return plateNo; }
    public void setPlateNo(String plateNo) { this.plateNo = plateNo; }
    public Long getServiceAdvisorId() { return serviceAdvisorId; }
    public void setServiceAdvisorId(Long serviceAdvisorId) { this.serviceAdvisorId = serviceAdvisorId; }
    public String getRepairType() { return repairType; }
    public void setRepairType(String repairType) { this.repairType = repairType; }
    public Boolean getIsWaitingParts() { return isWaitingParts; }
    public void setIsWaitingParts(Boolean isWaitingParts) { this.isWaitingParts = isWaitingParts; }
    public Boolean getHasPendingAddendum() { return hasPendingAddendum; }
    public void setHasPendingAddendum(Boolean hasPendingAddendum) { this.hasPendingAddendum = hasPendingAddendum; }
    public Long getClaimDocFileId() { return claimDocFileId; }
    public void setClaimDocFileId(Long claimDocFileId) { this.claimDocFileId = claimDocFileId; }
    public Long getLaborTotalCents() { return laborTotalCents; }
    public void setLaborTotalCents(Long laborTotalCents) { this.laborTotalCents = laborTotalCents; }
    public Long getPartTotalCents() { return partTotalCents; }
    public void setPartTotalCents(Long partTotalCents) { this.partTotalCents = partTotalCents; }
    public Long getDiscountCents() { return discountCents; }
    public void setDiscountCents(Long discountCents) { this.discountCents = discountCents; }
    public Long getDiscountApprovalId() { return discountApprovalId; }
    public void setDiscountApprovalId(Long discountApprovalId) { this.discountApprovalId = discountApprovalId; }
    public Long getReceivableTotalCents() { return receivableTotalCents; }
    public void setReceivableTotalCents(Long receivableTotalCents) { this.receivableTotalCents = receivableTotalCents; }
    public Long getPaidTotalCents() { return paidTotalCents; }
    public void setPaidTotalCents(Long paidTotalCents) { this.paidTotalCents = paidTotalCents; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public LocalDateTime getDispatchedAt() { return dispatchedAt; }
    public void setDispatchedAt(LocalDateTime dispatchedAt) { this.dispatchedAt = dispatchedAt; }
    public LocalDateTime getRepairStartedAt() { return repairStartedAt; }
    public void setRepairStartedAt(LocalDateTime repairStartedAt) { this.repairStartedAt = repairStartedAt; }
    public LocalDateTime getPromisedFinishAt() { return promisedFinishAt; }
    public void setPromisedFinishAt(LocalDateTime promisedFinishAt) { this.promisedFinishAt = promisedFinishAt; }
    public Long getQcBy() { return qcBy; }
    public void setQcBy(Long qcBy) { this.qcBy = qcBy; }
    public LocalDateTime getQcAt() { return qcAt; }
    public void setQcAt(LocalDateTime qcAt) { this.qcAt = qcAt; }
    public LocalDateTime getSettledAt() { return settledAt; }
    public void setSettledAt(LocalDateTime settledAt) { this.settledAt = settledAt; }
    public LocalDateTime getClosedAt() { return closedAt; }
    public void setClosedAt(LocalDateTime closedAt) { this.closedAt = closedAt; }
    public LocalDateTime getCancelledAt() { return cancelledAt; }
    public void setCancelledAt(LocalDateTime cancelledAt) { this.cancelledAt = cancelledAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }
    public Long getPartCostTotalCents() { return partCostTotalCents; }
    public void setPartCostTotalCents(Long partCostTotalCents) { this.partCostTotalCents = partCostTotalCents; }
    public String getCustomerMobileMasked() { return customerMobileMasked; }
    public void setCustomerMobileMasked(String customerMobileMasked) { this.customerMobileMasked = customerMobileMasked; }
}
