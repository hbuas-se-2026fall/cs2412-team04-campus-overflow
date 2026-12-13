package com.campusoverflow.bootstrap.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.campusoverflow.qa.api.event.ReportCreatedEvent;
import com.campusoverflow.qa.application.command.AiAdviceCommand;
import com.campusoverflow.qa.domain.AiRiskLevel;
import com.campusoverflow.qa.domain.ReportReason;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RuleBasedReportAdviceGeneratorTest {

    private final RuleBasedReportAdviceGenerator generator = new RuleBasedReportAdviceGenerator();

    private static ReportCreatedEvent event(ReportReason reason, String detail, String excerpt) {
        return new ReportCreatedEvent("evt-1", Instant.parse("2026-12-11T00:00:00Z"), 42,
                "ANSWER", 9, 7, "问题标题足够长", 2, 3, reason.name(), detail, excerpt);
    }

    @Test
    void detectsSpamFromDetailAndReturnsAdvisoryRisk() {
        Optional<AiAdviceCommand> advice = generator.generate(
                event(ReportReason.OTHER, "内容里有广告链接", "加微信领取资料 http://spam.example"));

        assertThat(advice).isPresent();
        assertThat(advice.orElseThrow().suggestedReason()).isEqualTo(ReportReason.SPAM);
        assertThat(advice.orElseThrow().riskLevel()).isEqualTo(AiRiskLevel.HIGH);
        assertThat(advice.orElseThrow().model()).isEqualTo("RULE_V1");
        assertThat(advice.orElseThrow().summary()).contains("人工核实");
        assertThat(advice.orElseThrow().evidence()).hasSizeLessThanOrEqualTo(1000);
    }

    @Test
    void fallsBackToReportedReasonWhenNoKeywordMatches() {
        Optional<AiAdviceCommand> advice = generator.generate(
                event(ReportReason.OFF_TOPIC, "与课程无关", "这是一段普通的问题正文"));

        assertThat(advice).isPresent();
        assertThat(advice.orElseThrow().suggestedReason()).isEqualTo(ReportReason.OFF_TOPIC);
        assertThat(advice.orElseThrow().riskLevel()).isEqualTo(AiRiskLevel.MEDIUM);
    }

    @Test
    void emptyEventIsIgnored() {
        assertThat(generator.generate(null)).isEmpty();
    }
}
