package com.campusoverflow.qa.domain;

import java.time.Instant;

/** 举报处理后的整改建议；AI 只生成草稿，管理员编辑确认后才会发给被举报人。 */
public record ReportGuidance(GuidanceStatus status, String text, String source, String model,
                             String promptVersion, Instant generatedAt, Long approvedBy, Instant approvedAt,
                             Instant sentAt) {

    public static ReportGuidance none() {
        return new ReportGuidance(GuidanceStatus.NONE, null, null, null, null, null, null, null, null);
    }
}
