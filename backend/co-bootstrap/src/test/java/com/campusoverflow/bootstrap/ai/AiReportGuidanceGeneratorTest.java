package com.campusoverflow.bootstrap.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.campusoverflow.qa.application.command.TemplateReportGuidanceGenerator;
import com.campusoverflow.qa.domain.Report;
import com.campusoverflow.qa.domain.ReportReason;
import com.campusoverflow.qa.domain.ReportTargetType;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AiReportGuidanceGeneratorTest {

    private static final Instant NOW = Instant.parse("2026-12-11T00:00:00Z");
    private final AiProperties properties = new AiProperties();
    private final TemplateReportGuidanceGenerator template = new TemplateReportGuidanceGenerator();

    private Report report(long targetAuthorId) {
        Report report = Report.open(ReportTargetType.ANSWER, 9, 7, "问题标题足够长", 2, targetAuthorId,
                ReportReason.SPAM, "广告", "a".repeat(64), "包含广告链接 http://spam.example", NOW);
        report.handle(new com.campusoverflow.shared.security.Actor(1, "管理员",
                com.campusoverflow.shared.security.Role.ADMIN), true, "广告违规", NOW.plusSeconds(1));
        return report;
    }

    private AiReportGuidanceGenerator generator(FakeClient client) {
        properties.setEnabled(true);
        properties.setApiKey("test-key");
        properties.setModel("glm-test");
        return new AiReportGuidanceGenerator(client, properties, template);
    }

    @Test
    void usesAiDraftWhenConfigured() {
        FakeClient client = new FakeClient("请删除第 2 段的广告链接，并补充问题相关说明。");

        var draft = generator(client).generate(report(3));

        assertThat(draft.source()).isEqualTo("AI");
        assertThat(draft.model()).isEqualTo("glm-test");
        assertThat(draft.promptVersion()).isEqualTo("guidance-llm-v1");
        assertThat(draft.text()).contains("广告链接");
        assertThat(client.lastUserPrompt).contains("被举报内容快照");
    }

    @Test
    void aiAnswerGuidanceUsesMaintenancePrompt() {
        FakeClient client = new FakeClient("请更新知识库，补充引用。");

        generator(client).generate(report(-100));

        assertThat(client.lastUserPrompt).contains("内部维护单").contains("不要写给普通用户");
    }

    @Test
    void fallsBackToTemplateWhenAiDisabledOrEmpty() {
        properties.setEnabled(false);
        var disabled = new AiReportGuidanceGenerator(new FakeClient("ignored"), properties, template)
                .generate(report(3));
        assertThat(disabled.source()).isEqualTo("TEMPLATE");

        FakeClient empty = new FakeClient(null);
        var fallback = generator(empty).generate(report(3));
        assertThat(fallback.source()).isEqualTo("TEMPLATE");
    }

    private static final class FakeClient implements AiChatClient {
        private final String response;
        private String lastUserPrompt;

        private FakeClient(String response) {
            this.response = response;
        }

        @Override
        public Optional<String> complete(String systemPrompt, String userPrompt) {
            lastUserPrompt = userPrompt;
            return Optional.ofNullable(response);
        }
    }
}
