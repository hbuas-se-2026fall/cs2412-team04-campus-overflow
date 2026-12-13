package com.campusoverflow.qa.api.event;

import com.campusoverflow.shared.event.IntegrationEvent;
import java.time.Instant;

/** 管理员确认发送整改建议：Discovery 转换为被举报人通知。 */
public record ReportGuidanceSentEvent(String eventId, Instant occurredAt, long reportId, long targetAuthorId,
                                      long questionId, String questionTitle, String guidanceText)
        implements IntegrationEvent {
}
