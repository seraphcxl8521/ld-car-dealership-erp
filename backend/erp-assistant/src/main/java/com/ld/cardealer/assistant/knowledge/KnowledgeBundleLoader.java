package com.ld.cardealer.assistant.knowledge;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.cardealer.assistant.config.AssistantProperties;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Component
public class KnowledgeBundleLoader {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeBundleLoader.class);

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
        return current.manifest().sha256().entrySet().stream()
                .filter(entry -> current.rawArtifacts().containsKey(entry.getKey()))
                .filter(entry -> !entry.getValue().equals(KnowledgeSearchService.sha256(
                        current.rawArtifacts().get(entry.getKey()))))
                .map(java.util.Map.Entry::getKey)
                .sorted()
                .toList();
    }

    private KnowledgeBundle readBundle() throws IOException {
        Path external = externalDirectory();
        KnowledgeModels.Manifest manifest = readJson(external, "manifest.json", new TypeReference<>() {});
        List<KnowledgeModels.Chunk> chunks = readJson(external, "chunks.json", new TypeReference<>() {});
        List<KnowledgeModels.Route> routes = readJson(external, "routes.json", new TypeReference<>() {});
        List<KnowledgeModels.GlossaryTerm> glossary = readJson(external, "glossary.json", new TypeReference<>() {});
        List<KnowledgeModels.UnsupportedItem> unsupported = readJson(external, "unsupported.json", new TypeReference<>() {});
        List<KnowledgeModels.GuardRule> guards = readJsonOrDefault(external, "guards.json", new TypeReference<>() {}, List.of());
        java.util.Map<String, String> raw = new java.util.LinkedHashMap<>();
        for (String file : List.of("chunks.json", "routes.json", "glossary.json", "unsupported.json", "guards.json")) {
            String content = readText(external, file);
            if (content != null) {
                raw.put(file, content);
            }
        }
        return new KnowledgeBundle(
                manifest,
                List.copyOf(chunks),
                List.copyOf(routes),
                List.copyOf(glossary),
                List.copyOf(unsupported),
                List.copyOf(guards),
                Collections.unmodifiableMap(raw),
                external != null
        );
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

    private <T> T readJson(Path external, String name, TypeReference<T> type) throws IOException {
        T value = readJsonOrDefault(external, name, type, null);
        if (value == null) {
            throw new IOException("Missing knowledge bundle artifact: " + name);
        }
        return value;
    }

    private <T> T readJsonOrDefault(Path external, String name, TypeReference<T> type, T fallback) throws IOException {
        String content = readText(external, name);
        if (content == null) {
            return fallback;
        }
        return objectMapper.readValue(content, type);
    }

    private String readText(Path external, String name) throws IOException {
        if (external != null) {
            Path candidate = external.resolve(name);
            if (Files.isRegularFile(candidate)) {
                return Files.readString(candidate);
            }
        }
        try (InputStream stream = getClass().getResourceAsStream("/knowledge-bundle/" + name)) {
            if (stream == null) {
                return null;
            }
            return new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
    }

    public record KnowledgeBundle(
            KnowledgeModels.Manifest manifest,
            List<KnowledgeModels.Chunk> chunks,
            List<KnowledgeModels.Route> routes,
            List<KnowledgeModels.GlossaryTerm> glossary,
            List<KnowledgeModels.UnsupportedItem> unsupported,
            List<KnowledgeModels.GuardRule> guards,
            java.util.Map<String, String> rawArtifacts,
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
