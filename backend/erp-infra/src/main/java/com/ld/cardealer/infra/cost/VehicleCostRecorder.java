package com.ld.cardealer.infra.cost;

public interface VehicleCostRecorder {

    void recordCost(long storeId, long vehicleUnitId, String vin, String costType, String direction,
                    long amountCents, String accountingPeriod, String bizType, long bizId, String remark);
}
