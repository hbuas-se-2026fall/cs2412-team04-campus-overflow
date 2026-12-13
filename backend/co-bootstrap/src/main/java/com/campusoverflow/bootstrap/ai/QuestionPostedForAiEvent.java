package com.campusoverflow.bootstrap.ai;

import com.campusoverflow.qa.api.event.QuestionPostedEvent;

/**
 * co-bootstrap 内部包装事件：与 {@link QuestionPostedEvent} 类型分离，
 * 避免触发 {@code OutboxRelay} 订阅者重复消费，同时利用 Spring {@code AFTER_COMMIT}
 * 在独立异步线程池触发 AI 自动回答而不阻塞提问主链路与发件箱分区。
 */
public record QuestionPostedForAiEvent(QuestionPostedEvent source) {
}
