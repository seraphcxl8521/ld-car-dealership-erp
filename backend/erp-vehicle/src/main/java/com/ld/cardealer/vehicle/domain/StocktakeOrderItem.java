package com.ld.cardealer.vehicle.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("veh_stocktake_order_item")
public class StocktakeOrderItem {

    private Long id;
    private Long tenantId;
    private Long storeId;
    private Long stocktakeId;
    private Long vehicleUnitId;
    private String vin;
    private Boolean bookPresent;
    private Boolean countedPresent;
    private String diffType;
    private String remark;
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
    public Long getStocktakeId() { return stocktakeId; }
    public void setStocktakeId(Long stocktakeId) { this.stocktakeId = stocktakeId; }
    public Long getVehicleUnitId() { return vehicleUnitId; }
    public void setVehicleUnitId(Long vehicleUnitId) { this.vehicleUnitId = vehicleUnitId; }
    public String getVin() { return vin; }
    public void setVin(String vin) { this.vin = vin; }
    public Boolean getBookPresent() { return bookPresent; }
    public void setBookPresent(Boolean bookPresent) { this.bookPresent = bookPresent; }
    public Boolean getCountedPresent() { return countedPresent; }
    public void setCountedPresent(Boolean countedPresent) { this.countedPresent = countedPresent; }
    public String getDiffType() { return diffType; }
    public void setDiffType(String diffType) { this.diffType = diffType; }
    public String getRemark() { return remark; }
    public void setRemark(String remark) { this.remark = remark; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
