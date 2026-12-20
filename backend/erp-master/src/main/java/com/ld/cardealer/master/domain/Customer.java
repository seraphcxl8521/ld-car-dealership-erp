package com.ld.cardealer.master.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDate;
import java.time.LocalDateTime;

@TableName("mst_customer")
public class Customer {

    private Long id;
    private Long tenantId;
    private String customerNo;
    private String customerName;
    private String mobile;
    private String idCardNo;
    @JsonIgnore
    private String mobileHash;
    @JsonIgnore
    private String idCardHash;
    private String customerType;
    private LocalDate birthday;
    private Long sourceStoreId;
    private Long firstChannelId;
    private Long firstCampaignId;
    private Long referrerCustomerId;
    private Boolean doNotDisturb;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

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

    public String getCustomerNo() {
        return customerNo;
    }

    public void setCustomerNo(String customerNo) {
        this.customerNo = customerNo;
    }

    public String getCustomerName() {
        return customerName;
    }

    public void setCustomerName(String customerName) {
        this.customerName = customerName;
    }

    public String getMobile() {
        return mobile;
    }

    public void setMobile(String mobile) {
        this.mobile = mobile;
    }

    public String getIdCardNo() {
        return idCardNo;
    }

    public void setIdCardNo(String idCardNo) {
        this.idCardNo = idCardNo;
    }

    public String getMobileHash() { return mobileHash; }
    public void setMobileHash(String mobileHash) { this.mobileHash = mobileHash; }
    public String getIdCardHash() { return idCardHash; }
    public void setIdCardHash(String idCardHash) { this.idCardHash = idCardHash; }

    public String getCustomerType() { return customerType; }
    public void setCustomerType(String customerType) { this.customerType = customerType; }
    public LocalDate getBirthday() { return birthday; }
    public void setBirthday(LocalDate birthday) { this.birthday = birthday; }
    public Long getSourceStoreId() { return sourceStoreId; }
    public void setSourceStoreId(Long sourceStoreId) { this.sourceStoreId = sourceStoreId; }
    public Long getFirstChannelId() { return firstChannelId; }
    public void setFirstChannelId(Long firstChannelId) { this.firstChannelId = firstChannelId; }
    public Long getFirstCampaignId() { return firstCampaignId; }
    public void setFirstCampaignId(Long firstCampaignId) { this.firstCampaignId = firstCampaignId; }
    public Long getReferrerCustomerId() { return referrerCustomerId; }
    public void setReferrerCustomerId(Long referrerCustomerId) { this.referrerCustomerId = referrerCustomerId; }
    public Boolean getDoNotDisturb() { return doNotDisturb; }
    public void setDoNotDisturb(Boolean doNotDisturb) { this.doNotDisturb = doNotDisturb; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
