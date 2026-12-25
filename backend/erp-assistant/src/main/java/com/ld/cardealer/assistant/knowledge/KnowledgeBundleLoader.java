package com.ld.cardealer.assistant.knowledge;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.assistant.config.AssistantProperties;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

@Component
public class KnowledgeBundleLoader {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeBundleLoader.class);
    private static final String BUNDLE_FILE = "knowledge-bundle.json.gz";
    private static final String MANIFEST_FILE = "manifest.json";

    private final ObjectMapper objectMapper;
    private final AssistantProperties properties;
    private volatile KnowledgeBundle bundle;

    public KnowledgeBundleLoader(ObjectMapper objectMapper, AssistantProperties properties) {
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    @PostConstruct
    public void load() {
        try {
            this.bundle = readBundle();
            log.info("KnowledgeBundle loaded: {} chunks, {} routes, {} glossary terms, {} unsupported boundaries",
                    bundle.chunks().size(), bundle.routes().size(),
                    bundle.glossary().size(), bundle.unsupported().size());
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to load KnowledgeBundle", ex);
        }
    }

    public KnowledgeBundle bundle() {
        KnowledgeBundle current = bundle;
        if (current == null) {
            synchronized (this) {
                if (bundle == null) {
                    load();
                }
                current = bundle;
            }
        }
        return current;
    }

    public List<String> verifyAgainstManifest() throws IOException {
        KnowledgeBundle current = bundle();
        if (current.manifest() == null || current.manifest().sha256() == null) {
            return List.of();
        }
        if (!current.manifest().sha256().equals(KnowledgeSearchService.sha256(current.payloadText()))) {
            return List.of(current.manifest().bundleFile() == null ? BUNDLE_FILE : current.manifest().bundleFile());
        }
        return List.of();
    }

    private KnowledgeBundle readBundle() throws IOException {
        Path external = externalDirectory();
        KnowledgeModels.Manifest manifest = readManifest(external);
        String bundleFile = manifest.bundleFile() == null || manifest.bundleFile().isBlank()
                ? BUNDLE_FILE : manifest.bundleFile();
        byte[] compressed = readBytes(external, bundleFile);
        if (compressed == null) {
            throw new IOException("Missing knowledge bundle artifact: " + bundleFile);
        }
        String payloadText = gunzip(compressed);
        JsonNode root = objectMapper.readTree(payloadText);
        List<KnowledgeModels.Chunk> chunks = readList(root, "chunks", new TypeReference<>() {});
        List<KnowledgeModels.Route> routes = readList(root, "routes", new TypeReference<>() {});
        List<KnowledgeModels.GlossaryTerm> glossary = readList(root, "glossary", new TypeReference<>() {});
        List<KnowledgeModels.UnsupportedItem> unsupported = readList(root, "unsupported", new TypeReference<>() {});
        List<KnowledgeModels.GuardRule> guards = readList(root, "guards", new TypeReference<>() {});
        return new KnowledgeBundle(
                manifest,
                List.copyOf(chunks),
                List.copyOf(routes),
                List.copyOf(glossary),
                List.copyOf(unsupported),
                List.copyOf(guards),
                payloadText,
                external != null
        );
    }

    private KnowledgeModels.Manifest readManifest(Path external) throws IOException {
        String content = readText(external, MANIFEST_FILE);
        if (content == null) {
            throw new IOException("Missing knowledge bundle artifact: " + MANIFEST_FILE);
        }
        return objectMapper.readValue(content, KnowledgeModels.Manifest.class);
    }

    private <T> List<T> readList(JsonNode root, String field, TypeReference<List<T>> type) throws IOException {
        JsonNode node = root.get(field);
        if (node == null || !node.isArray()) {
            return List.of();
        }
        return objectMapper.convertValue(node, type);
    }

    private String gunzip(byte[] compressed) throws IOException {
        try (GZIPInputStream stream = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private Path externalDirectory() {
        String configured = properties.getKnowledgeDir();
        if (configured == null || configured.isBlank()) {
            return null;
        }
        Path dir = Path.of(configured.trim()).toAbsolutePath().normalize();
        if (!Files.isDirectory(dir)) {
            log.warn("erp.ai.knowledge-dir does not exist, falling back to classpath bundle: {}", dir);
            return null;
        }
        return dir;
    }

    private byte[] readBytes(Path external, String name) throws IOException {
        if (external != null) {
            Path candidate = external.resolve(name);
            if (Files.isRegularFile(candidate)) {
                return Files.readAllBytes(candidate);
            }
        }
        try (InputStream stream = getClass().getResourceAsStream("/knowledge-bundle/" + name)) {
            if (stream == null) {
                return null;
            }
            return stream.readAllBytes();
        }
    }

    private String readText(Path external, String name) throws IOException {
        if (external != null) {
            Path candidate = external.resolve(name);
            if (Files.isRegularFile(candidate)) {
                return Files.readString(candidate);
            }
        }
        byte[] bytes = readBytes(null, name);
        return bytes == null ? null : new String(bytes, StandardCharsets.UTF_8);
    }

    public record KnowledgeBundle(
            KnowledgeModels.Manifest manifest,
            List<KnowledgeModels.Chunk> chunks,
            List<KnowledgeModels.Route> routes,
            List<KnowledgeModels.GlossaryTerm> glossary,
            List<KnowledgeModels.UnsupportedItem> unsupported,
            List<KnowledgeModels.GuardRule> guards,
            String payloadText,
            boolean external
    ) {
        public List<KnowledgeModels.Chunk> helpChunks() {
            List<KnowledgeModels.Chunk> result = new ArrayList<>();
            for (KnowledgeModels.Chunk chunk : chunks) {
                if ("help".equals(chunk.source())) {
                    result.add(chunk);
                }
            }
            return result;
        }
    }
}
