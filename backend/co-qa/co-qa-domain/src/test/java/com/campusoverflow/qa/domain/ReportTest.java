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
    void guidanceMustBeApprovedBeforeSending() {
        Actor author = new Actor(3, "被举报人", Role.STUDENT);
        Report report = open(ReportTargetType.ANSWER, 9, ReportReason.SPAM, null);
        report.handle(ADMIN, true, "已处理", NOW.plusSeconds(1));

        report.applyGuidanceDraft("请删除广告链接", "TEMPLATE", "RULE_V1", "g1", NOW.plusSeconds(2));
        assertThat(report.guidance().status()).isEqualTo(GuidanceStatus.DRAFT);
        assertThat(report.guidance().approvedBy()).isNull();

        report.approveGuidance(ADMIN, "请删除广告链接并补充说明", NOW.plusSeconds(3));
        assertThat(report.guidance().status()).isEqualTo(GuidanceStatus.APPROVED);
        assertThat(report.guidance().approvedBy()).isEqualTo(1);

        report.markGuidanceSent(ADMIN, NOW.plusSeconds(4));
        assertThat(report.guidance().status()).isEqualTo(GuidanceStatus.SENT);
        assertThat(report.guidance().sentAt()).isEqualTo(NOW.plusSeconds(4));
        assertThat(author.userId()).isEqualTo(report.targetAuthorId());
    }

    @Test
    void aiAnswerGuidanceIsInternalAndCannotBeSentToUser() {
        Report report = open(ReportTargetType.ANSWER, 9, ReportReason.OTHER, null);
        report.handle(ADMIN, true, "已处理", NOW.plusSeconds(1));
        // 用 AI 系统账号作为被举报人。
        Report aiReport = Report.open(ReportTargetType.ANSWER, 9, 7, "问题标题足够长", 2, -100,
                ReportReason.OTHER, null, HASH, EXCERPT, NOW);
        aiReport.handle(ADMIN, true, "已处理", NOW.plusSeconds(1));
        aiReport.applyGuidanceDraft("请更新知识库", "TEMPLATE", "RULE_V1", "g1", NOW.plusSeconds(2));

        assertThat(aiReport.guidance().status()).isEqualTo(GuidanceStatus.INTERNAL);
        assertThatThrownBy(() -> aiReport.approveGuidance(ADMIN, "不能发送", NOW.plusSeconds(3)))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> aiReport.markGuidanceSent(ADMIN, NOW.plusSeconds(3)))
                .isInstanceOf(BusinessRuleException.class);
        assertThat(report.guidance().status()).isEqualTo(GuidanceStatus.NONE);
    }

    @Test
    void targetAuthorCanAppealOnceAndAdminDecides() {
        Actor author = new Actor(3, "被举报人", Role.STUDENT);
        Actor stranger = new Actor(4, "路人", Role.STUDENT);
        Report report = open(ReportTargetType.ANSWER, 9, ReportReason.ABUSE, null);
        report.handle(ADMIN, true, "已处理", NOW.plusSeconds(1));

        assertThatThrownBy(() -> report.requestAppeal(stranger, "不是我", NOW.plusSeconds(2)))
                .isInstanceOf(ForbiddenException.class);
        report.requestAppeal(author, "已修改并补充来源", NOW.plusSeconds(2));
        assertThat(report.appeal().status()).isEqualTo(AppealStatus.PENDING);
        assertThatThrownBy(() -> report.requestAppeal(author, "再次申诉", NOW.plusSeconds(3)))
                .isInstanceOf(ConflictException.class);

        report.decideAppeal(ADMIN, true, "修改后可以恢复", NOW.plusSeconds(4));
        assertThat(report.appeal().status()).isEqualTo(AppealStatus.OVERTURNED);
        assertThat(report.appeal().decidedBy()).isEqualTo(1);
        assertThat(report.appeal().decisionNote()).isEqualTo("修改后可以恢复");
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
