package com.ld.cardealer.crm.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("crm_service_appointment")
public class CrmServiceAppointment {

    private Long id;
    private Long tenantId;
    private Long storeId;
    private String apptNo;
    private Long careTaskId;
    private Long customerId;
    private Long customerVehicleId;
    private String vin;
    private String plateNo;
    private Long serviceAdvisorId;
    private LocalDateTime appointedAt;
    private String serviceType;
    private String remark;
    private String status;
    private Long receptionId;
    private LocalDateTime arrivedAt;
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
    public String getApptNo() { return apptNo; }
    public void setApptNo(String apptNo) { this.apptNo = apptNo; }
    public Long getCareTaskId() { return careTaskId; }
    public void setCareTaskId(Long careTaskId) { this.careTaskId = careTaskId; }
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
    public LocalDateTime getAppointedAt() { return appointedAt; }
    public void setAppointedAt(LocalDateTime appointedAt) { this.appointedAt = appointedAt; }
    public String getServiceType() { return serviceType; }
    public void setServiceType(String serviceType) { this.serviceType = serviceType; }
    public String getRemark() { return remark; }
    public void setRemark(String remark) { this.remark = remark; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Long getReceptionId() { return receptionId; }
    public void setReceptionId(Long receptionId) { this.receptionId = receptionId; }
    public LocalDateTime getArrivedAt() { return arrivedAt; }
    public void setArrivedAt(LocalDateTime arrivedAt) { this.arrivedAt = arrivedAt; }
    public LocalDateTime getCancelledAt() { return cancelledAt; }
    public void setCancelledAt(LocalDateTime cancelledAt) { this.cancelledAt = cancelledAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
