package com.ld.cardealer.vehicle.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("veh_transfer_order_item")
public class TransferOrderItem {

    private Long id;
    private Long tenantId;
    private Long storeId;
    private Long transferOrderId;
    private Long vehicleUnitId;
    private String vin;
    private Long vehicleSkuId;
    private Long costCents;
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
    public Long getTransferOrderId() { return transferOrderId; }
    public void setTransferOrderId(Long transferOrderId) { this.transferOrderId = transferOrderId; }
    public Long getVehicleUnitId() { return vehicleUnitId; }
    public void setVehicleUnitId(Long vehicleUnitId) { this.vehicleUnitId = vehicleUnitId; }
    public String getVin() { return vin; }
    public void setVin(String vin) { this.vin = vin; }
    public Long getVehicleSkuId() { return vehicleSkuId; }
    public void setVehicleSkuId(Long vehicleSkuId) { this.vehicleSkuId = vehicleSkuId; }
    public Long getCostCents() { return costCents; }
    public void setCostCents(Long costCents) { this.costCents = costCents; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
