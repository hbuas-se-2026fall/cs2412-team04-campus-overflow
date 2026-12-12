package com.campusoverflow.bootstrap.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.campusoverflow.qa.api.event.ReportCreatedEvent;
import com.campusoverflow.qa.application.command.AiAdviceCommand;
import com.campusoverflow.qa.domain.AiRiskLevel;
import com.campusoverflow.qa.domain.ReportReason;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AiReportAdviceGeneratorTest {

    private static final Instant NOW = Instant.parse("2026-12-11T00:00:00Z");
    private final AiProperties properties = new AiProperties();
    private final RuleBasedReportAdviceGenerator rule = new RuleBasedReportAdviceGenerator();

    private ReportCreatedEvent event(long targetAuthorId) {
        return new ReportCreatedEvent("evt-1", NOW, 42, "ANSWER", 9, 7,
                "问题标题足够长", 2, targetAuthorId, "OTHER", "疑似广告",
                "加微信领取资料 http://spam.example");
    }

    private AiReportAdviceGenerator generator(FakeClient client) {
        properties.setEnabled(true);
        properties.setApiKey("test-key");
        properties.setModel("glm-test");
        return new AiReportAdviceGenerator(client, properties, rule, new ObjectMapper());
    }

    @Test
    void parsesStructuredAiAdvice() {
        FakeClient client = new FakeClient("""
                ```json
                {"suggestedReason":"SPAM","riskLevel":"HIGH","confidence":0.82,
                 "summary":"疑似广告导流","evidence":"包含微信和外部链接"}
                ```
                """);

        Optional<AiAdviceCommand> advice = generator(client).generate(event(3));

        assertThat(advice).isPresent();
        assertThat(advice.orElseThrow().suggestedReason()).isEqualTo(ReportReason.SPAM);
        assertThat(advice.orElseThrow().riskLevel()).isEqualTo(AiRiskLevel.HIGH);
        assertThat(advice.orElseThrow().confidence()).isEqualTo(0.82);
        assertThat(advice.orElseThrow().model()).isEqualTo("glm-test");
        assertThat(advice.orElseThrow().promptVersion()).isEqualTo("moderation-llm-v1");
        assertThat(client.lastUserPrompt).contains("被举报内容快照");
    }

    @Test
    void aiAnswerUsesSpecialReviewPrompt() {
        FakeClient client = new FakeClient("""
                {"suggestedReason":"OTHER","riskLevel":"LOW","confidence":0.3,
                 "summary":"需要人工核实","evidence":"未发现明显违规"}
                """);

        generator(client).generate(event(-100));

        assertThat(client.lastUserPrompt).contains("AI 助教生成的回答")
                .contains("幻觉、答非所问、引用错误");
        assertThat(client.lastSystemPrompt).contains("不能建议自动删除");
    }

    @Test
    void invalidJsonFallsBackToRule() {
        FakeClient client = new FakeClient("这不是 JSON");

        Optional<AiAdviceCommand> advice = generator(client).generate(event(3));

        assertThat(advice).isPresent();
        assertThat(advice.orElseThrow().model()).isEqualTo("RULE_V1");
        assertThat(advice.orElseThrow().suggestedReason()).isEqualTo(ReportReason.SPAM);
    }

    @Test
    void disabledAiFallsBackWithoutCallingClient() {
        properties.setEnabled(false);
        FakeClient client = new FakeClient("should not be used");

        Optional<AiAdviceCommand> advice =
                new AiReportAdviceGenerator(client, properties, rule, new ObjectMapper()).generate(event(3));

        assertThat(advice).isPresent();
        assertThat(advice.orElseThrow().model()).isEqualTo("RULE_V1");
        assertThat(client.calls).isZero();
    }

    @Test
    void emptyProviderResponseFallsBackToRule() {
        FakeClient client = new FakeClient(null);

        Optional<AiAdviceCommand> advice = generator(client).generate(event(3));

        assertThat(advice).isPresent();
        assertThat(advice.orElseThrow().model()).isEqualTo("RULE_V1");
    }

    private static final class FakeClient implements AiChatClient {
        private final String response;
        private String lastSystemPrompt;
        private String lastUserPrompt;
        private int calls;

        private FakeClient(String response) {
            this.response = response;
        }

        @Override
        public Optional<String> complete(String systemPrompt, String userPrompt) {
            calls++;
            lastSystemPrompt = systemPrompt;
            lastUserPrompt = userPrompt;
            return Optional.ofNullable(response);
        }
    }
}
