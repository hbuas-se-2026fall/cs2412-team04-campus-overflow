package com.campusoverflow.bootstrap.ai;

import com.campusoverflow.qa.api.event.ReportCreatedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * 举报创建后的 AI 建议监听器。
 *
 * <p>发件箱中继只负责投递事件；这里用独立异步线程生成建议，避免外部模型延迟反向阻塞发件箱。</p>
 */
@Component
public class ReportAiAdviceListener {

    private final ReportAiAdviceService service;

    public ReportAiAdviceListener(ReportAiAdviceService service) {
        this.service = service;
    }

    @Async("aiAnswerExecutor")
    @EventListener
    public void onReportCreated(ReportCreatedEvent event) {
        service.advise(event);
    }
}
