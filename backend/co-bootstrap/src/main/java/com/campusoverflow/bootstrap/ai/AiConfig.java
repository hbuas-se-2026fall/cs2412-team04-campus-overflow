package com.campusoverflow.bootstrap.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.concurrent.Executor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.client.RestClient;

/** AI 自动回答装配配置：注册独立有界异步线程池与智谱 GLM 客户端。 */
@Configuration
@EnableAsync
@EnableConfigurationProperties(AiProperties.class)
public class AiConfig {

    private static final Logger log = LoggerFactory.getLogger(AiConfig.class);

    @Bean(name = "aiAnswerExecutor")
    public Executor aiAnswerExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(64);
        executor.setThreadNamePrefix("ai-answer-");
        // 队列满时直接丢弃并记日志，严禁 CallerRunsPolicy 反向阻塞 Web 请求线程。
        executor.setRejectedExecutionHandler((r, e) ->
                log.warn("AI 自动回答异步队列已满，降级跳过本次任务"));
        executor.initialize();
        return executor;
    }

    @Bean
    public AiChatClient aiChatClient(AiProperties properties, RestClient.Builder restClientBuilder,
                                     ObjectMapper mapper) {
        return new ZhipuGlmClient(properties, restClientBuilder, mapper);
    }
}
