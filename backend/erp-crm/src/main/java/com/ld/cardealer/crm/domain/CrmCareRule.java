package com.ld.cardealer.crm.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("crm_care_rule")
public class CrmCareRule {

    private Long id;
    private Long tenantId;
    private Long storeId;
    private Long brandId;
    private String fuelType;
    private String careType;
    private Integer triggerMonths;
    private Integer triggerKm;
    private Integer advanceDays;
    private String autoTouchChannelsJson;
    private String msgTemplateCode;
    private Integer freqLimitDays;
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
    public Long getBrandId() { return brandId; }
    public void setBrandId(Long brandId) { this.brandId = brandId; }
    public String getFuelType() { return fuelType; }
    public void setFuelType(String fuelType) { this.fuelType = fuelType; }
    public String getCareType() { return careType; }
    public void setCareType(String careType) { this.careType = careType; }
    public Integer getTriggerMonths() { return triggerMonths; }
    public void setTriggerMonths(Integer triggerMonths) { this.triggerMonths = triggerMonths; }
    public Integer getTriggerKm() { return triggerKm; }
    public void setTriggerKm(Integer triggerKm) { this.triggerKm = triggerKm; }
    public Integer getAdvanceDays() { return advanceDays; }
    public void setAdvanceDays(Integer advanceDays) { this.advanceDays = advanceDays; }
    public String getAutoTouchChannelsJson() { return autoTouchChannelsJson; }
    public void setAutoTouchChannelsJson(String autoTouchChannelsJson) { this.autoTouchChannelsJson = autoTouchChannelsJson; }
    public String getMsgTemplateCode() { return msgTemplateCode; }
    public void setMsgTemplateCode(String msgTemplateCode) { this.msgTemplateCode = msgTemplateCode; }
    public Integer getFreqLimitDays() { return freqLimitDays; }
    public void setFreqLimitDays(Integer freqLimitDays) { this.freqLimitDays = freqLimitDays; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
