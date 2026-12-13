package com.campusoverflow.qa.api.event;

import com.campusoverflow.shared.event.IntegrationEvent;
import java.time.Instant;

/**
 * 举报创建。第三批由 bootstrap 的 AI 审核建议监听器消费，生成只读建议；
 * 其他上下文也可据此做审核提醒/统计，不直接改变举报状态。
 */
public record ReportCreatedEvent(String eventId, Instant occurredAt, long reportId, String targetType,
                                 long targetId, long questionId, String questionTitle, long reporterId,
                                 long targetAuthorId, String reason, String detail, String contentExcerpt)
        implements IntegrationEvent {
}
