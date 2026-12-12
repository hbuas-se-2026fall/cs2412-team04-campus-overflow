package com.campusoverflow.qa.application.query;

import com.campusoverflow.qa.domain.ReportReason;
import com.campusoverflow.qa.domain.ReportStatus;
import com.campusoverflow.qa.domain.ReportTargetType;
import java.time.Instant;

/** 被举报人申诉页视图：只包含目标内容与处理结论，不包含举报人及举报说明。 */
public record AppealContextView(long reportId, ReportTargetType targetType, long targetId, long questionId,
                                String questionTitle, ReportStatus status, ReportReason reason,
                                String resolution, Instant handledAt, String contentExcerpt,
                                boolean contentChanged, String currentContentExcerpt,
                                GuidanceView guidance, AppealView appeal) {
}
