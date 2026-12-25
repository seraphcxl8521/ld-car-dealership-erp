package com.ld.cardealer.crm.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("crm_lead")
public class CrmLead {

    private Long id;
    private Long tenantId;
    private Long storeId;
    private String leadNo;
    private Long customerId;
    private String customerName;
    private String mobile;
    private Long channelId;
    private Long campaignId;
    private Long referrerCustomerId;
    private Long intentionVehicleSkuId;
    private String intentionLevel;
    private Long ownerUserId;
    private String status;
    private Boolean isGroupDuplicate;
    private LocalDateTime nextFollowAt;
    private LocalDateTime firstFollowedAt;
    private LocalDateTime lastFollowedAt;
    private LocalDateTime convertedAt;
    private LocalDateTime lostAt;
    private Long convertedOrderId;
    private String lostReason;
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
    public String getLeadNo() { return leadNo; }
    public void setLeadNo(String leadNo) { this.leadNo = leadNo; }
    public Long getCustomerId() { return customerId; }
    public void setCustomerId(Long customerId) { this.customerId = customerId; }
    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }
    public String getMobile() { return mobile; }
    public void setMobile(String mobile) { this.mobile = mobile; }
    public Long getChannelId() { return channelId; }
    public void setChannelId(Long channelId) { this.channelId = channelId; }
    public Long getCampaignId() { return campaignId; }
    public void setCampaignId(Long campaignId) { this.campaignId = campaignId; }
    public Long getReferrerCustomerId() { return referrerCustomerId; }
    public void setReferrerCustomerId(Long referrerCustomerId) { this.referrerCustomerId = referrerCustomerId; }
    public Long getIntentionVehicleSkuId() { return intentionVehicleSkuId; }
    public void setIntentionVehicleSkuId(Long intentionVehicleSkuId) { this.intentionVehicleSkuId = intentionVehicleSkuId; }
    public String getIntentionLevel() { return intentionLevel; }
    public void setIntentionLevel(String intentionLevel) { this.intentionLevel = intentionLevel; }
    public Long getOwnerUserId() { return ownerUserId; }
    public void setOwnerUserId(Long ownerUserId) { this.ownerUserId = ownerUserId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Boolean getIsGroupDuplicate() { return isGroupDuplicate; }
    public void setIsGroupDuplicate(Boolean isGroupDuplicate) { this.isGroupDuplicate = isGroupDuplicate; }
    public LocalDateTime getNextFollowAt() { return nextFollowAt; }
    public void setNextFollowAt(LocalDateTime nextFollowAt) { this.nextFollowAt = nextFollowAt; }
    public LocalDateTime getFirstFollowedAt() { return firstFollowedAt; }
    public void setFirstFollowedAt(LocalDateTime firstFollowedAt) { this.firstFollowedAt = firstFollowedAt; }
    public LocalDateTime getLastFollowedAt() { return lastFollowedAt; }
    public void setLastFollowedAt(LocalDateTime lastFollowedAt) { this.lastFollowedAt = lastFollowedAt; }
    public LocalDateTime getConvertedAt() { return convertedAt; }
    public void setConvertedAt(LocalDateTime convertedAt) { this.convertedAt = convertedAt; }
    public LocalDateTime getLostAt() { return lostAt; }
    public void setLostAt(LocalDateTime lostAt) { this.lostAt = lostAt; }
    public Long getConvertedOrderId() { return convertedOrderId; }
    public void setConvertedOrderId(Long convertedOrderId) { this.convertedOrderId = convertedOrderId; }
    public String getLostReason() { return lostReason; }
    public void setLostReason(String lostReason) { this.lostReason = lostReason; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
