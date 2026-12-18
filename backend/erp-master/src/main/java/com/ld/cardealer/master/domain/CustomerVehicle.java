package com.ld.cardealer.master.domain;

import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("mst_customer_vehicle")
public class CustomerVehicle {

    private Long id;
    private Long tenantId;
    private String vin;
    private Long customerId;
    private Long vehicleSkuId;
    private String brandName;
    private String modelName;
    private String sourceType;
    private Long soldStoreId;
    private Long soldOrderId;
    private LocalDateTime deliveredAt;
    private LocalDateTime createdAt;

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

    public String getVin() {
        return vin;
    }

    public void setVin(String vin) {
        this.vin = vin;
    }

    public Long getCustomerId() {
        return customerId;
    }

    public void setCustomerId(Long customerId) {
        this.customerId = customerId;
    }

    public Long getVehicleSkuId() {
        return vehicleSkuId;
    }

    public void setVehicleSkuId(Long vehicleSkuId) {
        this.vehicleSkuId = vehicleSkuId;
    }

    public String getBrandName() {
        return brandName;
    }

    public void setBrandName(String brandName) {
        this.brandName = brandName;
    }

    public String getModelName() {
        return modelName;
    }

    public void setModelName(String modelName) {
        this.modelName = modelName;
    }

    public String getSourceType() {
        return sourceType;
    }

    public void setSourceType(String sourceType) {
        this.sourceType = sourceType;
    }

    public Long getSoldStoreId() {
        return soldStoreId;
    }

    public void setSoldStoreId(Long soldStoreId) {
        this.soldStoreId = soldStoreId;
    }

    public Long getSoldOrderId() {
        return soldOrderId;
    }

    public void setSoldOrderId(Long soldOrderId) {
        this.soldOrderId = soldOrderId;
    }

    public LocalDateTime getDeliveredAt() {
        return deliveredAt;
    }

    public void setDeliveredAt(LocalDateTime deliveredAt) {
        this.deliveredAt = deliveredAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
