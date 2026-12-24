package com.ld.cardealer.assistant.api;

import com.ld.cardealer.assistant.application.AssistantChatService;
import com.ld.cardealer.common.ApiResponse;
import com.ld.cardealer.infra.security.RateLimiter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

@RestController
@RequestMapping("/api/assistant")
public class AssistantController {

    private final AssistantChatService chatService;

    public AssistantController(AssistantChatService chatService) {
        this.chatService = chatService;
    }

    @GetMapping("/suggestions")
    public ApiResponse<AssistantModels.SuggestionsResponse> suggestions(
            @RequestParam(required = false) String currentPath) {
        return ApiResponse.ok(chatService.suggestions(currentPath));
    }

    @GetMapping("/sessions")
    public ApiResponse<List<AssistantModels.SessionSummary>> sessions() {
        return ApiResponse.ok(chatService.listSessions());
    }

    @GetMapping("/sessions/{id}")
    public ApiResponse<AssistantModels.SessionDetail> session(@PathVariable String id) {
        return ApiResponse.ok(chatService.getSession(id));
    }

    @PostMapping("/sessions")
    public ApiResponse<AssistantModels.SessionSummary> createSession(
            @RequestBody(required = false) AssistantModels.CreateSessionRequest request) {
        return ApiResponse.ok(chatService.createSession(request));
    }

    @DeleteMapping("/sessions/{id}")
    public ApiResponse<Void> deleteSession(@PathVariable String id) {
        chatService.deleteSession(id);
        return ApiResponse.ok();
    }

    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<?> chatStream(@RequestBody AssistantModels.ChatRequest request) {
        if (request == null || request.question() == null || request.question().trim().isEmpty()) {
            throw com.ld.cardealer.common.BizException.badRequest("question must not be empty");
        }
        if (request.question().trim().length() > 1000) {
            throw com.ld.cardealer.common.BizException.badRequest("question must not exceed 1000 characters");
        }
        RateLimiter.Decision decision = chatService.checkRateLimit();
        if (!decision.allowed()) {
            return ResponseEntity.status(429)
                    .header(HttpHeaders.RETRY_AFTER, String.valueOf(decision.retryAfterSeconds()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(ApiResponse.error(429, "提问过于频繁，请稍后再试"));
        }
        SseEmitter emitter = chatService.streamChat(request);
        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_EVENT_STREAM)
                .header(HttpHeaders.CACHE_CONTROL, "no-cache")
                .header("X-Accel-Buffering", "no")
                .body(emitter);
    }

    @PostMapping("/messages/{id}/feedback")
    public ApiResponse<AssistantModels.FeedbackResponse> feedback(
            @PathVariable String id,
            @RequestBody AssistantModels.FeedbackRequest request) {
        return ApiResponse.ok(chatService.submitFeedback(id, request));
    }
}
