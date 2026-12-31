package com.ld.cardealer.bootstrap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
class TenantBrandingIntegrationTest {

    private static final String PASSWORD = "demo1234";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void eachTenantSeesItsOwnBrandingThroughMe() throws Exception {
        String salesA = login(1001, "sales-a1");
        String salesB = login(1002, "sales-b1");

        JsonNode meA = body(get("/api/auth/me").header("Authorization", "Bearer " + salesA));
        assertThat(meA.get("tenantName").asText()).isEqualTo("华东汽车集团");
        assertThat(meA.get("tenantLogoUrl").asText()).isEqualTo("/tenant-logos/tenant-a.svg");
        assertThat(meA.get("tenantThemeColor").asText()).isEqualTo("#1f6feb");

        JsonNode meB = body(get("/api/auth/me").header("Authorization", "Bearer " + salesB));
        assertThat(meB.get("tenantName").asText()).isEqualTo("北方汽车集团");
        assertThat(meB.get("tenantLogoUrl").asText()).isEqualTo("/tenant-logos/tenant-b.svg");
        assertThat(meB.get("tenantThemeColor").asText()).isEqualTo("#0f766e");
        assertThat(meB.get("storeId").asLong()).isEqualTo(1201L);
    }

    @Test
    void invalidThemeColorIsReturnedAsNullWithoutBreakingLogin() throws Exception {
        String original = jdbcTemplate.queryForObject(
                "SELECT theme_color FROM plt_tenant WHERE id = 1001", String.class);
        String salesA = login(1001, "sales-a1");
        try {
            jdbcTemplate.update("UPDATE plt_tenant SET theme_color = ? WHERE id = 1001",
                    "#12g456");
            JsonNode me = body(get("/api/auth/me").header("Authorization", "Bearer " + salesA));
            assertThat(me.has("tenantThemeColor")).isFalse();
            assertThat(me.get("tenantName").asText()).isEqualTo("华东汽车集团");
        } finally {
            jdbcTemplate.update("UPDATE plt_tenant SET theme_color = ? WHERE id = 1001", original);
        }
    }

    @Test
    void switchStoreKeepsTenantBranding() throws Exception {
        String adminA = login(1001, "admin-a");
        JsonNode switched = body(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .put("/api/auth/store")
                .param("storeId", "1102")
                .header("Authorization", "Bearer " + adminA));
        assertThat(switched.get("storeId").asLong()).isEqualTo(1102L);
        assertThat(switched.get("storeNames").get("1101").asText()).isEqualTo("A1 旗舰店");
        assertThat(switched.get("storeNames").get("1102").asText()).isEqualTo("A2 城东店");
        assertThat(switched.get("tenantName").asText()).isEqualTo("华东汽车集团");
        assertThat(switched.get("tenantThemeColor").asText()).isEqualTo("#1f6feb");
    }

    private String login(long tenantId, String username) throws Exception {
        JsonNode body = body(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"tenantId\":%d,\"username\":\"%s\",\"password\":\"%s\"}"
                        .formatted(tenantId, username, PASSWORD)));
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
