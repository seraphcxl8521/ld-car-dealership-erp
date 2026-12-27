package com.ld.cardealer.assistant.knowledge;

import com.cxl.ai.copilot.assistant.autoconfigure.AiAssistantProperties;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeBundleLoader;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeSearchService;
import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

class ErpKnowledgeBundleLoaderTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void mapsErpRolesFieldToKitAuthorities(@TempDir Path tempDir) throws Exception {
        writeBundle(tempDir, false);
        AiAssistantProperties properties = new AiAssistantProperties();
        properties.setKnowledgeDir(tempDir.toString());
        ErpKnowledgeBundleLoader loader = new ErpKnowledgeBundleLoader(objectMapper, properties);

        KnowledgeBundleLoader.KnowledgeBundle bundle = loader.bundle();

        assertThat(loader.verifyAgainstManifest()).isEmpty();
        assertThat(bundle.routes()).extracting(r -> r.path() + ":" + r.authorities())
                .containsExactlyInAnyOrder("/sales-orders:[SALES_CONSULTANT]", "/finance/periods:[STORE_FINANCE]");

        KnowledgeSearchService searchService = new KnowledgeSearchService(loader);
        PrincipalContext sales = new PrincipalContext("1001", "3002", "DEFAULT",
                Set.of("SALES_CONSULTANT"), Map.of("store", Set.of("1101")), false, PrincipalContext.ActorType.HUMAN);
        PrincipalContext finance = new PrincipalContext("1001", "3003", "DEFAULT",
                Set.of("STORE_FINANCE"), Map.of("store", Set.of("1101")), false, PrincipalContext.ActorType.HUMAN);

        assertThat(searchService.permittedRoutes(sales)).extracting(r -> r.path()).containsExactly("/sales-orders");
        assertThat(searchService.permittedRoutes(finance)).extracting(r -> r.path()).containsExactly("/finance/periods");
    }

    @Test
    void keepsKitAuthoritiesFieldAndSuperScopeSeesAllRoutes(@TempDir Path tempDir) throws Exception {
        writeBundle(tempDir, true);
        AiAssistantProperties properties = new AiAssistantProperties();
        properties.setKnowledgeDir(tempDir.toString());
        ErpKnowledgeBundleLoader loader = new ErpKnowledgeBundleLoader(objectMapper, properties);
        KnowledgeSearchService searchService = new KnowledgeSearchService(loader);

        PrincipalContext admin = new PrincipalContext("1001", "1", "DEFAULT",
                Set.of("GROUP_ADMIN"), Map.of(), true, PrincipalContext.ActorType.HUMAN);

        assertThat(loader.bundle().routes()).hasSize(2);
        assertThat(searchService.permittedRoutes(admin)).hasSize(2);
    }

    private void writeBundle(Path dir, boolean kitField) throws Exception {
        Map<String, Object> route = new LinkedHashMap<>();
        route.put("path", "/sales-orders");
        route.put("title", "销售订单");
        route.put("module", "sales");
        route.put(kitField ? "authorities" : "roles", List.of("SALES_CONSULTANT"));
        route.put("dynamic", false);
        Map<String, Object> route2 = new LinkedHashMap<>();
        route2.put("path", "/finance/periods");
        route2.put("title", "账期管理");
        route2.put("module", "finance");
        route2.put(kitField ? "authorities" : "roles", List.of("STORE_FINANCE"));
        route2.put("dynamic", false);
        Map<String, Object> bundle = new LinkedHashMap<>();
        bundle.put("schemaVersion", 2);
        bundle.put("version", "1.0.0");
        bundle.put("generator", "test");
        bundle.put("chunks", List.of());
        bundle.put("routes", List.of(route, route2));
        bundle.put("glossary", List.of());
        bundle.put("unsupported", List.of());
        bundle.put("guards", List.of());
        String payload = objectMapper.writeValueAsString(bundle);
        byte[] compressed;
        try (ByteArrayOutputStream out = new ByteArrayOutputStream();
             GZIPOutputStream gzip = new GZIPOutputStream(out)) {
            gzip.write(payload.getBytes(StandardCharsets.UTF_8));
            gzip.finish();
            compressed = out.toByteArray();
        }
        Files.createDirectories(dir);
        Files.write(dir.resolve("knowledge-bundle.json.gz"), compressed);
        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("version", "1.0.0");
        manifest.put("generator", "test");
        manifest.put("bundleFile", "knowledge-bundle.json.gz");
        manifest.put("chunkCount", 0);
        manifest.put("helpDocCount", 0);
        manifest.put("specDocCount", 0);
        manifest.put("routeCount", 2);
        manifest.put("glossaryCount", 0);
        manifest.put("unsupportedCount", 0);
        manifest.put("guardCount", 0);
        manifest.put("bundleBytes", compressed.length);
        manifest.put("payloadBytes", payload.getBytes(StandardCharsets.UTF_8).length);
        manifest.put("sha256", HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(payload.getBytes(StandardCharsets.UTF_8))));
        Files.writeString(dir.resolve("manifest.json"), objectMapper.writeValueAsString(manifest));
    }
}
