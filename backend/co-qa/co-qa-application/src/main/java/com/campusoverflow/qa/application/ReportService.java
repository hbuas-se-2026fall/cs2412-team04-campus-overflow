package com.campusoverflow.qa.application;

import com.campusoverflow.identity.api.IdentityApi;
import com.campusoverflow.identity.api.UserSummary;
import com.campusoverflow.qa.api.event.ReportAppealDecidedEvent;
import com.campusoverflow.qa.api.event.ReportCreatedEvent;
import com.campusoverflow.qa.api.event.ReportGuidanceSentEvent;
import com.campusoverflow.qa.api.event.ReportHandledEvent;
import com.campusoverflow.qa.application.command.AiAdviceCommand;
import com.campusoverflow.qa.application.command.CreateReportCommand;
import com.campusoverflow.qa.application.command.GuidanceDraft;
import com.campusoverflow.qa.application.command.ReportGuidanceGenerator;
import com.campusoverflow.qa.application.query.AiAdviceView;
import com.campusoverflow.qa.application.query.AppealContextView;
import com.campusoverflow.qa.application.query.AppealView;
import com.campusoverflow.qa.application.query.GuidanceView;
import com.campusoverflow.qa.application.query.ReportPrecheckView;
import com.campusoverflow.qa.application.query.ReportView;
import com.campusoverflow.qa.application.query.TargetSnapshot;
import com.campusoverflow.qa.domain.AiAdvice;
import com.campusoverflow.qa.domain.AiAdviceFeedback;
import com.campusoverflow.qa.domain.AiAdviceStatus;
import com.campusoverflow.qa.domain.AiRiskLevel;
import com.campusoverflow.qa.domain.Answer;
import com.campusoverflow.qa.domain.GuidanceStatus;
import com.campusoverflow.qa.domain.AnswerRepository;
import com.campusoverflow.qa.domain.Comment;
import com.campusoverflow.qa.domain.CommentRepository;
import com.campusoverflow.qa.domain.Question;
import com.campusoverflow.qa.domain.QuestionRepository;
import com.campusoverflow.qa.domain.Report;
import com.campusoverflow.qa.domain.ReportRepository;
import com.campusoverflow.qa.domain.ReportStatus;
import com.campusoverflow.qa.domain.ReportTargetType;
import com.campusoverflow.shared.audit.AuditTrail;
import com.campusoverflow.shared.domain.BusinessRuleException;
import com.campusoverflow.shared.domain.ConflictException;
import com.campusoverflow.shared.domain.ForbiddenException;
import com.campusoverflow.shared.domain.NotFoundException;
import com.campusoverflow.shared.event.EventIds;
import com.campusoverflow.shared.event.IntegrationEventPublisher;
import com.campusoverflow.shared.page.PageRequest;
import com.campusoverflow.shared.page.PageResult;
import com.campusoverflow.shared.security.Actor;
import com.campusoverflow.shared.security.SystemAccounts;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 举报与审核用例：任意登录用户可举报可见内容；管理员查看队列并处理/驳回。
 * 举报本身不删除内容，只记录审核结论，后续可在此基础上接内容隐藏/删除。
 */
@Service
public class ReportService {

    private final QuestionRepository questions;
    private final AnswerRepository answers;
    private final CommentRepository comments;
    private final ReportRepository reports;
    private final IdentityApi identity;
    private final AuditTrail audit;
    private final IntegrationEventPublisher events;
    private final ReportGuidanceGenerator guidanceGenerator;
    private final Clock clock;
    private final TransactionTemplate tx;

