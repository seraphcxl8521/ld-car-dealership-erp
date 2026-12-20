package com.ld.cardealer.master.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("mst_vehicle_sku")
public class VehicleSku {

    private Long id;
    private Long tenantId;
    private Long spuId;
    private String skuCode;
    private String skuName;
    private Integer modelYear;
    private String fuelType;
    private String trimName;
    private Long msrpCents;
    private Long minRetailPriceCents;
    private Long maxRetailPriceCents;
    private String approvalStatus;
    private String status;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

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

    public Long getSpuId() {
        return spuId;
    }

    public void setSpuId(Long spuId) {
        this.spuId = spuId;
    }

    public String getSkuCode() {
        return skuCode;
    }

    public void setSkuCode(String skuCode) {
        this.skuCode = skuCode;
    }

    public String getSkuName() {
        return skuName;
    }

    public void setSkuName(String skuName) {
        this.skuName = skuName;
    }

    public Integer getModelYear() {
        return modelYear;
    }

    public void setModelYear(Integer modelYear) {
        this.modelYear = modelYear;
    }

    public String getFuelType() {
        return fuelType;
    }

    public void setFuelType(String fuelType) {
        this.fuelType = fuelType;
    }

    public String getTrimName() {
        return trimName;
    }

    public void setTrimName(String trimName) {
        this.trimName = trimName;
    }

    public Long getMsrpCents() {
        return msrpCents;
    }

    public void setMsrpCents(Long msrpCents) {
        this.msrpCents = msrpCents;
    }

    public Long getMinRetailPriceCents() {
        return minRetailPriceCents;
    }

    public void setMinRetailPriceCents(Long minRetailPriceCents) {
        this.minRetailPriceCents = minRetailPriceCents;
    }

    public Long getMaxRetailPriceCents() {
        return maxRetailPriceCents;
    }

    public void setMaxRetailPriceCents(Long maxRetailPriceCents) {
        this.maxRetailPriceCents = maxRetailPriceCents;
    }

    public String getApprovalStatus() {
        return approvalStatus;
    }

    public void setApprovalStatus(String approvalStatus) {
        this.approvalStatus = approvalStatus;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
