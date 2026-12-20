package com.ld.cardealer.aftersales.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("aft_part_stock_txn")
public class AftPartStockTxn {

    private Long id;
    private Long tenantId;
    private Long storeId;
    private Long warehouseId;
    private Long partSkuId;
    private Long batchId;
    private String txnType;
    private String direction;
    private Integer qty;
    private Long unitCostCents;
    private Long totalCostCents;
    private Integer balanceAfterQty;
    private String bizType;
    private Long bizId;
    private Long bizLineId;
    private Long refTxnId;
    private String bizNo;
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
    public Long getBatchId() { return batchId; }
    public void setBatchId(Long batchId) { this.batchId = batchId; }
    public String getTxnType() { return txnType; }
    public void setTxnType(String txnType) { this.txnType = txnType; }
    public String getDirection() { return direction; }
    public void setDirection(String direction) { this.direction = direction; }
    public Integer getQty() { return qty; }
    public void setQty(Integer qty) { this.qty = qty; }
    public Long getUnitCostCents() { return unitCostCents; }
    public void setUnitCostCents(Long unitCostCents) { this.unitCostCents = unitCostCents; }
    public Long getTotalCostCents() { return totalCostCents; }
    public void setTotalCostCents(Long totalCostCents) { this.totalCostCents = totalCostCents; }
    public Integer getBalanceAfterQty() { return balanceAfterQty; }
    public void setBalanceAfterQty(Integer balanceAfterQty) { this.balanceAfterQty = balanceAfterQty; }
    public String getBizType() { return bizType; }
    public void setBizType(String bizType) { this.bizType = bizType; }
    public Long getBizId() { return bizId; }
    public void setBizId(Long bizId) { this.bizId = bizId; }
    public Long getBizLineId() { return bizLineId; }
    public void setBizLineId(Long bizLineId) { this.bizLineId = bizLineId; }
    public Long getRefTxnId() { return refTxnId; }
    public void setRefTxnId(Long refTxnId) { this.refTxnId = refTxnId; }
    public String getBizNo() { return bizNo; }
    public void setBizNo(String bizNo) { this.bizNo = bizNo; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
