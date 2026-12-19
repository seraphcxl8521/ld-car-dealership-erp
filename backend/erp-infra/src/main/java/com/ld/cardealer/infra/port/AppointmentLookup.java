package com.ld.cardealer.infra.port;

import java.util.Optional;

public interface AppointmentLookup {

    record AppointmentView(long id, long tenantId, long storeId, long customerId,
                           long customerVehicleId, String vin, String plateNo, String status) {
    }

    Optional<AppointmentView> lookup(long appointmentId);

    void markArrived(long appointmentId, long receptionId);
}