    public ReportService(QuestionRepository questions, AnswerRepository answers, CommentRepository comments,
                         ReportRepository reports, IdentityApi identity, AuditTrail audit,
                         IntegrationEventPublisher events, ReportGuidanceGenerator guidanceGenerator,
                         PlatformTransactionManager txManager, Clock clock) {
        this.questions = questions;
        this.answers = answers;
        this.comments = comments;
        this.reports = reports;
        this.identity = identity;
        this.audit = audit;
        this.events = events;
        this.guidanceGenerator = guidanceGenerator;
        this.tx = new TransactionTemplate(txManager);
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public TargetSnapshot targetSnapshot(Actor actor, ReportTargetType targetType, long targetId) {
        TargetInfo target = resolveTarget(actor, targetType, targetId);
        return new TargetSnapshot(target.questionId(), target.questionTitle(), target.targetAuthorId(),
                hash(target.content()), excerpt(target.content()));
    }

    @Transactional(readOnly = true)
    public ReportPrecheckView precheck(Actor actor, ReportTargetType targetType, long targetId) {
        resolveTarget(actor, targetType, targetId);
        return new ReportPrecheckView(reports.existsPending(actor.userId(), targetType, targetId),
                reports.countPendingByTarget(targetType, targetId));
    }

    @Transactional
    public long create(Actor actor, CreateReportCommand cmd) {
        TargetInfo target = resolveTarget(actor, cmd.targetType(), cmd.targetId());
        if (reports.existsPending(actor.userId(), cmd.targetType(), cmd.targetId())) {
            throw new ConflictException("QA-2004", "你已经举报过该内容，正在等待处理");
        }
        Instant now = clock.instant();
        String contentHash = hash(target.content());
        String contentExcerpt = excerpt(target.content());
        Report report = Report.open(cmd.targetType(), cmd.targetId(), target.questionId(), target.questionTitle(),
                actor.userId(), target.targetAuthorId(), cmd.reason(), cmd.detail(), contentHash, contentExcerpt, now);
        reports.save(report);
        audit.record("REPORT_CREATED", actor.userId(), "REPORT", String.valueOf(report.id()),
                cmd.targetType() + " #" + cmd.targetId() + " " + cmd.reason());
        // 发件箱异步投递：AI 建议生成慢/失败不会阻塞举报创建。
        events.publish(new ReportCreatedEvent(EventIds.next(), now, report.id(), cmd.targetType().name(),
                cmd.targetId(), target.questionId(), target.questionTitle(), actor.userId(),
                target.targetAuthorId(), cmd.reason().name(), report.detail(), contentExcerpt));
        return report.id();
    }

    @Transactional(readOnly = true)
    public PageResult<ReportView> list(Actor actor, ReportStatus status, PageRequest page) {
        requireAdmin(actor);
        PageResult<Report> result = reports.findPage(status, page);
        return new PageResult<>(toViews(result.items()), result.total(), result.page(), result.size());
    }

    /**
     * 按优先级排序待处理举报。当前实现最多扫描 200 条 PENDING 后内存排序，
     * 超过上限的部分通过队列分页/筛选处理；避免为演示项目引入额外索引/物化列。
     */
    @Transactional(readOnly = true)
    public PageResult<ReportView> listByPriority(Actor actor, PageRequest page) {
        requireAdmin(actor);
        PageResult<Report> result = reports.findPage(ReportStatus.PENDING, new PageRequest(1, 200));
        List<ReportView> views = new ArrayList<>(toViews(result.items()));
        views.sort(Comparator.comparingInt(ReportView::priorityScore).reversed()
                .thenComparing(ReportView::createdAt, Comparator.reverseOrder()));
        int from = Math.min((page.page() - 1) * page.size(), views.size());
        int to = Math.min(from + page.size(), views.size());
        return new PageResult<>(views.subList(from, to), result.total(), page.page(), page.size());
    }

    private List<ReportView> toViews(List<Report> items) {
        Set<Long> userIds = new HashSet<>();
        for (Report report : items) {
            userIds.add(report.reporterId());
            userIds.add(report.targetAuthorId());
            if (report.handledBy() != null) {
                userIds.add(report.handledBy());
            }
            if (report.aiAdvice().feedbackBy() != null) {
                userIds.add(report.aiAdvice().feedbackBy());
            }
            if (report.guidance().approvedBy() != null) {
                userIds.add(report.guidance().approvedBy());
            }
            if (report.appeal().decidedBy() != null) {
                userIds.add(report.appeal().decidedBy());
            }
        }
        Map<Long, UserSummary> users = userIds.isEmpty() ? Map.of() : identity.findUsers(userIds);
        Map<String, ContentState> contentStates = new HashMap<>();
        Map<String, RiskCounts> riskCountCache = new HashMap<>();
        Instant recentSince = clock.instant().minus(Duration.ofMinutes(10));
        List<ReportView> views = new ArrayList<>();
        for (Report report : items) {
            AiAdvice advice = report.aiAdvice();
            Long feedbackBy = advice.feedbackBy();
            AiAdviceView adviceView = new AiAdviceView(advice.status(), advice.suggestedReason(),
                    advice.riskLevel(), advice.confidence(), advice.summary(), advice.evidence(), advice.model(),
                    advice.promptVersion(), advice.generatedAt(), advice.feedback(), feedbackBy,
                    feedbackBy == null ? null : name(users, feedbackBy), advice.feedbackAt(),
                    advice.feedbackNote());
            ContentState state = contentState(report, contentStates);
            RiskCounts counts = riskCounts(report, recentSince, riskCountCache);
            List<String> signals = riskSignals(counts);
            int priority = priorityScore(advice, counts, state.changed());
            var guidance = report.guidance();
            GuidanceView guidanceView = new GuidanceView(guidance.status(), guidance.text(), guidance.source(),
                    guidance.model(), guidance.promptVersion(), guidance.generatedAt(), guidance.approvedBy(),
                    guidance.approvedBy() == null ? null : name(users, guidance.approvedBy()),
                    guidance.approvedAt(), guidance.sentAt());
            var appeal = report.appeal();
            AppealView appealView = new AppealView(appeal.status(), appeal.reason(), appeal.requestedAt(),
                    appeal.decidedBy(), appeal.decidedBy() == null ? null : name(users, appeal.decidedBy()),
                    appeal.decidedAt(), appeal.decisionNote());
            views.add(new ReportView(report.id(), report.targetType(), report.targetId(),
                    report.questionId(), report.questionTitle(), report.reporterId(),
                    name(users, report.reporterId()), report.targetAuthorId(),
                    name(users, report.targetAuthorId()), report.reason(), report.detail(),
                    report.status(), report.createdAt(), report.handledBy(),
                    report.handledBy() == null ? null : name(users, report.handledBy()), report.handledAt(),
                    report.resolution(), report.contentExcerpt(), state.changed(), state.currentExcerpt(),
                    priority, counts.pending(), counts.recent(), signals, adviceView, guidanceView, appealView));
        }
        return views;
    }

    @Transactional
    public void handle(Actor actor, long reportId, String decision, String note) {
        requireAdmin(actor);
        Report report = reports.findById(reportId)
                .orElseThrow(() -> new NotFoundException("QA-4004", "举报不存在"));
        boolean resolve = parseDecision(decision);
        Instant now = clock.instant();
        report.handle(actor, resolve, note, now);
        reports.save(report);
        audit.record(resolve ? "REPORT_RESOLVED" : "REPORT_DISMISSED", actor.userId(), "REPORT",
                String.valueOf(reportId), "target=" + report.targetType() + " #" + report.targetId());
        events.publish(new ReportHandledEvent(EventIds.next(), now, reportId, report.reporterId(),
                report.targetAuthorId(), report.questionId(), report.questionTitle(),
                report.status().name(), report.resolution()));
    }

    /** AI 建议异步生成成功；重复投递时领域层会忽略已完成的建议。 */
    @Transactional
    public void applyAiAdvice(long reportId, AiAdviceCommand cmd) {
        Report report = reports.findById(reportId)
                .orElseThrow(() -> new NotFoundException("QA-4004", "举报不存在"));
        if (report.aiAdvice().status() == AiAdviceStatus.READY) {
            return;
        }
        report.applyAiAdvice(cmd.suggestedReason(), cmd.riskLevel(), cmd.confidence(), cmd.summary(),
                cmd.evidence(), cmd.model(), cmd.promptVersion(), clock.instant());
        reports.save(report);
        audit.record("AI_ADVICE_GENERATED", SystemAccounts.AI_ASSISTANT_ID, "REPORT", String.valueOf(reportId),
                "model=" + cmd.model() + " risk=" + cmd.riskLevel());
    }

    /** AI 建议生成失败，只记录失败状态，不改变举报状态。 */
    @Transactional
    public void failAiAdvice(long reportId, String model, String promptVersion, String error) {
        Report report = reports.findById(reportId)
                .orElseThrow(() -> new NotFoundException("QA-4004", "举报不存在"));
        if (report.aiAdvice().status() == AiAdviceStatus.READY) {
            return;
        }
        report.failAiAdvice(model, promptVersion, clock.instant());
        reports.save(report);
        String detail = "model=" + model + " error=" + (error == null ? "unknown" : error);
        audit.record("AI_ADVICE_FAILED", SystemAccounts.AI_ASSISTANT_ID, "REPORT", String.valueOf(reportId),
                detail.length() > 500 ? detail.substring(0, 500) : detail);
    }

    /** 管理员采纳/推翻 AI 建议；只记录反馈，不改变举报处理结果。 */
    @Transactional
    public void recordAiAdviceFeedback(Actor actor, long reportId, AiAdviceFeedback feedback, String note) {
        requireAdmin(actor);
        Report report = reports.findById(reportId)
                .orElseThrow(() -> new NotFoundException("QA-4004", "举报不存在"));
        report.recordAiAdviceFeedback(actor, feedback, note, clock.instant());
        reports.save(report);
        String action = feedback == AiAdviceFeedback.ACCEPTED ? "AI_ADVICE_ACCEPTED" : "AI_ADVICE_OVERRIDDEN";
        audit.record(action, actor.userId(), "REPORT", String.valueOf(reportId),
                note == null || note.isBlank() ? null : note.strip());
    }

    /**
     * 生成整改建议草稿；优先 AI，失败时回退模板。
     *
     * <p>AI 调用放在事务外，生成后再用短事务加载最新版本保存，避免与异步 AI 初审建议
     * 同时更新同一举报时触发乐观锁冲突。</p>
     */
    public void generateGuidanceDraft(Actor actor, long reportId) {
        requireAdmin(actor);
        Report report = loadReport(reportId);
        GuidanceDraft draft = guidanceGenerator.generate(report);
        tx.executeWithoutResult(status -> {
            Report fresh = loadReport(reportId);
            fresh.applyGuidanceDraft(draft.text(), draft.source(), draft.model(), draft.promptVersion(),
                    clock.instant());
            reports.save(fresh);
            audit.record("GUIDANCE_GENERATED", actor.userId(), "REPORT", String.valueOf(reportId),
                    "source=" + draft.source());
        });
    }

    /** 管理员编辑草稿；发送前必须显式调用 sendGuidance。 */
    @Transactional
    public void updateGuidanceDraft(Actor actor, long reportId, String text) {
        requireAdmin(actor);
        Report report = loadReport(reportId);
        report.applyGuidanceDraft(text, "ADMIN", null, null, clock.instant());
        reports.save(report);
        audit.record("GUIDANCE_DRAFTED", actor.userId(), "REPORT", String.valueOf(reportId), null);
    }

    /** 管理员确认并发送整改建议；发送动作本身就是人工确认。 */
    @Transactional
    public void sendGuidance(Actor actor, long reportId, String text) {
        requireAdmin(actor);
        Report report = loadReport(reportId);
        Instant now = clock.instant();
        if (text != null && !text.isBlank()) {
            report.applyGuidanceDraft(text, "ADMIN", null, null, now);
        }
        report.approveGuidance(actor, report.guidance().text(), now);
        report.markGuidanceSent(actor, now);
        reports.save(report);
        audit.record("GUIDANCE_SENT", actor.userId(), "REPORT", String.valueOf(reportId), null);
        events.publish(new ReportGuidanceSentEvent(EventIds.next(), now, reportId, report.targetAuthorId(),
                report.questionId(), report.questionTitle(), report.guidance().text()));
    }

    /** 被举报人提交申诉；修改后复核也走这里，管理员结合内容变更快照判断。 */
    @Transactional
    public void requestAppeal(Actor actor, long reportId, String reason) {
        Report report = loadReport(reportId);
        report.requestAppeal(actor, reason, clock.instant());
        reports.save(report);
        audit.record("REPORT_APPEALED", actor.userId(), "REPORT", String.valueOf(reportId), null);
    }

    /** 管理员处理申诉。 */
    @Transactional
    public void decideAppeal(Actor actor, long reportId, boolean overturn, String note) {
        requireAdmin(actor);
        Report report = loadReport(reportId);
        report.decideAppeal(actor, overturn, note, clock.instant());
        reports.save(report);
        String action = overturn ? "APPEAL_OVERTURNED" : "APPEAL_UPHELD";
        audit.record(action, actor.userId(), "REPORT", String.valueOf(reportId),
                note == null || note.isBlank() ? null : note.strip());
        events.publish(new ReportAppealDecidedEvent(EventIds.next(), clock.instant(), reportId,
                report.targetAuthorId(), report.questionId(), report.questionTitle(),
                report.appeal().status().name(), report.appeal().decisionNote()));
    }

    /** 被举报人（或管理员）查看申诉页所需信息；绝不返回举报人身份和举报说明。 */
    @Transactional(readOnly = true)
    public AppealContextView getAppealContext(Actor actor, long reportId) {
        Report report = loadReport(reportId);
        if (!actor.isAdmin() && actor.userId() != report.targetAuthorId()) {
            throw new ForbiddenException("QA-3009", "只有被举报人可以查看该申诉");
        }
        ContentState state = contentState(report, new HashMap<>());
        var guidance = report.guidance();
        GuidanceView guidanceView = (actor.isAdmin() || guidance.status() == GuidanceStatus.SENT)
                ? new GuidanceView(guidance.status(), guidance.text(), guidance.source(), guidance.model(),
                guidance.promptVersion(), guidance.generatedAt(), guidance.approvedBy(), null,
                guidance.approvedAt(), guidance.sentAt())
                : null;
        var appeal = report.appeal();
        AppealView appealView = new AppealView(appeal.status(), appeal.reason(), appeal.requestedAt(),
                appeal.decidedBy(), null, appeal.decidedAt(), appeal.decisionNote());
        return new AppealContextView(report.id(), report.targetType(), report.targetId(), report.questionId(),
                report.questionTitle(), report.status(), report.reason(), report.resolution(), report.handledAt(),
                report.contentExcerpt(), state.changed(), state.currentExcerpt(), guidanceView, appealView);
    }

    private Report loadReport(long reportId) {
        return reports.findById(reportId)
                .orElseThrow(() -> new NotFoundException("QA-4004", "举报不存在"));
    }

    private TargetInfo resolveTarget(Actor actor, ReportTargetType type, long targetId) {
        if (type == null) {
            throw new BusinessRuleException("QA-1024", "举报对象类型不能为空");
        }
        return switch (type) {
            case QUESTION -> {
                Question question = loadQuestion(targetId);
                requireCanView(question, actor);
                yield new TargetInfo(question.id(), question.title().value(), question.authorId(),
                        questionContent(question));
            }
            case ANSWER -> {
                Answer answer = answers.findById(targetId)
                        .filter(a -> !a.isDeleted())
                        .orElseThrow(() -> new NotFoundException("QA-4002", "回答不存在或已删除"));
                Question question = loadQuestion(answer.questionId());
                requireCanView(question, actor);
                yield new TargetInfo(question.id(), question.title().value(), answer.authorId(),
                        answerContent(answer));
            }
            case COMMENT -> {
                Comment comment = comments.findById(targetId)
                        .orElseThrow(() -> new NotFoundException("QA-4003", "评论不存在"));
                Question question = loadQuestion(comment.questionId());
                requireCanView(question, actor);
                yield new TargetInfo(question.id(), question.title().value(), comment.authorId(),
                        commentContent(comment));
            }
        };
    }

    private Question loadQuestion(long questionId) {
        return questions.findById(questionId)
                .filter(q -> !q.isDeleted())
                .orElseThrow(() -> new NotFoundException("QA-4001", "问题不存在或已被删除"));
    }

    private void requireCanView(Question question, Actor actor) {
        if (question.courseId() == null || actor.isAdmin()
                || identity.isCourseMember(actor.userId(), question.courseId())) {
            return;
        }
        throw new ForbiddenException("QA-3006", "无权查看该课程的问题");
    }

    private static void requireAdmin(Actor actor) {
        if (!actor.isAdmin()) {
            throw new ForbiddenException("QA-3008", "只有管理员可以处理举报");
        }
    }

    private static boolean parseDecision(String decision) {
        String value = decision == null ? "" : decision.strip().toUpperCase(Locale.ROOT);
        if (value.equals("RESOLVE") || value.equals("RESOLVED")) {
            return true;
        }
        if (value.equals("DISMISS") || value.equals("DISMISSED")) {
            return false;
        }
        throw new BusinessRuleException("QA-1019", "处理动作只能是 RESOLVE 或 DISMISS");
    }

    private static String name(Map<Long, UserSummary> users, long userId) {
        if (SystemAccounts.isAi(userId)) {
            return SystemAccounts.AI_ASSISTANT_DISPLAY_NAME;
        }
        UserSummary user = users.get(userId);
        return user == null ? "用户#" + userId : user.displayName();
    }

    private static String questionContent(Question question) {
        return question.title().value() + "\n" + question.body().value();
    }

    private static String answerContent(Answer answer) {
        return answer.body().value();
    }

    private static String commentContent(Comment comment) {
        return comment.body();
    }

    private static String hash(String content) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(content.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JDK 缺少 SHA-256", e);
        }
    }

