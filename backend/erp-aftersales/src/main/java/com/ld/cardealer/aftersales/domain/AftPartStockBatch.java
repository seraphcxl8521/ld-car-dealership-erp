package com.ld.cardealer.aftersales.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("aft_part_stock_batch")
public class AftPartStockBatch {

    private Long id;
    private Long tenantId;
    private Long storeId;
    private Long warehouseId;
    private Long partSkuId;
    private String batchNo;
    private String sourceType;
    private Long sourceBizId;
    private Integer initialQty;
    private Integer remainingQty;
    private Long unitCostCents;
    private LocalDateTime receivedAt;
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
    public String getBatchNo() { return batchNo; }
    public void setBatchNo(String batchNo) { this.batchNo = batchNo; }
    public String getSourceType() { return sourceType; }
    public void setSourceType(String sourceType) { this.sourceType = sourceType; }
    public Long getSourceBizId() { return sourceBizId; }
    public void setSourceBizId(Long sourceBizId) { this.sourceBizId = sourceBizId; }
    public Integer getInitialQty() { return initialQty; }
    public void setInitialQty(Integer initialQty) { this.initialQty = initialQty; }
    public Integer getRemainingQty() { return remainingQty; }
    public void setRemainingQty(Integer remainingQty) { this.remainingQty = remainingQty; }
    public Long getUnitCostCents() { return unitCostCents; }
    public void setUnitCostCents(Long unitCostCents) { this.unitCostCents = unitCostCents; }
    public LocalDateTime getReceivedAt() { return receivedAt; }
    public void setReceivedAt(LocalDateTime receivedAt) { this.receivedAt = receivedAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
