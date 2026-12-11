package com.campusoverflow.bootstrap.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 智谱 BigModel（OpenAI 兼容 {@code /chat/completions}）HTTP 客户端。
 * 直接使用 JDK 21 {@link HttpClient}，避免 Spring 消息转换器对非标准响应头（如 {@code application/octet-stream}）拒收；
 * 同样兼容本地 Ollama（只需将 {@code co.ai.base-url} 改为 Ollama 的 {@code /v1} 地址）。
 */
public class ZhipuGlmClient implements AiChatClient {

    private static final Logger log = LoggerFactory.getLogger(ZhipuGlmClient.class);

    private final AiProperties properties;
    private final HttpClient httpClient;
    private final ObjectMapper mapper;

    public ZhipuGlmClient(AiProperties properties, ObjectMapper mapper) {
        this.properties = properties;
        this.mapper = mapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.min(15000, properties.getTimeoutMs())))
                .build();
    }

    @Override
    public Optional<String> complete(String systemPrompt, String userPrompt) {
        if (!properties.isReady()) {
            return Optional.empty();
        }
        String endpoint = normalizeBaseUrl(properties.getBaseUrl()) + "/chat/completions";
        Map<String, Object> payload = Map.of(
                "model", properties.getModel(),
                "messages", List.of(
                        Map.of("role", "system", "content", systemPrompt),
                        Map.of("role", "user", "content", userPrompt)
                ),
                "max_tokens", properties.getMaxTokens(),
                "temperature", 0.4,
                "stream", false
        );
        try {
            String requestBody = mapper.writeValueAsString(payload);
            HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofMillis(properties.getTimeoutMs()))
                    .header("Authorization", "Bearer " + properties.getApiKey())
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("AI 助教调用返回异常状态（provider={}, model={}, status={}）：{}",
                        properties.getProvider(), properties.getModel(), response.statusCode(),
                        abbreviate(response.body()));
                return Optional.empty();
            }
            return extractContent(response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("AI 助教调用被中断（provider={}, model={}）", properties.getProvider(), properties.getModel());
            return Optional.empty();
        } catch (Exception e) {
            // 严禁打印 apiKey；外部免费接口超时、限流（429）或网络异常时降级跳过，不影响正常问答。
            log.warn("AI 助教调用失败（provider={}, model={}）：{} ({})",
                    properties.getProvider(), properties.getModel(), e.getMessage(), e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    Optional<String> extractContent(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            return Optional.empty();
        }
        try {
            JsonNode root = mapper.readTree(rawJson);
            JsonNode content = root.path("choices").path(0).path("message").path("content");
            if (!content.isTextual()) {
                return Optional.empty();
            }
            String text = content.asText().trim();
            return text.isEmpty() ? Optional.empty() : Optional.of(text);
        } catch (Exception e) {
            log.warn("AI 助教响应解析失败：{}", e.getMessage());
            return Optional.empty();
        }
    }

    private static String normalizeBaseUrl(String baseUrl) {
        String trimmed = baseUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private static String abbreviate(String body) {
        if (body == null) {
            return "";
        }
        String single = body.replace('\n', ' ').replace('\r', ' ').trim();
        return single.length() <= 200 ? single : single.substring(0, 200) + "…";
    }
}
