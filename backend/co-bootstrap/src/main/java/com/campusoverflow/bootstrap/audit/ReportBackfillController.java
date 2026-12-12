package com.campusoverflow.bootstrap.audit;

import com.campusoverflow.bootstrap.ai.AiProperties;
import com.campusoverflow.bootstrap.ai.ReportBackfillService;
import com.campusoverflow.qa.domain.ReportRepository;
import com.campusoverflow.shared.audit.AuditTrail;
import com.campusoverflow.shared.domain.BusinessRuleException;
import com.campusoverflow.shared.security.Actor;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 管理员手动补历史举报的 AI 建议；限量、异步、审计。 */
@RestController
public class ReportBackfillController {

    private final ReportRepository reports;
    private final ReportBackfillService backfill;
    private final AiProperties aiProperties;
    private final AuditTrail audit;
    private final Clock clock;

    public ReportBackfillController(ReportRepository reports, ReportBackfillService backfill,
                                    AiProperties aiProperties, AuditTrail audit, Clock clock) {
        this.reports = reports;
        this.backfill = backfill;
        this.aiProperties = aiProperties;
        this.audit = audit;
        this.clock = clock;
    }

    @PostMapping("/api/v1/admin/reports/ai-advice/backfill")
    public BackfillView backfill(@RequestBody(required = false) BackfillRequest req, Actor actor) {
        if (!aiProperties.isReady()) {
            throw new BusinessRuleException("QA-1028", "AI 未配置，不能批量补建议");
        }
        int days = req == null || req.days() == null ? 30 : req.days();
        int limit = req == null || req.limit() == null ? 20 : req.limit();
        int window = Math.min(365, Math.max(1, days));
        int max = Math.min(100, Math.max(1, limit));
        Timestamp since = Timestamp.from(clock.instant().minus(Duration.ofDays(window)));
        List<Long> ids = reports.findAiAdviceBackfillCandidates(since.toInstant(), max).stream()
                .map(report -> report.id()).toList();
        if (!ids.isEmpty()) {
            backfill.run(ids);
            audit.record("AI_ADVICE_BACKFILL_QUEUED", actor.userId(), "REPORT", "-",
                    "count=" + ids.size() + " days=" + window);
        }
        return new BackfillView(ids.size());
    }

    public record BackfillRequest(Integer days, Integer limit) {
    }

    public record BackfillView(int queued) {
    }
}
