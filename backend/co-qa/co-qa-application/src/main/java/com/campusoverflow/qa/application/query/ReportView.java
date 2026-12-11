package com.campusoverflow.qa.application.query;

import com.campusoverflow.qa.domain.ReportReason;
import com.campusoverflow.qa.domain.ReportStatus;
import com.campusoverflow.qa.domain.ReportTargetType;
import java.time.Instant;

/** 管理端举报队列视图：目标标题与操作人昵称在应用层通过 IdentityApi 补齐。 */
public record ReportView(long id, ReportTargetType targetType, long targetId, long questionId,
                         String questionTitle, long reporterId, String reporterName,
                         long targetAuthorId, String targetAuthorName, ReportReason reason, String detail,
                         ReportStatus status, Instant createdAt, Long handledBy, String handledByName,
                         Instant handledAt, String resolution, String contentExcerpt, boolean contentChanged,
                         String currentContentExcerpt, AiAdviceView aiAdvice) {
}
