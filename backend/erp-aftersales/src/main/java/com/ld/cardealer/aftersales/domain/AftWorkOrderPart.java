package com.ld.cardealer.aftersales.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("aft_work_order_part")
public class AftWorkOrderPart {

    private Long id;
    private Long tenantId;
    private Long storeId;
    private Long woId;
    private Long partSkuId;
    private String partCode;
    private String partName;
    private Integer reqQty;
    private Integer issuedQty;
    private Integer returnedQty;
    private Long salePriceCents;
    private Long fifoCostTotalCents;
    private Long discountCents;
    private Long amountCents;
    private String payerType;
    private Long payerId;
    private Boolean isAddendum;
    private Boolean addendumConfirmed;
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
    public Long getPartSkuId() { return partSkuId; }
    public void setPartSkuId(Long partSkuId) { this.partSkuId = partSkuId; }
    public String getPartCode() { return partCode; }
    public void setPartCode(String partCode) { this.partCode = partCode; }
    public String getPartName() { return partName; }
    public void setPartName(String partName) { this.partName = partName; }
    public Integer getReqQty() { return reqQty; }
    public void setReqQty(Integer reqQty) { this.reqQty = reqQty; }
    public Integer getIssuedQty() { return issuedQty; }
    public void setIssuedQty(Integer issuedQty) { this.issuedQty = issuedQty; }
    public Integer getReturnedQty() { return returnedQty; }
    public void setReturnedQty(Integer returnedQty) { this.returnedQty = returnedQty; }
    public Long getSalePriceCents() { return salePriceCents; }
    public void setSalePriceCents(Long salePriceCents) { this.salePriceCents = salePriceCents; }
    public Long getFifoCostTotalCents() { return fifoCostTotalCents; }
    public void setFifoCostTotalCents(Long fifoCostTotalCents) { this.fifoCostTotalCents = fifoCostTotalCents; }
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
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
