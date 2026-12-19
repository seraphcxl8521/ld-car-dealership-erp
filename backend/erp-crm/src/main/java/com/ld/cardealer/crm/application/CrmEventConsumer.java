package com.ld.cardealer.crm.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.common.BizException;
import com.ld.cardealer.crm.domain.CrmProcessedEvent;
import com.ld.cardealer.crm.infrastructure.CrmProcessedEventMapper;
import com.ld.cardealer.infra.outbox.OutboxEvent;
import com.ld.cardealer.infra.tenant.TenantContext;
import com.ld.cardealer.master.api.CustomerVehicleFacade;
import com.ld.cardealer.master.domain.CustomerVehicle;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

@Service
public class CrmEventConsumer {

    private final CrmProcessedEventMapper processedEventMapper;
    private final CustomerVehicleFacade customerVehicleFacade;
    private final CrmCareService careService;
    private final ObjectMapper objectMapper;

    public CrmEventConsumer(CrmProcessedEventMapper processedEventMapper,
                            CustomerVehicleFacade customerVehicleFacade,
                            CrmCareService careService, ObjectMapper objectMapper) {
        this.processedEventMapper = processedEventMapper;
        this.customerVehicleFacade = customerVehicleFacade;
        this.careService = careService;
        this.objectMapper = objectMapper;
    }

    @EventListener
    @Transactional
    public void onOutboxEvent(OutboxEvent event) {
        TenantContext.CurrentUser current = TenantContext.require();
        if (event.tenantId() != current.tenantId()) {
            return;
        }
        Long processed = processedEventMapper.selectCount(new LambdaQueryWrapper<CrmProcessedEvent>()
                .eq(CrmProcessedEvent::getTenantId, event.tenantId())
                .eq(CrmProcessedEvent::getBizKey, event.bizKey()));
        if (processed != null && processed > 0) {
            return;
        }
        JsonNode payload;
        try {
            payload = objectMapper.readTree(event.payloadJson());
            if (payload != null && payload.isTextual()) {
                payload = objectMapper.readTree(payload.asText());
            }
        } catch (Exception ex) {
            throw new IllegalStateException("Invalid CRM event payload", ex);
        }
        switch (event.eventType()) {
            case "VehicleDeliveredEvent" -> handleVehicleDelivered(event, payload);
            case "WorkOrderClosedEvent" -> handleWorkOrderClosed(event, payload);
            default -> {
                return;
            }
        }
        CrmProcessedEvent record = new CrmProcessedEvent();
        record.setId(IdWorker.getId());
        record.setTenantId(event.tenantId());
        record.setStoreId(event.storeId());
        record.setEventType(event.eventType());
        record.setBizKey(event.bizKey());
        record.setProcessedAt(LocalDateTime.now());
        processedEventMapper.insert(record);
    }

    private void handleVehicleDelivered(OutboxEvent event, JsonNode payload) {
        long customerVehicleId = payload.path("customerVehicleId").asLong();
        long customerId = payload.path("customerId").asLong();
        String vin = payload.path("vin").asText();
        long storeId = payload.path("storeId").asLong(event.storeId());
        LocalDateTime deliveredAt = parseDateTime(payload.path("deliveredAt").asText(null));
        if (deliveredAt == null) {
            deliveredAt = LocalDateTime.now();
        }
        CustomerVehicle vehicle = customerVehicleFacade.requireById(customerVehicleId);
        careService.generateTask(event.tenantId(), storeId, "DELIVERY_FOLLOW_UP",
                "DELIVERY_3D-" + deliveredAt.toLocalDate().toString().replace("-", ""),
                customerId, customerVehicleId, vin, deliveredAt.toLocalDate().plusDays(3));
        careService.generateTask(event.tenantId(), storeId, "DELIVERY_FOLLOW_UP",
                "DELIVERY_7D-" + deliveredAt.toLocalDate().toString().replace("-", ""),
                customerId, customerVehicleId, vin, deliveredAt.toLocalDate().plusDays(7));
    }

    private void handleWorkOrderClosed(OutboxEvent event, JsonNode payload) {
        long woId = payload.path("woId").asLong();
        long customerVehicleId = payload.path("customerVehicleId").asLong();
        long customerId = payload.path("customerId").asLong();
        String vin = payload.path("vin").asText();
        long storeId = payload.path("storeId").asLong(event.storeId());
        Integer mileageKm = payload.hasNonNull("mileageKm") ? payload.get("mileageKm").asInt() : null;
        LocalDateTime closedAt = parseDateTime(payload.path("closedAt").asText(null));
        if (closedAt == null) {
            closedAt = LocalDateTime.now();
        }
        CustomerVehicle vehicle = customerVehicleFacade.requireById(customerVehicleId);
        BigDecimal avgDailyKm = calculateAvgDailyKm(vehicle, closedAt, mileageKm);
        customerVehicleFacade.updateServiceInfo(customerVehicleId, storeId, closedAt, mileageKm, avgDailyKm);
        careService.generateTask(event.tenantId(), storeId, "SERVICE_FOLLOW_UP",
                "SERVICE_3D-" + closedAt.toLocalDate().toString().replace("-", ""),
                customerId, customerVehicleId, vin, closedAt.toLocalDate().plusDays(3));
    }

    private BigDecimal calculateAvgDailyKm(CustomerVehicle vehicle, LocalDateTime closedAt, Integer mileageKm) {
        if (mileageKm == null || vehicle.getLastServiceAt() == null
                || vehicle.getLastServiceMileageKm() == null) {
            return null;
        }
        long days = ChronoUnit.DAYS.between(vehicle.getLastServiceAt(), closedAt);
        if (days <= 0) {
            return null;
        }
        long kmDelta = mileageKm - vehicle.getLastServiceMileageKm();
        if (kmDelta <= 0) {
            return null;
        }
        BigDecimal avg = BigDecimal.valueOf(kmDelta)
                .divide(BigDecimal.valueOf(days), 2, RoundingMode.HALF_UP);
        BigDecimal min = BigDecimal.valueOf(5);
        BigDecimal max = BigDecimal.valueOf(200);
        if (avg.compareTo(min) < 0) {
            return min;
        }
        if (avg.compareTo(max) > 0) {
            return max;
        }
        return avg;
    }

    private LocalDateTime parseDateTime(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(value);
        } catch (Exception ex) {
            try {
                return LocalDateTime.parse(value,
                        java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
            } catch (Exception ignored) {
                return null;
            }
        }
    }
}
