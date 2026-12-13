package com.campusoverflow.bootstrap.ai;

import com.campusoverflow.qa.api.event.ReportCreatedEvent;
import com.campusoverflow.qa.application.ReportService;
import com.campusoverflow.qa.application.command.AiAdviceCommand;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 举报 AI 建议编排：只生成只读建议，任何失败都降级为“无建议”，不阻塞举报/审核。
 */
@Service
public class ReportAiAdviceService {

    private static final Logger log = LoggerFactory.getLogger(ReportAiAdviceService.class);

    private final ReportService reports;
    private final ReportAdviceGenerator generator;

    public ReportAiAdviceService(ReportService reports, ReportAdviceGenerator generator) {
        this.reports = reports;
        this.generator = generator;
    }

    public void advise(ReportCreatedEvent event) {
        if (event == null || event.reportId() <= 0) {
            return;
        }
        try {
            Optional<AiAdviceCommand> advice = generator.generate(event);
            if (advice.isPresent()) {
                reports.applyAiAdvice(event.reportId(), advice.get());
                return;
            }
            reports.failAiAdvice(event.reportId(), "RULE_V1", "moderation-rule-v1", "生成器未返回建议");
        } catch (Exception e) {
            log.warn("举报 {} 的 AI 建议生成失败，已降级为无建议：{}", event.reportId(), e.getMessage());
            try {
                reports.failAiAdvice(event.reportId(), "RULE_V1", "moderation-rule-v1", e.getMessage());
            } catch (Exception ignored) {
                // 失败记录本身失败不能影响后续举报；事件投递已异步隔离。
            }
        }
    }
}
