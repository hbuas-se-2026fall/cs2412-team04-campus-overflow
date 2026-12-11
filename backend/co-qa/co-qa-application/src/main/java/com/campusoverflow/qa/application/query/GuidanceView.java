package com.campusoverflow.qa.application.query;

import com.campusoverflow.qa.domain.GuidanceStatus;
import java.time.Instant;

/** 管理员整改建议视图；SENT 之后对被举报人可见，INTERNAL 表示 AI 回答维护单。 */
public record GuidanceView(GuidanceStatus status, String text, String source, String model,
                           String promptVersion, Instant generatedAt, Long approvedBy, String approvedByName,
                           Instant approvedAt, Instant sentAt) {
}
