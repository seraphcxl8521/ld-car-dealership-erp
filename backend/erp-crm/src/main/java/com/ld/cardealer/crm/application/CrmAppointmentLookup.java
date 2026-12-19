package com.ld.cardealer.crm.application;

import com.ld.cardealer.crm.domain.CrmServiceAppointment;
import com.ld.cardealer.infra.port.AppointmentLookup;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
public class CrmAppointmentLookup implements AppointmentLookup {

    private final CrmCareService careService;

    public CrmAppointmentLookup(CrmCareService careService) {
        this.careService = careService;
    }

    @Override
    public Optional<AppointmentView> lookup(long appointmentId) {
        CrmServiceAppointment appointment = careService.findAppointment(appointmentId);
        return Optional.of(new AppointmentView(appointment.getId(), appointment.getTenantId(),
                appointment.getStoreId(), appointment.getCustomerId(),
                appointment.getCustomerVehicleId(), appointment.getVin(),
                appointment.getPlateNo(), appointment.getStatus()));
    }

    @Override
    public void markArrived(long appointmentId, long receptionId) {
        careService.markAppointmentArrived(appointmentId, receptionId);
    }
}
