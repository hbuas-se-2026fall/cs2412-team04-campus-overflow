package com.campusoverflow.qa.application;

import com.campusoverflow.identity.api.IdentityApi;
import com.campusoverflow.identity.api.UserSummary;
import com.campusoverflow.qa.api.event.ReportHandledEvent;
import com.campusoverflow.qa.application.command.CreateReportCommand;
import com.campusoverflow.qa.application.query.ReportView;
import com.campusoverflow.qa.domain.Answer;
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
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
    private final Clock clock;

    public ReportService(QuestionRepository questions, AnswerRepository answers, CommentRepository comments,
                         ReportRepository reports, IdentityApi identity, AuditTrail audit,
                         IntegrationEventPublisher events, Clock clock) {
        this.questions = questions;
        this.answers = answers;
        this.comments = comments;
        this.reports = reports;
        this.identity = identity;
        this.audit = audit;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    public long create(Actor actor, CreateReportCommand cmd) {
        TargetInfo target = resolveTarget(actor, cmd.targetType(), cmd.targetId());
        if (reports.existsPending(actor.userId(), cmd.targetType(), cmd.targetId())) {
            throw new ConflictException("QA-2004", "你已经举报过该内容，正在等待处理");
        }
        Report report = Report.open(cmd.targetType(), cmd.targetId(), target.questionId(), target.questionTitle(),
                actor.userId(), target.targetAuthorId(), cmd.reason(), cmd.detail(), clock.instant());
        reports.save(report);
        audit.record("REPORT_CREATED", actor.userId(), "REPORT", String.valueOf(report.id()),
                cmd.targetType() + " #" + cmd.targetId() + " " + cmd.reason());
        return report.id();
    }

    @Transactional(readOnly = true)
    public PageResult<ReportView> list(Actor actor, ReportStatus status, PageRequest page) {
        requireAdmin(actor);
        PageResult<Report> result = reports.findPage(status, page);
        Set<Long> userIds = new HashSet<>();
        for (Report report : result.items()) {
            userIds.add(report.reporterId());
            userIds.add(report.targetAuthorId());
            if (report.handledBy() != null) {
                userIds.add(report.handledBy());
            }
        }
        Map<Long, UserSummary> users = userIds.isEmpty() ? Map.of() : identity.findUsers(userIds);
        return result.map(report -> new ReportView(report.id(), report.targetType(), report.targetId(),
                report.questionId(), report.questionTitle(), report.reporterId(), name(users, report.reporterId()),
                report.targetAuthorId(), name(users, report.targetAuthorId()), report.reason(), report.detail(),
                report.status(), report.createdAt(), report.handledBy(),
                report.handledBy() == null ? null : name(users, report.handledBy()), report.handledAt(),
                report.resolution()));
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

    private TargetInfo resolveTarget(Actor actor, ReportTargetType type, long targetId) {
        if (type == null) {
            throw new BusinessRuleException("QA-1024", "举报对象类型不能为空");
        }
        return switch (type) {
            case QUESTION -> {
                Question question = loadQuestion(targetId);
                requireCanView(question, actor);
                yield new TargetInfo(question.id(), question.title().value(), question.authorId());
            }
            case ANSWER -> {
                Answer answer = answers.findById(targetId)
                        .filter(a -> !a.isDeleted())
                        .orElseThrow(() -> new NotFoundException("QA-4002", "回答不存在或已删除"));
                Question question = loadQuestion(answer.questionId());
                requireCanView(question, actor);
                yield new TargetInfo(question.id(), question.title().value(), answer.authorId());
            }
            case COMMENT -> {
                Comment comment = comments.findById(targetId)
                        .orElseThrow(() -> new NotFoundException("QA-4003", "评论不存在"));
                Question question = loadQuestion(comment.questionId());
                requireCanView(question, actor);
                yield new TargetInfo(question.id(), question.title().value(), comment.authorId());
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

    private record TargetInfo(long questionId, String questionTitle, long targetAuthorId) {
    }
}