    /** 快照摘要限制 1000 字，避免把整篇 3 万字正文塞进事件/管理列表。 */
    private static String excerpt(String content) {
        String normalized = content == null ? "" : content.strip();
        if (normalized.isEmpty()) {
            return "（无内容）";
        }
        int length = normalized.codePointCount(0, normalized.length());
        if (length <= 1000) {
            return normalized;
        }
        return normalized.substring(0, normalized.offsetByCodePoints(0, 999)) + "…";
    }

    private ContentState contentState(Report report, Map<String, ContentState> cache) {
        if (report.contentHash() == null || report.contentHash().isBlank()) {
            return ContentState.UNCHANGED;
        }
        String key = report.targetType() + ":" + report.targetId();
        if (cache.containsKey(key)) {
            return cache.get(key);
        }
        String current = currentContent(report);
        ContentState state = ContentState.UNCHANGED;
        if (current != null) {
            boolean changed = !hash(current).equals(report.contentHash());
            state = new ContentState(changed, changed ? excerpt(current) : null);
        }
        cache.put(key, state);
        return state;
    }

    private String currentContent(Report report) {
        return switch (report.targetType()) {
            case QUESTION -> questions.findById(report.targetId())
                    .filter(question -> !question.isDeleted())
                    .map(ReportService::questionContent)
                    .orElse(null);
            case ANSWER -> answers.findById(report.targetId())
                    .filter(answer -> !answer.isDeleted())
                    .map(ReportService::answerContent)
                    .orElse(null);
            case COMMENT -> comments.findById(report.targetId())
                    .map(ReportService::commentContent)
                    .orElse(null);
        };
    }

