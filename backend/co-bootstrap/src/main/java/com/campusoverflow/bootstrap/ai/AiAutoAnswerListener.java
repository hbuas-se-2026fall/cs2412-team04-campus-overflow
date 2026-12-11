package com.campusoverflow.bootstrap.ai;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 监听提问事务提交后的内部事件，在独立异步线程池 {@code aiAnswerExecutor} 中触发 AI 自动回答。
 * 与 {@code OutboxRelay} 物理隔离，外部免费 AI 限流或超时不会影响任何发件箱分区。
 */
@Component
public class AiAutoAnswerListener {

    private final AiAutoAnswerService service;

    public AiAutoAnswerListener(AiAutoAnswerService service) {
        this.service = service;
    }

    @Async("aiAnswerExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onQuestionPosted(QuestionPostedForAiEvent event) {
        if (event == null || event.source() == null) {
            return;
        }
        service.generateAndSubmit(event.source());
    }
}
