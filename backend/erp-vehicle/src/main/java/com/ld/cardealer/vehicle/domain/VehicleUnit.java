package com.ld.cardealer.vehicle.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("veh_vehicle_unit")
public class VehicleUnit {

    private Long id;
    private Long tenantId;
    private Long storeId;
    private String vin;
    private Long vehicleSkuId;
    private Long purchasePriceCents;
    private String certStatus;
    private String status;
    private String damageStatus;
    private String pdiStatus;
    private String lockedBizType;
    private Long lockedBizId;
    private LocalDateTime lockExpireAt;
    private LocalDateTime inboundAt;
    private LocalDateTime deliveredAt;
    private Integer version;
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

    public Long getStoreId() {
        return storeId;
    }

    public void setStoreId(Long storeId) {
        this.storeId = storeId;
    }

    public String getVin() {
        return vin;
    }

    public void setVin(String vin) {
        this.vin = vin;
    }

    public Long getVehicleSkuId() {
        return vehicleSkuId;
    }

    public void setVehicleSkuId(Long vehicleSkuId) {
        this.vehicleSkuId = vehicleSkuId;
    }

    public Long getPurchasePriceCents() {
        return purchasePriceCents;
    }

    public void setPurchasePriceCents(Long purchasePriceCents) {
        this.purchasePriceCents = purchasePriceCents;
    }

    public String getCertStatus() {
        return certStatus;
    }

    public void setCertStatus(String certStatus) {
        this.certStatus = certStatus;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getDamageStatus() {
        return damageStatus;
    }

    public void setDamageStatus(String damageStatus) {
        this.damageStatus = damageStatus;
    }

    public String getPdiStatus() {
        return pdiStatus;
    }

    public void setPdiStatus(String pdiStatus) {
        this.pdiStatus = pdiStatus;
    }

    public String getLockedBizType() {
        return lockedBizType;
    }

    public void setLockedBizType(String lockedBizType) {
        this.lockedBizType = lockedBizType;
    }

    public Long getLockedBizId() {
        return lockedBizId;
    }

    public void setLockedBizId(Long lockedBizId) {
        this.lockedBizId = lockedBizId;
    }

    public LocalDateTime getLockExpireAt() {
        return lockExpireAt;
    }

    public void setLockExpireAt(LocalDateTime lockExpireAt) {
        this.lockExpireAt = lockExpireAt;
    }

    public LocalDateTime getInboundAt() {
        return inboundAt;
    }

    public void setInboundAt(LocalDateTime inboundAt) {
        this.inboundAt = inboundAt;
    }

    public LocalDateTime getDeliveredAt() {
        return deliveredAt;
    }

    public void setDeliveredAt(LocalDateTime deliveredAt) {
        this.deliveredAt = deliveredAt;
    }

    public Integer getVersion() {
        return version;
    }

    public void setVersion(Integer version) {
        this.version = version;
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
