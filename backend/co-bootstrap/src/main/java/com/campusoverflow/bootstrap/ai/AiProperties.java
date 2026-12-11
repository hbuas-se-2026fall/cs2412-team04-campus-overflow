package com.campusoverflow.bootstrap.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * AI 自动回答（内置智谱 GLM OpenAI 兼容接口）配置属性。
 * 默认 {@code enabled=false}，保证无 API Key 或无外网的 CI 与常规测试零外部依赖。
 */
@ConfigurationProperties(prefix = "co.ai")
public class AiProperties {

    private boolean enabled = false;
    private String provider = "zhipu-glm";
    private String baseUrl = "https://open.bigmodel.cn/api/paas/v4";
    private String apiKey = "";
    private String model = "glm-4-flash";
    private int timeoutMs = 15000;
    private int maxTokens = 800;
    private String botUsername = "ai_assistant";
    private int ragTopK = 3;

    public boolean isReady() {
        return enabled
                && baseUrl != null && !baseUrl.isBlank()
                && apiKey != null && !apiKey.isBlank()
                && model != null && !model.isBlank();
    }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }

    public String getBaseUrl() { return baseUrl; }
    public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }

    public String getApiKey() { return apiKey; }
    public void setApiKey(String apiKey) { this.apiKey = apiKey; }

    public String getModel() { return model; }
    public void setModel(String model) { this.model = model; }

    public int getTimeoutMs() { return Math.max(1000, timeoutMs); }
    public void setTimeoutMs(int timeoutMs) { this.timeoutMs = timeoutMs; }

    public int getMaxTokens() { return Math.max(100, maxTokens); }
    public void setMaxTokens(int maxTokens) { this.maxTokens = maxTokens; }

    public String getBotUsername() { return botUsername; }
    public void setBotUsername(String botUsername) { this.botUsername = botUsername; }

    public int getRagTopK() { return Math.max(0, Math.min(10, ragTopK)); }
    public void setRagTopK(int ragTopK) { this.ragTopK = ragTopK; }
}
