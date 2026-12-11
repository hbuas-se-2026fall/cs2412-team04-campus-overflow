package com.campusoverflow.qa.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.campusoverflow.shared.domain.BusinessRuleException;
import com.campusoverflow.shared.domain.ConflictException;
import com.campusoverflow.shared.domain.ForbiddenException;
import com.campusoverflow.shared.security.Actor;
import com.campusoverflow.shared.security.Role;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ReportTest {

    private static final Instant NOW = Instant.parse("2026-12-10T04:00:00Z");
    private static final Actor ADMIN = new Actor(1, "管理员", Role.ADMIN);
    private static final Actor STUDENT = new Actor(2, "学生", Role.STUDENT);
    private static final String HASH = "a".repeat(64);
    private static final String EXCERPT = "举报时的内容快照";

    private static Report open(ReportTargetType type, long targetId, ReportReason reason, String detail) {
        return Report.open(type, targetId, 7, "问题标题足够长", 2, 3, reason, detail,
                HASH, EXCERPT, NOW);
    }

    @Test
    void openStartsPendingAndTrimsDetail() {
        Report report = open(ReportTargetType.ANSWER, 9, ReportReason.SPAM, "  垃圾内容  ");

        assertThat(report.status()).isEqualTo(ReportStatus.PENDING);
        assertThat(report.detail()).isEqualTo("垃圾内容");
        assertThat(report.questionId()).isEqualTo(7);
        assertThat(report.contentHash()).isEqualTo(HASH);
        assertThat(report.contentExcerpt()).isEqualTo(EXCERPT);
        assertThat(report.aiAdvice().status()).isEqualTo(AiAdviceStatus.PENDING);
    }

    @Test
    void aiSystemAccountCanBeReportedAsTargetAuthor() {
        Report report = Report.open(ReportTargetType.ANSWER, 9, 7, "问题标题足够长",
                2, -100, ReportReason.ABUSE, null, HASH, EXCERPT, NOW);

        assertThat(report.targetAuthorId()).isEqualTo(-100);
        assertThat(report.status()).isEqualTo(ReportStatus.PENDING);
    }

    @Test
    void adminCanResolveOrDismissOnlyOnce() {
        Report report = open(ReportTargetType.QUESTION, 7, ReportReason.ABUSE, null);

        report.handle(ADMIN, true, "已处理", NOW.plusSeconds(1));
        assertThat(report.status()).isEqualTo(ReportStatus.RESOLVED);
        assertThat(report.handledBy()).isEqualTo(1);
        assertThat(report.resolution()).isEqualTo("已处理");

        assertThatThrownBy(() -> report.handle(ADMIN, false, "再次处理", NOW.plusSeconds(2)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void nonAdminCannotHandleAndLongDetailRejected() {
        Report report = open(ReportTargetType.COMMENT, 5, ReportReason.OTHER, null);

        assertThatThrownBy(() -> report.handle(STUDENT, true, null, NOW.plusSeconds(1)))
                .isInstanceOf(ForbiddenException.class);

        String tooLong = "x".repeat(501);
        assertThatThrownBy(() -> open(ReportTargetType.COMMENT, 5, ReportReason.OTHER, tooLong))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void aiAdviceIsAdvisoryAndCanOnlyBeFeedbackByAdmin() {
        Report report = open(ReportTargetType.ANSWER, 9, ReportReason.SPAM, "疑似广告");

        report.applyAiAdvice(ReportReason.SPAM, AiRiskLevel.HIGH, 0.78, "疑似广告链接，建议核实",
                "内容包含短链接", "RULE_V1", "moderation-rule-v1", NOW.plusSeconds(1));
        assertThat(report.aiAdvice().status()).isEqualTo(AiAdviceStatus.READY);
        assertThat(report.aiAdvice().confidence()).isEqualTo(0.78);
        assertThat(report.status()).isEqualTo(ReportStatus.PENDING);

        assertThatThrownBy(() -> report.recordAiAdviceFeedback(STUDENT, AiAdviceFeedback.ACCEPTED, null,
                NOW.plusSeconds(2))).isInstanceOf(ForbiddenException.class);

        report.recordAiAdviceFeedback(ADMIN, AiAdviceFeedback.ACCEPTED, "建议准确", NOW.plusSeconds(3));
        assertThat(report.aiAdvice().feedback()).isEqualTo(AiAdviceFeedback.ACCEPTED);
        assertThat(report.aiAdvice().feedbackBy()).isEqualTo(1);
        assertThat(report.status()).isEqualTo(ReportStatus.PENDING);

        // 重复投递不能覆盖已经展示过的建议。
        report.applyAiAdvice(ReportReason.OTHER, AiRiskLevel.LOW, 0.1, "不应覆盖", null,
                "RULE_V1", "moderation-rule-v1", NOW.plusSeconds(4));
        assertThat(report.aiAdvice().suggestedReason()).isEqualTo(ReportReason.SPAM);
    }

    @Test
    void adviceFailureDoesNotChangeReportStatusAndFeedbackRequiresReady() {
        Report report = open(ReportTargetType.ANSWER, 9, ReportReason.SPAM, null);

        assertThatThrownBy(() -> report.recordAiAdviceFeedback(ADMIN, AiAdviceFeedback.ACCEPTED, null, NOW))
                .isInstanceOf(BusinessRuleException.class);

        report.failAiAdvice("RULE_V1", "moderation-rule-v1", NOW.plusSeconds(1));
        assertThat(report.aiAdvice().status()).isEqualTo(AiAdviceStatus.FAILED);
        assertThat(report.status()).isEqualTo(ReportStatus.PENDING);
    }
}