    private RiskCounts riskCounts(Report report, Instant since, Map<String, RiskCounts> cache) {
        String key = report.targetType() + ":" + report.targetId();
        RiskCounts cached = cache.get(key);
        if (cached != null) {
            return cached;
        }
        RiskCounts counts = new RiskCounts(
                reports.countPendingByTarget(report.targetType(), report.targetId()),
                reports.countSinceByTarget(report.targetType(), report.targetId(), since),
                reports.countDistinctReportersSince(report.targetType(), report.targetId(), since));
        cache.put(key, counts);
        return counts;
    }

    private static List<String> riskSignals(RiskCounts counts) {
        List<String> signals = new ArrayList<>();
        if (counts.pending() > 1) {
            signals.add("同内容 " + counts.pending() + " 条待处理");
        }
        if (counts.recent() >= 5) {
            signals.add("10 分钟内 " + counts.recent() + " 条举报");
        }
        if (counts.recent() >= 5 && counts.distinctReporters() >= 3) {
            signals.add("可能是组织化举报");
        }
        return signals;
    }

    private static int priorityScore(AiAdvice advice, RiskCounts counts, boolean contentChanged) {
        int risk = switch (advice.riskLevel() == null ? AiRiskLevel.LOW : advice.riskLevel()) {
            case HIGH -> 300;
            case MEDIUM -> 200;
            case LOW -> 100;
        };
        int score = risk + (int) Math.min(counts.pending(), 10) * 5;
        if (counts.recent() >= 5) {
            score += 50;
        }
        if (counts.recent() >= 5 && counts.distinctReporters() >= 3) {
            score += 30;
        }
        if (contentChanged) {
            score += 20;
        }
        return score;
    }

    private record RiskCounts(long pending, long recent, long distinctReporters) {
    }

    private record ContentState(boolean changed, String currentExcerpt) {
        private static final ContentState UNCHANGED = new ContentState(false, null);
    }

    private record TargetInfo(long questionId, String questionTitle, long targetAuthorId, String content) {
    }
}
