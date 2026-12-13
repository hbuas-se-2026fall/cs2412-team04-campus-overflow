package com.campusoverflow.qa.api.event;

import com.campusoverflow.shared.event.IntegrationEvent;
import java.time.Instant;

/** 举报被管理员处理：由 Discovery 转换为举报人通知。 */
public record ReportHandledEvent(String eventId, Instant occurredAt, long reportId, long reporterId,
                                 long targetAuthorId, long questionId, String questionTitle,
                                 String status, String resolution) implements IntegrationEvent {
}
