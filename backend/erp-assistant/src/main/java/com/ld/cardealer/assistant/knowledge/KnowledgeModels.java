package com.ld.cardealer.assistant.knowledge;

import java.util.List;

public final class KnowledgeModels {

    private KnowledgeModels() {
    }

    public record Manifest(
            String version,
            String generator,
            int chunkCount,
            int helpDocCount,
            int specDocCount,
            int routeCount,
            int glossaryCount,
            int unsupportedCount,
            int guardCount,
            List<String> files,
            java.util.Map<String, String> sha256
    ) {
    }

    public record Chunk(
            String id,
            String docId,
            String docTitle,
            String sectionId,
            String sectionTitle,
            String module,
            String source,
            int priority,
            String content,
            List<String> keywords
    ) {
        public String referenceId() {
            return docId + "#" + sectionId;
        }
    }

    public record Route(
            String path,
            String title,
            String module,
            List<String> roles,
            boolean dynamic
    ) {
    }

    public record GlossaryTerm(
            String id,
            String term,
            String english,
            String description,
            List<String> keywords
    ) {
    }

    public record UnsupportedItem(
            String id,
            String docTitle,
            String module,
            String text,
            List<String> triggers
    ) {
    }

    public record GuardRule(
            String id,
            String module,
            String triggerText,
            String answer,
            List<String> triggers
    ) {
    }

    public record SearchHit(Chunk chunk, double score) {
    }

    public record SearchResult(List<SearchHit> hits, String mode) {
    }
}
