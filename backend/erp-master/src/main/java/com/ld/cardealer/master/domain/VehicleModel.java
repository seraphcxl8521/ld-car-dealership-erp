package com.ld.cardealer.master.domain;

import com.baomidou.mybatisplus.annotation.TableName;

@TableName("mst_vehicle_model")
public class VehicleModel {

    private Long id;
    private Long tenantId;
    private String modelCode;
    private String modelName;
    private Long msrpCents;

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

    public String getModelCode() {
        return modelCode;
    }

    public void setModelCode(String modelCode) {
        this.modelCode = modelCode;
    }

    public String getModelName() {
        return modelName;
    }

    public void setModelName(String modelName) {
        this.modelName = modelName;
    }

    public Long getMsrpCents() {
        return msrpCents;
    }

    public void setMsrpCents(Long msrpCents) {
        this.msrpCents = msrpCents;
    }
}
