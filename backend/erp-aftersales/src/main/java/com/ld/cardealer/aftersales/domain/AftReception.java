package com.ld.cardealer.aftersales.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("aft_reception")
public class AftReception {

    private Long id;
    private Long tenantId;
    private Long storeId;
    private String receptionNo;
    private Long customerId;
    private Long customerVehicleId;
    private String vin;
    private String plateNo;
    private Long serviceAdvisorId;
    private Integer mileageKm;
    private Integer fuelLevelPct;
    private String ocrRawJson;
    private String inspectionPhotoIdsJson;
    private String damageMarksJson;
    private String customerComplaint;
    private String status;
    private LocalDateTime arrivedAt;
    private LocalDateTime convertedAt;
    private LocalDateTime cancelledAt;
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
    public String getReceptionNo() { return receptionNo; }
    public void setReceptionNo(String receptionNo) { this.receptionNo = receptionNo; }
    public Long getCustomerId() { return customerId; }
    public void setCustomerId(Long customerId) { this.customerId = customerId; }
    public Long getCustomerVehicleId() { return customerVehicleId; }
    public void setCustomerVehicleId(Long customerVehicleId) { this.customerVehicleId = customerVehicleId; }
    public String getVin() { return vin; }
    public void setVin(String vin) { this.vin = vin; }
    public String getPlateNo() { return plateNo; }
    public void setPlateNo(String plateNo) { this.plateNo = plateNo; }
    public Long getServiceAdvisorId() { return serviceAdvisorId; }
    public void setServiceAdvisorId(Long serviceAdvisorId) { this.serviceAdvisorId = serviceAdvisorId; }
    public Integer getMileageKm() { return mileageKm; }
    public void setMileageKm(Integer mileageKm) { this.mileageKm = mileageKm; }
    public Integer getFuelLevelPct() { return fuelLevelPct; }
    public void setFuelLevelPct(Integer fuelLevelPct) { this.fuelLevelPct = fuelLevelPct; }
    public String getOcrRawJson() { return ocrRawJson; }
    public void setOcrRawJson(String ocrRawJson) { this.ocrRawJson = ocrRawJson; }
    public String getInspectionPhotoIdsJson() { return inspectionPhotoIdsJson; }
    public void setInspectionPhotoIdsJson(String inspectionPhotoIdsJson) { this.inspectionPhotoIdsJson = inspectionPhotoIdsJson; }
    public String getDamageMarksJson() { return damageMarksJson; }
    public void setDamageMarksJson(String damageMarksJson) { this.damageMarksJson = damageMarksJson; }
    public String getCustomerComplaint() { return customerComplaint; }
    public void setCustomerComplaint(String customerComplaint) { this.customerComplaint = customerComplaint; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public LocalDateTime getArrivedAt() { return arrivedAt; }
    public void setArrivedAt(LocalDateTime arrivedAt) { this.arrivedAt = arrivedAt; }
    public LocalDateTime getConvertedAt() { return convertedAt; }
    public void setConvertedAt(LocalDateTime convertedAt) { this.convertedAt = convertedAt; }
    public LocalDateTime getCancelledAt() { return cancelledAt; }
    public void setCancelledAt(LocalDateTime cancelledAt) { this.cancelledAt = cancelledAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
