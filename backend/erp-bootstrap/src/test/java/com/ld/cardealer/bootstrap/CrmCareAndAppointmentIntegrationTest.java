package com.ld.cardealer.bootstrap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.crm.application.CrmCareTaskScheduler;
import com.ld.cardealer.infra.outbox.OutboxDispatcher;
import com.ld.cardealer.infra.outbox.OutboxWriter;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class CrmCareAndAppointmentIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private OutboxWriter outboxWriter;

    @Autowired
    private OutboxDispatcher outboxDispatcher;

    @Autowired
    private CrmCareTaskScheduler careTaskScheduler;

    @Test
    void taskAppointmentReceptionAndTouchRules() throws Exception {
        String sa = login(1001, "sa-a1");

        JsonNode tasks = body(get("/api/crm/care-tasks")
                .header("Authorization", "Bearer " + sa));
        assertThat(tasks.get("items")).isNotEmpty();
        assertThat(tasks.get("total").asLong()).isGreaterThanOrEqualTo(tasks.get("items").size());
        String firstVin = tasks.get("items").get(0).get("vin").asText();
        JsonNode byVin = body(get("/api/crm/care-tasks?keyword=" + firstVin)
                .header("Authorization", "Bearer " + sa));
        assertThat(byVin.get("items").findValuesAsText("vin")).contains(firstVin);
        org.springframework.test.web.servlet.MvcResult taskExport = mockMvc.perform(
                        get("/api/crm/care-tasks/export")
                                .header("Authorization", "Bearer " + sa))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.request()
                        .asyncStarted())
                .andReturn();
        String tasksCsv = new String(mockMvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                .asyncDispatch(taskExport))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray(),
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(tasksCsv).startsWith("\uFEFF任务编号,关怀类型,周期键,VIN")
                .contains("到期日", "手机号");
        org.springframework.test.web.servlet.MvcResult apptExport = mockMvc.perform(
                        get("/api/crm/appointments/export")
                                .header("Authorization", "Bearer " + sa))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.request()
                        .asyncStarted())
                .andReturn();
        String apptsCsv = new String(mockMvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                .asyncDispatch(apptExport))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray(),
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(apptsCsv).startsWith("\uFEFF预约单号,客户姓名,手机号");

        // Register result APPOINTED on seeded PENDING task 8601
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        String tomorrow = LocalDateTime.now().plusDays(1).withNano(0).format(formatter);
        JsonNode updated = body(post("/api/crm/care-tasks/8601/result")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"followResult":"APPOINTED","remark":"客户确认到店","appointedAt":"%s","serviceType":"MAINTENANCE"}
                        """.formatted(tomorrow)));
        assertThat(updated.get("status").asText()).isEqualTo("APPOINTED");
        long appointmentId = updated.get("appointmentId").asLong();
        Map<String, Object> appointment = jdbcTemplate.queryForMap(
                "SELECT status, care_task_id, customer_id, customer_vehicle_id FROM crm_service_appointment WHERE id = ?",
                appointmentId);
        assertThat(appointment.get("status")).isEqualTo("CONFIRMED");
        assertThat(((Number) appointment.get("care_task_id")).longValue()).isEqualTo(8601L);

        // Reception from appointment 8701 (seeded CONFIRMED)
        JsonNode reception = body(post("/api/aftersales/receptions")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"appointmentId":8701,"mileageKm":23500,"fuelLevelPct":50,"customerComplaint":"预约保养"}
                        """));
        long receptionId = reception.get("id").asLong();
        Map<String, Object> arrived = jdbcTemplate.queryForMap(
                "SELECT status, reception_id FROM crm_service_appointment WHERE id = 8701");
        assertThat(arrived.get("status")).isEqualTo("ARRIVED");
        assertThat(((Number) arrived.get("reception_id")).longValue()).isEqualTo(receptionId);
        assertThat(reception.get("vin").asText()).isEqualTo("VIN-DEMO-AFT-001");

        // Touch: first SENT, second BLOCKED_FREQ
        JsonNode sent = body(post("/api/crm/care-tasks/8602/touch")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"channel":"SMS","templateCode":"CARE_DELIVERY_FOLLOW","contentSummary":"回访提醒"}
                        """));
        assertThat(sent.get("sendStatus").asText()).isEqualTo("SENT");
        assertThat(sent.get("extMsgId").asText()).startsWith("DEMO-SMS-");
        JsonNode blocked = body(post("/api/crm/care-tasks/8602/touch")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"channel":"SMS","templateCode":"CARE_DELIVERY_FOLLOW","contentSummary":"再次提醒"}
                        """));
        assertThat(blocked.get("sendStatus").asText()).isEqualTo("BLOCKED_FREQ");

        // DND blocks before frequency
        jdbcTemplate.update("UPDATE mst_customer SET do_not_disturb = TRUE WHERE id = 6001");
        JsonNode dnd = body(post("/api/crm/care-tasks/8602/touch")
                .header("Authorization", "Bearer " + sa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"channel":"WECOM_EXTERNAL","templateCode":"CARE_DELIVERY_FOLLOW","contentSummary":"企微提醒"}
                        """));
        assertThat(dnd.get("sendStatus").asText()).isEqualTo("BLOCKED_DND");
        jdbcTemplate.update("UPDATE mst_customer SET do_not_disturb = FALSE WHERE id = 6001");
    }

    @Test
    void outboxDeliveryAndCloseEventsGenerateTasksIdempotently() throws Exception {
        String bizKey = "VEHICLE_DELIVERED:TEST-" + System.nanoTime();
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        LocalDateTime deliveredAt = LocalDateTime.now().withNano(0);
        String payload = """
                {"tenantId":1001,"storeId":1101,"orderId":990001,"deliveryRecordId":990001,
                 "customerId":6001,"customerVehicleId":6501,"vin":"VIN-DEMO-AFT-001",
                 "vehicleSkuId":4001,"brandName":"领克","modelName":"领克 03","deliveredAt":"%s"}
                """.formatted(deliveredAt.format(formatter));
        long eventId = outboxWriter.append(1001, 1101, "VehicleDeliveredEvent", bizKey, payload);
        outboxDispatcher.drain();
        String lastError = jdbcTemplate.queryForObject(
                "SELECT last_error FROM sys_outbox_event WHERE id = ?", String.class, eventId);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM sys_outbox_event WHERE id = ?", String.class, eventId))
                .as("last_error=%s", lastError)
                .isEqualTo("SENT");
        String cycle3 = "DELIVERY_3D-" + deliveredAt.toLocalDate().toString().replace("-", "");
        String cycle7 = "DELIVERY_7D-" + deliveredAt.toLocalDate().toString().replace("-", "");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM crm_care_task
                WHERE tenant_id = 1001 AND customer_vehicle_id = 6501
                  AND care_type = 'DELIVERY_FOLLOW_UP' AND cycle_key IN (?, ?)
                """, Integer.class, cycle3, cycle7)).isEqualTo(2);

        // Duplicate event with same bizKey is ignored
        outboxWriter.append(1001, 1101, "VehicleDeliveredEvent", bizKey, payload);
        outboxDispatcher.drain();
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM crm_care_task
                WHERE tenant_id = 1001 AND customer_vehicle_id = 6501
                  AND care_type = 'DELIVERY_FOLLOW_UP' AND cycle_key IN (?, ?)
                """, Integer.class, cycle3, cycle7)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM crm_processed_event WHERE tenant_id = 1001 AND biz_key = ?
                """, Integer.class, bizKey)).isEqualTo(1);

        // Work order closed event updates service info and creates service follow-up
        LocalDateTime closedAt = deliveredAt.plusDays(2);
        String closedKey = "WORK_ORDER_CLOSED:TEST-" + System.nanoTime();
        String closedPayload = """
                {"tenantId":1001,"storeId":1102,"woId":990001,"customerId":6001,
                 "customerVehicleId":6501,"vin":"VIN-DEMO-AFT-001","repairType":"MAINTENANCE",
                 "mileageKm":26000,"closedAt":"%s"}
                """.formatted(closedAt.format(formatter));
        long closeEvent = outboxWriter.append(1001, 1102, "WorkOrderClosedEvent", closedKey, closedPayload);
        outboxDispatcher.drain();
        String closeError = jdbcTemplate.queryForObject(
                "SELECT last_error FROM sys_outbox_event WHERE id = ?", String.class, closeEvent);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM sys_outbox_event WHERE id = ?", String.class, closeEvent))
                .as("last_error=%s", closeError)
                .isEqualTo("SENT");
        Map<String, Object> vehicle = jdbcTemplate.queryForMap("""
                SELECT last_service_store_id, last_service_mileage_km, avg_daily_km
                FROM mst_customer_vehicle WHERE id = 6501
                """);
        assertThat(((Number) vehicle.get("last_service_store_id")).longValue()).isEqualTo(1102L);
        assertThat(((Number) vehicle.get("last_service_mileage_km")).longValue()).isEqualTo(26000L);
        String serviceCycle = "SERVICE_3D-" + closedAt.toLocalDate().toString().replace("-", "");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM crm_care_task
                WHERE tenant_id = 1001 AND customer_vehicle_id = 6501
                  AND care_type = 'SERVICE_FOLLOW_UP' AND cycle_key = ?
                """, Integer.class, serviceCycle)).isEqualTo(1);
    }

    @Test
    void periodicScanIsIdempotentAndUsesLatestOwnership() {
        LocalDate today = LocalDate.now();
        jdbcTemplate.update("""
                UPDATE mst_customer_vehicle SET delivered_at = ?, avg_daily_km = 30 WHERE id = 6501
                """, today.minusMonths(3).atStartOfDay());
        jdbcTemplate.update("UPDATE mst_customer SET birthday = ? WHERE id = 6001", today);
        careTaskScheduler.scanAllTenants(today);
        int firstCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM crm_care_task
                WHERE tenant_id = 1001 AND customer_vehicle_id = 6501
                  AND care_type IN ('FIRST_MAINTENANCE', 'BIRTHDAY_CARE')
                """, Integer.class);
        assertThat(firstCount).isGreaterThanOrEqualTo(2);
        careTaskScheduler.scanAllTenants(today);
        int secondCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM crm_care_task
                WHERE tenant_id = 1001 AND customer_vehicle_id = 6501
                  AND care_type IN ('FIRST_MAINTENANCE', 'BIRTHDAY_CARE')
                """, Integer.class);
        assertThat(secondCount).isEqualTo(firstCount);
    }

    private String login(long tenantId, String username) throws Exception {
        JsonNode body = body(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"tenantId":%d,"username":"%s","password":"%s"}
                        """.formatted(tenantId, username, PASSWORD)));
        return body.get("token").asText();
    }

    private JsonNode body(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder builder)
            throws Exception {
        String json = mockMvc.perform(builder)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).get("data");
    }
}
