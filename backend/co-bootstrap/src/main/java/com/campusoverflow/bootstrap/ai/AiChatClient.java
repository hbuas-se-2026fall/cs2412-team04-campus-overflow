package com.campusoverflow.bootstrap.ai;

import java.util.Optional;

/** 轻量大模型对话端口：屏蔽外部 HTTP 细节，便于单测与切换免费 OpenAI 兼容服务（智谱 GLM / Ollama）。 */
public interface AiChatClient {

    /**
     * 请求一次非流式对话补全。失败、超时、未配置或返回空内容时返回 {@link Optional#empty()}，不抛异常阻塞主流程。
     */
    Optional<String> complete(String systemPrompt, String userPrompt);
}
