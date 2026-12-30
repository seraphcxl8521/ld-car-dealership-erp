package com.ld.cardealer.bootstrap;

import com.ld.cardealer.bootstrap.api.DemoInfoController;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Profile;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ProductionConfigTest {

    @Test
    @SuppressWarnings("unchecked")
    void productionProfileIsolatesDemoSeedAndDisablesSpringdoc() {
        Map<String, Object> config = loadYaml("/application-prod.yml");
        Map<String, Object> spring = (Map<String, Object>) config.get("spring");
        Map<String, Object> datasource = (Map<String, Object>) spring.get("datasource");
        Map<String, Object> flyway = (Map<String, Object>) spring.get("flyway");
        Map<String, Object> springdoc = (Map<String, Object>) config.get("springdoc");
        Map<String, Object> apiDocs = (Map<String, Object>) springdoc.get("api-docs");
        Map<String, Object> swaggerUi = (Map<String, Object>) springdoc.get("swagger-ui");

        assertThat(datasource)
                .containsEntry("url", "${DB_URL}")
                .containsEntry("username", "${DB_USERNAME}")
                .containsEntry("password", "${DB_PASSWORD}");
        assertThat(String.valueOf(flyway.get("locations")))
                .contains("classpath:db/init/common", "classpath:db/migration/common",
                        "classpath:db/migration/mysql")
                .doesNotContain("db/init/demo", "db/seed/demo");
        assertThat(apiDocs.get("enabled")).isEqualTo(false);
        assertThat(swaggerUi.get("enabled")).isEqualTo(false);
    }

    @Test
    @SuppressWarnings("unchecked")
    void demoProfileUsesSingleGeneratedDemoBaseline() {
        Map<String, Object> config = loadYaml("/application-demo.yml");
        Map<String, Object> spring = (Map<String, Object>) config.get("spring");
        Map<String, Object> flyway = (Map<String, Object>) spring.get("flyway");

        assertThat(String.valueOf(flyway.get("locations")))
                .contains("classpath:db/init/demo", "classpath:db/migration/common",
                        "classpath:db/migration/mysql")
                .doesNotContain("db/seed/demo", "V9001");
    }

    @Test
    @SuppressWarnings("unchecked")
    void productionProfileBindsSecuritySecretsRedisAndTraceableLogging() {
        Map<String, Object> config = loadYaml("/application-prod.yml");
        Map<String, Object> spring = (Map<String, Object>) config.get("spring");
        Map<String, Object> data = (Map<String, Object>) spring.get("data");
        Map<String, Object> redis = (Map<String, Object>) data.get("redis");
        Map<String, Object> erp = (Map<String, Object>) config.get("erp");
        Map<String, Object> crypto = (Map<String, Object>) erp.get("crypto");
        Map<String, Object> cxl = (Map<String, Object>) config.get("cxl");
        Map<String, Object> ai = (Map<String, Object>) cxl.get("ai");
        Map<String, Object> oauth = (Map<String, Object>) ai.get("oauth");
        Map<String, Object> logging = (Map<String, Object>) config.get("logging");
        Map<String, Object> pattern = (Map<String, Object>) logging.get("pattern");

        assertThat(erp).doesNotContainKeys("redis", "jwt");
        assertThat(redis)
                .containsEntry("host", "${REDIS_HOST}")
                .containsEntry("port", "${REDIS_PORT}")
                .containsEntry("password", "${REDIS_PASSWORD}");
        assertThat(crypto).containsEntry("master-key", "${APP_CRYPTO_MASTER_KEY}");
        assertThat(String.valueOf(oauth.get("jwt-secret")))
                .isEqualTo("${ERP_AGENT_OAUTH_JWT_SECRET:${APP_JWT_SECRET}}");
        assertThat(String.valueOf(pattern.get("console")))
                .contains("traceId", "tenantId", "storeId", "userId");
    }

    @Test
    @SuppressWarnings("unchecked")
    void localDockerProfileBindsRedisAndSecurityProperties() {
        Map<String, Object> config = loadYaml("/application-local-docker.yml");
        Map<String, Object> spring = (Map<String, Object>) config.get("spring");
        Map<String, Object> data = (Map<String, Object>) spring.get("data");
        Map<String, Object> redis = (Map<String, Object>) data.get("redis");
        Map<String, Object> erp = (Map<String, Object>) config.get("erp");
        Map<String, Object> crypto = (Map<String, Object>) erp.get("crypto");
        Map<String, Object> cxl = (Map<String, Object>) config.get("cxl");
        Map<String, Object> ai = (Map<String, Object>) cxl.get("ai");
        Map<String, Object> oauth = (Map<String, Object>) ai.get("oauth");

        assertThat(erp).doesNotContainKeys("redis", "jwt");
        assertThat(String.valueOf(redis.get("host"))).contains("${REDIS_HOST");
        assertThat(String.valueOf(redis.get("port"))).contains("${REDIS_PORT");
        assertThat(String.valueOf(redis.get("password"))).contains("${REDIS_PASSWORD");
        assertThat(String.valueOf(crypto.get("master-key"))).contains("${APP_CRYPTO_MASTER_KEY");
        assertThat(String.valueOf(oauth.get("jwt-secret")))
                .contains("${ERP_AGENT_OAUTH_JWT_SECRET")
                .contains("${APP_JWT_SECRET");
    }

    @Test
    void demoInfoControllerIsOnlyRegisteredInDemoProfile() {
        Profile profile = DemoInfoController.class.getAnnotation(Profile.class);

        assertThat(profile).isNotNull();
        assertThat(profile.value()).contains("demo");
    }

    @Test
    @SuppressWarnings("unchecked")
    void baseConfigLocksJacksonTimeZoneToAsiaShanghai() {
        Map<String, Object> config = loadYaml("/application.yml");
        Map<String, Object> spring = (Map<String, Object>) config.get("spring");
        Map<String, Object> jackson = (Map<String, Object>) spring.get("jackson");

        assertThat(jackson).containsEntry("default-property-inclusion", "non_null")
                .containsEntry("time-zone", "Asia/Shanghai");
    }

    @Test
    @SuppressWarnings("unchecked")
    void baseAndProductionConfigsDeclareAgentGatewayGuardrails() throws IOException {
        for (String name : new String[]{"application.yml", "application-prod.yml"}) {
            Path file = Path.of("src/main/resources").resolve(name).toAbsolutePath().normalize();
            Map<String, Object> config = new Yaml().load(Files.readString(file));
            Map<String, Object> cxl = (Map<String, Object>) config.get("cxl");
            Map<String, Object> ai = (Map<String, Object>) cxl.get("ai");
            Map<String, Object> mcp = (Map<String, Object>) ai.get("mcp");
            Map<String, Object> oauth = (Map<String, Object>) ai.get("oauth");
            Map<String, Object> rateLimit = (Map<String, Object>) mcp.get("rate-limit");
            assertThat(mcp).as(name).containsKey("enabled");
            assertThat(oauth).as(name)
                    .containsKeys("enabled", "issuer", "dcr-enabled", "allowed-redirect-hosts",
                            "access-token-ttl-seconds", "refresh-token-ttl-seconds",
                            "dcr-rate-limit-per-minute", "dcr-rate-limit-window-seconds",
                            "allowed-scopes", "required-scope", "jwt-secret", "admin-authority");
            assertThat(String.valueOf(rateLimit.get("per-minute"))).as(name).contains("30");
            assertThat(String.valueOf(rateLimit.get("per-day"))).as(name).contains("1000");
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> loadYaml(String resource) {
        String name = resource.startsWith("/") ? resource.substring(1) : resource;
        Path file = Path.of("src/main/resources").resolve(name).toAbsolutePath().normalize();
        assertThat(file).as("resource %s", resource).isRegularFile();
        try (InputStream stream = Files.newInputStream(file)) {
            return new Yaml().load(stream);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to read " + file, ex);
        }
    }
}
