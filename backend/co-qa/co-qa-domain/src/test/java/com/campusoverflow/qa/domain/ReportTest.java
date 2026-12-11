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

    @Test
    void openStartsPendingAndTrimsDetail() {
        Report report = Report.open(ReportTargetType.ANSWER, 9, 7, "问题标题足够长",
                2, 3, ReportReason.SPAM, "  垃圾内容  ", NOW);

        assertThat(report.status()).isEqualTo(ReportStatus.PENDING);
        assertThat(report.detail()).isEqualTo("垃圾内容");
        assertThat(report.questionId()).isEqualTo(7);
    }

    @Test
    void aiSystemAccountCanBeReportedAsTargetAuthor() {
        Report report = Report.open(ReportTargetType.ANSWER, 9, 7, "问题标题足够长",
                2, -100, ReportReason.ABUSE, null, NOW);

        assertThat(report.targetAuthorId()).isEqualTo(-100);
        assertThat(report.status()).isEqualTo(ReportStatus.PENDING);
    }

    @Test
    void adminCanResolveOrDismissOnlyOnce() {
        Report report = Report.open(ReportTargetType.QUESTION, 7, 7, "问题标题足够长",
                2, 3, ReportReason.ABUSE, null, NOW);

        report.handle(ADMIN, true, "已处理", NOW.plusSeconds(1));
        assertThat(report.status()).isEqualTo(ReportStatus.RESOLVED);
        assertThat(report.handledBy()).isEqualTo(1);
        assertThat(report.resolution()).isEqualTo("已处理");

        assertThatThrownBy(() -> report.handle(ADMIN, false, "再次处理", NOW.plusSeconds(2)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void nonAdminCannotHandleAndLongDetailRejected() {
        Report report = Report.open(ReportTargetType.COMMENT, 5, 7, "问题标题足够长",
                2, 3, ReportReason.OTHER, null, NOW);

        assertThatThrownBy(() -> report.handle(STUDENT, true, null, NOW.plusSeconds(1)))
                .isInstanceOf(ForbiddenException.class);

        String tooLong = "x".repeat(501);
        assertThatThrownBy(() -> Report.open(ReportTargetType.COMMENT, 5, 7, "问题标题足够长",
                2, 3, ReportReason.OTHER, tooLong, NOW))
                .isInstanceOf(BusinessRuleException.class);
    }
}
