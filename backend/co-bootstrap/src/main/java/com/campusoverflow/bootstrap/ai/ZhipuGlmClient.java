package com.campusoverflow.bootstrap.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * 智谱 BigModel（OpenAI 兼容 {@code /chat/completions}）HTTP 客户端。
 * 同样兼容本地 Ollama（只需将 {@code co.ai.base-url} 改为 Ollama 的 {@code /v1} 地址）。
 */
public class ZhipuGlmClient implements AiChatClient {

    private static final Logger log = LoggerFactory.getLogger(ZhipuGlmClient.class);

    private final AiProperties properties;
    private final RestClient restClient;
    private final ObjectMapper mapper;

    public ZhipuGlmClient(AiProperties properties, RestClient.Builder builder, ObjectMapper mapper) {
        this.properties = properties;
        this.mapper = mapper;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        Duration timeout = Duration.ofMillis(properties.getTimeoutMs());
        factory.setConnectTimeout(timeout);
        factory.setReadTimeout(timeout);
        this.restClient = builder.requestFactory(factory).build();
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
            String raw = restClient.post()
                    .uri(endpoint)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.getApiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(String.class);
            return extractContent(raw);
        } catch (Exception e) {
            // 严禁打印 apiKey；外部免费接口超时、限流（429）或 5xx 时降级跳过，不影响正常问答。
            log.warn("AI 助教调用失败（provider={}, model={}）：{}",
                    properties.getProvider(), properties.getModel(), e.getMessage());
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
}
