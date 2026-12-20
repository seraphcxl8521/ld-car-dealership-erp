package com.ld.cardealer.aftersales.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("aft_part_stock")
public class AftPartStock {

    private Long id;
    private Long tenantId;
    private Long storeId;
    private Long warehouseId;
    private Long partSkuId;
    private Integer onHandQty;
    private Integer reservedQty;
    private Integer availableQty;
    private Long totalCostCents;
    private Integer minSafetyQty;
    private Integer maxSafetyQty;
    private LocalDateTime lastOutboundAt;
    private Boolean isFrozen;
    private Integer version;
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
    public Long getWarehouseId() { return warehouseId; }
    public void setWarehouseId(Long warehouseId) { this.warehouseId = warehouseId; }
    public Long getPartSkuId() { return partSkuId; }
    public void setPartSkuId(Long partSkuId) { this.partSkuId = partSkuId; }
    public Integer getOnHandQty() { return onHandQty; }
    public void setOnHandQty(Integer onHandQty) { this.onHandQty = onHandQty; }
    public Integer getReservedQty() { return reservedQty; }
    public void setReservedQty(Integer reservedQty) { this.reservedQty = reservedQty; }
    public Integer getAvailableQty() { return availableQty; }
    public void setAvailableQty(Integer availableQty) { this.availableQty = availableQty; }
    public Long getTotalCostCents() { return totalCostCents; }
    public void setTotalCostCents(Long totalCostCents) { this.totalCostCents = totalCostCents; }
    public Integer getMinSafetyQty() { return minSafetyQty; }
    public void setMinSafetyQty(Integer minSafetyQty) { this.minSafetyQty = minSafetyQty; }
    public Integer getMaxSafetyQty() { return maxSafetyQty; }
    public void setMaxSafetyQty(Integer maxSafetyQty) { this.maxSafetyQty = maxSafetyQty; }
    public LocalDateTime getLastOutboundAt() { return lastOutboundAt; }
    public void setLastOutboundAt(LocalDateTime lastOutboundAt) { this.lastOutboundAt = lastOutboundAt; }
    public Boolean getIsFrozen() { return isFrozen; }
    public void setIsFrozen(Boolean isFrozen) { this.isFrozen = isFrozen; }
    public Integer getVersion() { return version; }
    public void setVersion(Integer version) { this.version = version; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
