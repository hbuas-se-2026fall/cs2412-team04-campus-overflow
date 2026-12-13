package com.campusoverflow.bootstrap.audit;

import com.campusoverflow.bootstrap.ai.ReportAdviceGenerator;
import com.campusoverflow.qa.api.event.ReportCreatedEvent;
import com.campusoverflow.qa.application.ReportService;
import com.campusoverflow.qa.application.command.AiAdviceCommand;
import com.campusoverflow.qa.application.query.TargetSnapshot;
import com.campusoverflow.qa.domain.ReportTargetType;
import com.campusoverflow.shared.event.EventIds;
import com.campusoverflow.shared.security.Actor;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 举报前自检：只读、可选、按内容 hash 缓存；不创建举报，不影响任何审核状态。
 */
@RestController
public class ReportSelfCheckController {

    private static final Duration CACHE_TTL = Duration.ofMinutes(5);

    private final ReportService reports;
    private final ReportAdviceGenerator generator;
    private final Clock clock;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    public ReportSelfCheckController(ReportService reports, ReportAdviceGenerator generator, Clock clock) {
        this.reports = reports;
        this.generator = generator;
        this.clock = clock;
    }

    @PostMapping("/api/v1/reports/self-check")
    public SelfCheckView selfCheck(@Valid @RequestBody SelfCheckRequest req, Actor actor) {
        TargetSnapshot snapshot = reports.targetSnapshot(actor, req.targetType(), req.targetId());
        String key = req.targetType() + ":" + req.targetId() + ":" + snapshot.contentHash();
        Instant now = clock.instant();
        Cached cached = cache.get(key);
        if (cached != null && cached.expiresAt().isAfter(now)) {
            return cached.view().withCached(true);
        }
        ReportCreatedEvent event = new ReportCreatedEvent(EventIds.next(), now, 0, req.targetType().name(),
                req.targetId(), snapshot.questionId(), snapshot.questionTitle(), actor.userId(),
                snapshot.targetAuthorId(), "OTHER", "用户提交举报前自检", snapshot.contentExcerpt());
        Optional<AiAdviceCommand> advice = generator.generate(event);
        SelfCheckView view = advice.map(command -> new SelfCheckView(true, false, command.suggestedReason(),
                        command.riskLevel(), command.confidence(), command.summary(), command.evidence(),
                        command.model(), command.promptVersion()))
                .orElse(new SelfCheckView(false, false, null, null, null, null, null, null, null));
        cache.put(key, new Cached(view, now.plus(CACHE_TTL)));
        if (cache.size() > 500) {
            cache.entrySet().removeIf(entry -> entry.getValue().expiresAt().isBefore(now));
        }
        return view;
    }

    public record SelfCheckRequest(@NotNull ReportTargetType targetType, @Positive long targetId) {
    }

    public record SelfCheckView(boolean available, boolean cached,
                                com.campusoverflow.qa.domain.ReportReason suggestedReason,
                                com.campusoverflow.qa.domain.AiRiskLevel riskLevel, Double confidence,
                                String summary, String evidence, String model, String promptVersion) {
        private SelfCheckView withCached(boolean value) {
            return new SelfCheckView(available, value, suggestedReason, riskLevel, confidence, summary,
                    evidence, model, promptVersion);
        }
    }

    private record Cached(SelfCheckView view, Instant expiresAt) {
    }
}
