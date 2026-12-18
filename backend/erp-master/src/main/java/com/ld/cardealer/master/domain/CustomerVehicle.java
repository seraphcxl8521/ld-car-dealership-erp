package com.ld.cardealer.master.domain;

import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("mst_customer_vehicle")
public class CustomerVehicle {

    private Long id;
    private Long tenantId;
    private String vin;
    private Long customerId;
    private Long modelId;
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

    public Long getModelId() {
        return modelId;
    }

    public void setModelId(Long modelId) {
        this.modelId = modelId;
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
