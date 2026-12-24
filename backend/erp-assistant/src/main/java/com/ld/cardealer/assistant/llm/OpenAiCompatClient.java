package com.ld.cardealer.assistant.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ld.cardealer.assistant.config.AssistantProperties;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

@Component
public class OpenAiCompatClient {

    private final AssistantProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public OpenAiCompatClient(AssistantProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(Math.min(10, Math.max(1, properties.getTimeoutSeconds()))))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public record ToolSpec(String name, String description, java.util.Map<String, Object> parameters) {
    }

    public record ChatResult(
            String content,
            String finishReason,
            int promptTokens,
            int completionTokens,
            List<ToolCall> toolCalls,
            boolean streamed
    ) {
    }

    public record ToolCall(String id, String name, String argumentsJson) {
    }

    public interface StreamListener {
        void onDelta(String delta);

        default void onToolCalls(List<ToolCall> toolCalls) {
        }
    }

    public boolean isConfigured() {
        return properties.isOnline();
    }

    public ChatResult completeStreaming(List<ObjectNode> messages, List<ToolSpec> tools, StreamListener listener) {
        ObjectNode requestBody = buildRequest(messages, tools, true);
        HttpRequest request = buildRequest(requestBody);
        long deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(Math.max(1, properties.getTimeoutSeconds()));
        long firstTokenDeadline = System.nanoTime()
                + TimeUnit.SECONDS.toNanos(Math.max(1, properties.getFirstTokenTimeoutSeconds()));
        AtomicBoolean sawDelta = new AtomicBoolean(false);
        StringBuilder content = new StringBuilder();
        StringBuilder finishReason = new StringBuilder();
        int[] tokens = new int[2];
        java.util.Map<Integer, StringBuilder> toolCallIds = new java.util.LinkedHashMap<>();
        java.util.Map<Integer, StringBuilder> toolCallNames = new java.util.LinkedHashMap<>();
        java.util.Map<Integer, StringBuilder> toolCallArgs = new java.util.LinkedHashMap<>();

        ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "assistant-llm-stream");
            thread.setDaemon(true);
            return thread;
        });
        try {
            HttpResponse<InputStream> response = httpClient.send(
                    request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                String errorBody = readAll(response.body());
                throw new LlmException("LLM HTTP " + response.statusCode() + ": "
                        + errorBody.substring(0, Math.min(300, errorBody.length())));
            }
            CompletableFuture<Void> reading = CompletableFuture.runAsync(() -> {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (System.nanoTime() > deadlineNanos) {
                            throw new LlmException("LLM total timeout exceeded");
                        }
                        if (!line.startsWith("data:")) {
                            continue;
                        }
                        String payload = line.substring(5).trim();
                        if (payload.isEmpty() || "[DONE]".equals(payload)) {
                            continue;
                        }
                        JsonNode node = objectMapper.readTree(payload);
                        JsonNode usage = node.path("usage");
                        if (!usage.isMissingNode() && !usage.isNull()) {
                            tokens[0] = usage.path("prompt_tokens").asInt(tokens[0]);
                            tokens[1] = usage.path("completion_tokens").asInt(tokens[1]);
                        }
                        JsonNode choices = node.path("choices");
                        if (!choices.isArray() || choices.isEmpty()) {
                            continue;
                        }
                        JsonNode choice = choices.get(0);
                        JsonNode delta = choice.path("delta");
                        String text = delta.path("content").asText("");
                        if (!text.isEmpty()) {
                            content.append(text);
                            if (!sawDelta.getAndSet(true)) {
                                // first token arrived; nothing else to record.
                            }
                            if (listener != null) {
                                listener.onDelta(text);
                            }
                        }
                        JsonNode toolCalls = delta.path("tool_calls");
                        if (toolCalls.isArray() && !toolCalls.isEmpty()) {
                            sawDelta.set(true);
                            for (JsonNode call : toolCalls) {
                                int index = call.path("index").asInt(0);
                                if (call.hasNonNull("id")) {
                                    toolCallIds.computeIfAbsent(index, ignored -> new StringBuilder())
                                            .append(call.path("id").asText());
                                }
                                JsonNode function = call.path("function");
                                if (function.hasNonNull("name")) {
                                    toolCallNames.computeIfAbsent(index, ignored -> new StringBuilder())
                                            .append(function.path("name").asText());
                                }
                                if (function.hasNonNull("arguments")) {
                                    toolCallArgs.computeIfAbsent(index, ignored -> new StringBuilder())
                                            .append(function.path("arguments").asText());
                                }
                            }
                        }
                        String finish = choice.path("finish_reason").asText("");
                        if (!finish.isEmpty()) {
                            finishReason.setLength(0);
                            finishReason.append(finish);
                        }
                    }
                } catch (IOException ex) {
                    throw new LlmException("LLM stream read failed: " + ex.getMessage(), ex);
                }
            }, executor);
            while (!reading.isDone()) {
                if (System.nanoTime() > deadlineNanos) {
                    reading.cancel(true);
                    throw new LlmException("LLM total timeout exceeded");
                }
                if (!sawDelta.get() && System.nanoTime() > firstTokenDeadline) {
                    reading.cancel(true);
                    throw new LlmException("LLM first token timeout exceeded");
                }
                try {
                    reading.get(100, TimeUnit.MILLISECONDS);
                } catch (TimeoutException ignored) {
                    // keep waiting until deadline
                }
            }
            reading.get();
            List<ToolCall> calls = new java.util.ArrayList<>();
            for (Integer index : toolCallIds.keySet()) {
                String id = toolCallIds.get(index).toString();
                String name = toolCallNames.getOrDefault(index, new StringBuilder()).toString();
                String args = toolCallArgs.getOrDefault(index, new StringBuilder()).toString();
                if (!name.isBlank()) {
                    calls.add(new ToolCall(id.isBlank() ? "call_" + index : id, name, args));
                }
            }
            return new ChatResult(content.toString(), finishReason.toString(),
                    tokens[0], tokens[1], calls, true);
        } catch (LlmException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new LlmException("LLM request interrupted", ex);
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof LlmException llm) {
                throw llm;
            }
            throw new LlmException("LLM request failed: " + ex.getMessage(), ex);
        } catch (IOException ex) {
            throw new LlmException("LLM request failed: " + ex.getMessage(), ex);
        } finally {
            executor.shutdownNow();
        }
    }

    public ChatResult complete(List<ObjectNode> messages, List<ToolSpec> tools) {
        ObjectNode requestBody = buildRequest(messages, tools, false);
        HttpRequest request = buildRequest(requestBody);
        try {
            HttpResponse<String> response = httpClient.send(
                    request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new LlmException("LLM HTTP " + response.statusCode());
            }
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode choice = root.path("choices").path(0);
            JsonNode message = choice.path("message");
            String content = message.path("content").asText("");
            List<ToolCall> toolCalls = new java.util.ArrayList<>();
            JsonNode calls = message.path("tool_calls");
            if (calls.isArray()) {
                for (JsonNode call : calls) {
                    toolCalls.add(new ToolCall(
                            call.path("id").asText("call"),
                            call.path("function").path("name").asText(""),
                            call.path("function").path("arguments").asText("{}")
                    ));
                }
            }
            JsonNode usage = root.path("usage");
            return new ChatResult(
                    content,
                    choice.path("finish_reason").asText(""),
                    usage.path("prompt_tokens").asInt(0),
                    usage.path("completion_tokens").asInt(0),
                    toolCalls,
                    false
            );
        } catch (LlmException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new LlmException("LLM request interrupted", ex);
        } catch (IOException ex) {
            throw new LlmException("LLM request failed: " + ex.getMessage(), ex);
        }
    }

    private ObjectNode buildRequest(List<ObjectNode> messages, List<ToolSpec> tools, boolean stream) {
        ObjectNode root = objectMapper.createObjectNode();
        root.put("model", properties.effectiveModel());
        root.put("stream", stream);
        root.put("max_tokens", Math.max(1, properties.getMaxTokens()));
        root.put("temperature", 0.2);
        ArrayNode messageArray = root.putArray("messages");
        for (ObjectNode message : messages) {
            messageArray.add(message);
        }
        if (tools != null && !tools.isEmpty()) {
            ArrayNode toolArray = root.putArray("tools");
            for (ToolSpec spec : tools) {
                ObjectNode tool = toolArray.addObject();
                tool.put("type", "function");
                ObjectNode function = tool.putObject("function");
                function.put("name", spec.name());
                function.put("description", spec.description());
                function.set("parameters", objectMapper.valueToTree(spec.parameters()));
            }
        }
        return root;
    }

    private HttpRequest buildRequest(ObjectNode body) {
        String baseUrl = properties.effectiveBaseUrl();
        String normalizedBase = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        String endpoint = normalizedBase.endsWith("/v1")
                ? normalizedBase + "/chat/completions"
                : normalizedBase + "/v1/chat/completions";
        try {
            return HttpRequest.newBuilder()
                    .uri(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(Math.max(1, properties.getTimeoutSeconds())))
                    .header("Content-Type", "application/json")
                    .header("Accept", "text/event-stream, application/json")
                    .header("Authorization", "Bearer " + properties.effectiveApiKey())
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body),
                            StandardCharsets.UTF_8))
                    .build();
        } catch (Exception ex) {
            throw new LlmException("Invalid LLM endpoint: " + ex.getMessage(), ex);
        }
    }

    private String readAll(InputStream stream) {
        try (stream) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            return "";
        }
    }

    public static class LlmException extends RuntimeException {
        public LlmException(String message) {
            super(message);
        }

        public LlmException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
