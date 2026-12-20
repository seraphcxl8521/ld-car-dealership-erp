package com.ld.cardealer.aftersales.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("aft_work_order_labor")
public class AftWorkOrderLabor {

    private Long id;
    private Long tenantId;
    private Long storeId;
    private Long woId;
    private String laborCode;
    private String laborName;
    private BigDecimal stdHours;
    private Long hourPriceCents;
    private Long discountCents;
    private Long amountCents;
    private String payerType;
    private Long payerId;
    private Boolean isAddendum;
    private Boolean addendumConfirmed;
    private Long technicianId;
    private String status;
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
    public Long getWoId() { return woId; }
    public void setWoId(Long woId) { this.woId = woId; }
    public String getLaborCode() { return laborCode; }
    public void setLaborCode(String laborCode) { this.laborCode = laborCode; }
    public String getLaborName() { return laborName; }
    public void setLaborName(String laborName) { this.laborName = laborName; }
    public BigDecimal getStdHours() { return stdHours; }
    public void setStdHours(BigDecimal stdHours) { this.stdHours = stdHours; }
    public Long getHourPriceCents() { return hourPriceCents; }
    public void setHourPriceCents(Long hourPriceCents) { this.hourPriceCents = hourPriceCents; }
    public Long getDiscountCents() { return discountCents; }
    public void setDiscountCents(Long discountCents) { this.discountCents = discountCents; }
    public Long getAmountCents() { return amountCents; }
    public void setAmountCents(Long amountCents) { this.amountCents = amountCents; }
    public String getPayerType() { return payerType; }
    public void setPayerType(String payerType) { this.payerType = payerType; }
    public Long getPayerId() { return payerId; }
    public void setPayerId(Long payerId) { this.payerId = payerId; }
    public Boolean getIsAddendum() { return isAddendum; }
    public void setIsAddendum(Boolean isAddendum) { this.isAddendum = isAddendum; }
    public Boolean getAddendumConfirmed() { return addendumConfirmed; }
    public void setAddendumConfirmed(Boolean addendumConfirmed) { this.addendumConfirmed = addendumConfirmed; }
    public Long getTechnicianId() { return technicianId; }
    public void setTechnicianId(Long technicianId) { this.technicianId = technicianId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
