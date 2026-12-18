package com.ld.cardealer.bootstrap;

import com.ld.cardealer.bootstrap.api.DemoInfoController;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Profile;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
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
    void demoInfoControllerIsOnlyRegisteredInDemoProfile() {
        Profile profile = DemoInfoController.class.getAnnotation(Profile.class);

        assertThat(profile).isNotNull();
        assertThat(profile.value()).contains("demo");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> loadYaml(String resource) {
        try (InputStream stream = getClass().getResourceAsStream(resource)) {
            assertThat(stream).as("resource %s", resource).isNotNull();
            return new Yaml().load(stream);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to read " + resource, ex);
        }
    }
}
