package com.campusoverflow.bootstrap.audit;

import com.campusoverflow.bootstrap.ai.AiChatClient;
import com.campusoverflow.bootstrap.ai.AiProperties;
import com.campusoverflow.identity.api.IdentityApi;
import com.campusoverflow.shared.security.Actor;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 课程教师/助教匿名趋势与 FAQ/公告草稿；不包含举报人身份或举报原文。 */
@RestController
public class CourseReportInsightsController {

    private static final Logger log = LoggerFactory.getLogger(CourseReportInsightsController.class);

    private final JdbcTemplate jdbc;
    private final IdentityApi identity;
    private final AiChatClient chatClient;
    private final AiProperties aiProperties;
    private final Clock clock;

    public CourseReportInsightsController(JdbcTemplate jdbc, IdentityApi identity, AiChatClient chatClient,
                                          AiProperties aiProperties, Clock clock) {
        this.jdbc = jdbc;
        this.identity = identity;
        this.chatClient = chatClient;
        this.aiProperties = aiProperties;
        this.clock = clock;
    }

    @GetMapping("/api/v1/courses/{courseId}/report-trends")
    public TrendView trends(@PathVariable long courseId, @RequestParam(defaultValue = "30") int days,
                            Actor actor) {
        requireCourseManager(courseId, actor);
        int window = Math.min(365, Math.max(1, days));
        Timestamp since = Timestamp.from(clock.instant().minus(Duration.ofDays(window)));
        List<ReasonTrend> reasons = jdbc.query("""
                SELECT r.reason, COUNT(*) AS n,
                       COALESCE(SUM(r.status = 'PENDING'), 0) AS pending,
                       COALESCE(SUM(r.status = 'RESOLVED'), 0) AS resolved,
                       COALESCE(SUM(r.status = 'DISMISSED'), 0) AS dismissed
                FROM qa_report r JOIN qa_question q ON q.id = r.question_id
                WHERE q.course_id = ? AND r.created_at >= ?
                GROUP BY r.reason ORDER BY n DESC
                """, (rs, rowNum) -> new ReasonTrend(rs.getString("reason"), rs.getLong("n"),
                rs.getLong("pending"), rs.getLong("resolved"), rs.getLong("dismissed")), courseId, since);
        long total = reasons.stream().mapToLong(ReasonTrend::total).sum();
        long pending = reasons.stream().mapToLong(ReasonTrend::pending).sum();
        long resolved = reasons.stream().mapToLong(ReasonTrend::resolved).sum();
        long dismissed = reasons.stream().mapToLong(ReasonTrend::dismissed).sum();
        List<TopQuestion> top = jdbc.query("""
                SELECT r.question_id, MAX(r.question_title) AS title, COUNT(*) AS n
                FROM qa_report r JOIN qa_question q ON q.id = r.question_id
                WHERE q.course_id = ? AND r.created_at >= ?
                GROUP BY r.question_id ORDER BY n DESC LIMIT 5
                """, (rs, rowNum) -> new TopQuestion(rs.getLong("question_id"),
                rs.getString("title"), rs.getLong("n")), courseId, since);
        return new TrendView(window, total, pending, resolved, dismissed, reasons, top);
    }

    @PostMapping("/api/v1/courses/{courseId}/report-faq-draft")
    public DraftView faqDraft(@PathVariable long courseId, @RequestParam(defaultValue = "30") int days,
                              Actor actor) {
        requireCourseManager(courseId, actor);
        TrendView trend = trends(courseId, days, actor);
        String summary = summaryText(trend);
        if (aiProperties.isReady()) {
            try {
                Optional<String> reply = chatClient.complete("""
                        你是校园课程社区助教。根据给定的匿名举报统计，起草一段课程 FAQ/公告草稿。
                        只使用统计数字，不要编造具体学生、举报人或举报原文；语气中性、简洁，不超过300字。
                        """, summary);
                if (reply.isPresent() && !reply.get().isBlank()) {
                    return new DraftView(limit(reply.get(), 2000), "AI", aiProperties.getModel());
                }
            } catch (Exception e) {
                log.warn("课程 {} 的 FAQ AI 草稿失败，回退模板：{}", courseId, e.getMessage());
            }
        }
        return new DraftView(template(summary), "TEMPLATE", "RULE_V1");
    }

    private void requireCourseManager(long courseId, Actor actor) {
        if (!actor.isAdmin() && !identity.canManageCourse(actor.userId(), courseId)) {
            throw new com.campusoverflow.shared.domain.ForbiddenException("ID-3004",
                    "只有课程教师、助教或管理员可以查看该课程审核趋势");
        }
    }

    private static String summaryText(TrendView trend) {
        StringBuilder sb = new StringBuilder();
        sb.append("统计窗口：").append(trend.days()).append(" 天\n");
        sb.append("举报总数：").append(trend.total()).append("，待处理：").append(trend.pending())
                .append("，已处理：").append(trend.resolved()).append("，已驳回：").append(trend.dismissed())
                .append('\n');
        for (ReasonTrend reason : trend.reasons()) {
            sb.append(reason.reason()).append("：").append(reason.total()).append(" 条\n");
        }
        return sb.toString();
    }

    private static String template(String summary) {
        return "【课程社区提醒草稿】\n" + summary + "建议在课程公告或 FAQ 中说明常见违规类型、"
                + "提问时需附上具体上下文和来源，并提醒同学避免广告、人身攻击和离题内容。";
    }

    private static String limit(String text, int max) {
        String trimmed = text.strip();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max - 1) + "…";
    }

    public record TrendView(int days, long total, long pending, long resolved, long dismissed,
                            List<ReasonTrend> reasons, List<TopQuestion> topQuestions) {
    }

    public record ReasonTrend(String reason, long total, long pending, long resolved, long dismissed) {
    }

    public record TopQuestion(long questionId, String questionTitle, long reportCount) {
    }

    public record DraftView(String text, String source, String model) {
    }
}
