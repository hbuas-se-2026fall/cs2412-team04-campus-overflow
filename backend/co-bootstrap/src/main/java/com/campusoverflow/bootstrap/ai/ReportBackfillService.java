package com.campusoverflow.bootstrap.ai;

import com.campusoverflow.qa.api.event.ReportCreatedEvent;
import com.campusoverflow.qa.domain.Report;
import com.campusoverflow.qa.domain.ReportRepository;
import com.campusoverflow.shared.event.EventIds;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/** 历史举报补 AI 建议：管理员触发，后台限量串行执行；失败只标记 FAILED。 */
@Service
public class ReportBackfillService {

    private static final Logger log = LoggerFactory.getLogger(ReportBackfillService.class);

    private final ReportRepository reports;
    private final ReportAiAdviceService adviceService;
    private final Clock clock;

    public ReportBackfillService(ReportRepository reports, ReportAiAdviceService adviceService, Clock clock) {
        this.reports = reports;
        this.adviceService = adviceService;
        this.clock = clock;
    }

    @Async("aiAnswerExecutor")
    public void run(List<Long> reportIds) {
        for (Long id : reportIds) {
            reports.findById(id).ifPresent(report -> {
                try {
                    adviceService.advise(event(report));
                } catch (Exception e) {
                    log.warn("历史举报 {} 补建议失败：{}", id, e.getMessage());
                }
            });
        }
    }

    private ReportCreatedEvent event(Report report) {
        Instant now = clock.instant();
        return new ReportCreatedEvent(EventIds.next(), now, report.id(), report.targetType().name(),
                report.targetId(), report.questionId(), report.questionTitle(), report.reporterId(),
                report.targetAuthorId(), report.reason().name(), report.detail(), report.contentExcerpt());
    }
}
