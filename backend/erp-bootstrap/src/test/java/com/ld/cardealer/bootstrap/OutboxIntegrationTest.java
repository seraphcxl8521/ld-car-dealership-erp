package com.ld.cardealer.bootstrap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class OutboxIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private OutboxWriter outboxWriter;

    @Autowired
    private OutboxDispatcher outboxDispatcher;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void invalidPayloadRetriesThenDeadLettersAndRedeliveryResets() throws Exception {
        String bizKey = "TEST-OUTBOX-" + System.nanoTime();
        long eventId = outboxWriter.append(1001, 1101, "VehicleDeliveredEvent", bizKey, "{}");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM sys_outbox_event WHERE id = ?", String.class, eventId))
                .isEqualTo("PENDING");
        for (int i = 0; i < 6; i++) {
            jdbcTemplate.update("""
                    UPDATE sys_outbox_event SET next_retry_at = ? WHERE id = ?
                    """, java.time.LocalDateTime.now().minusMinutes(1), eventId);
            outboxDispatcher.drain();
        }
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM sys_outbox_event WHERE id = ?", String.class, eventId))
                .isEqualTo("DEAD_LETTER");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT retry_count FROM sys_outbox_event WHERE id = ?", Integer.class, eventId))
                .isGreaterThanOrEqualTo(5);

        String admin = login(1001, "admin-a");
        JsonNode dead = body(get("/api/outbox/dead-letters")
                .header("Authorization", "Bearer " + admin));
        assertThat(dead).anyMatch(node -> node.get("id").asLong() == eventId);

        body(post("/api/outbox/" + eventId + "/redeliver")
                .header("Authorization", "Bearer " + admin));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM sys_outbox_event WHERE id = ?", String.class, eventId))
                .isEqualTo("PENDING");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT retry_count FROM sys_outbox_event WHERE id = ?", Integer.class, eventId))
                .isZero();
    }

    @Test
    void successfulEventIsMarkedSentAndDuplicateDrainIsIdempotent() throws Exception {
        String bizKey = "TEST-OK-" + System.nanoTime();
        long eventId = outboxWriter.append(1001, 1101, "UnknownTestEvent", bizKey, "{\"ok\":true}");
        jdbcTemplate.update("UPDATE sys_outbox_event SET next_retry_at = ? WHERE id = ?",
                java.time.LocalDateTime.now().minusSeconds(5), eventId);
        outboxDispatcher.drain();
        String lastError = jdbcTemplate.queryForObject(
                "SELECT last_error FROM sys_outbox_event WHERE id = ?", String.class, eventId);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM sys_outbox_event WHERE id = ?", String.class, eventId))
                .as("last_error=%s", lastError)
                .isEqualTo("SENT");
        int before = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_outbox_event WHERE status = 'SENT'", Integer.class);
        outboxDispatcher.drain();
        int after = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_outbox_event WHERE status = 'SENT'", Integer.class);
        assertThat(after).isEqualTo(before);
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
