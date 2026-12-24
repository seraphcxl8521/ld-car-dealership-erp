package com.ld.cardealer.assistant.api;

import java.util.List;

public final class AssistantModels {

    private AssistantModels() {
    }

    public record SuggestedQuestion(String id, String question) {
    }

    public record SuggestionsResponse(
            List<SuggestedQuestion> questions,
            String mode,
            String currentPath
    ) {
    }

    public record SessionSummary(
            String id,
            String title,
            String lastPagePath,
            int messageCount,
            String createdAt,
            String updatedAt
    ) {
    }

    public record ReferenceView(
            String docId,
            String docTitle,
            String sectionId,
            String sectionTitle,
            String source
    ) {
    }

    public record RouteView(
            String path,
            String title,
            String module
    ) {
    }

    public record MessageView(
            String id,
            String sessionId,
            String role,
            String content,
            String pagePath,
            List<ReferenceView> references,
            List<RouteView> routes,
            String model,
            int promptTokens,
            int completionTokens,
            int latencyMs,
            String fallbackMode,
            String feedback,
            String feedbackReason,
            String createdAt
    ) {
    }

    public record SessionDetail(
            SessionSummary session,
            List<MessageView> messages
    ) {
    }

    public record CreateSessionRequest(String title, String lastPagePath) {
    }

    public record ChatRequest(
            String sessionId,
            String question,
            String currentPath
    ) {
    }

    public record FeedbackRequest(String feedback, String reason) {
    }

    public record FeedbackResponse(String messageId, String feedback, String reason) {
    }
}
