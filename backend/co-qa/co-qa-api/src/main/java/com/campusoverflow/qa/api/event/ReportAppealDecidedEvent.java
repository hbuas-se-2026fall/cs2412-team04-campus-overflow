package com.campusoverflow.qa.api.event;

import com.campusoverflow.shared.event.IntegrationEvent;
import java.time.Instant;

/** 管理员处理申诉：Discovery 转换为被举报人通知。 */
public record ReportAppealDecidedEvent(String eventId, Instant occurredAt, long reportId, long targetAuthorId,
                                       long questionId, String questionTitle, String appealStatus,
                                       String decisionNote) implements IntegrationEvent {
}
