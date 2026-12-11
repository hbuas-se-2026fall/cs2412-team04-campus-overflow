package com.campusoverflow.bootstrap.audit;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 举报审核统计/周报/质量看板：只聚合数据，不改任何举报状态。 */
@RestController
public class ReportStatsController {

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public ReportStatsController(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @GetMapping("/api/v1/admin/reports/stats")
    public ReportStatsView stats(@RequestParam(defaultValue = "7") int days) {
        int window = Math.min(365, Math.max(1, days));
        Timestamp since = Timestamp.from(clock.instant().minus(Duration.ofDays(window)));
        Counts counts = jdbc.queryForObject("""
                SELECT COUNT(*) AS total,
                       COALESCE(SUM(status = 'PENDING'), 0) AS pending,
                       COALESCE(SUM(status = 'RESOLVED'), 0) AS resolved,
                       COALESCE(SUM(status = 'DISMISSED'), 0) AS dismissed,
                       COALESCE(SUM(ai_advice_status = 'READY'), 0) AS ai_ready,
                       COALESCE(SUM(ai_advice_status = 'FAILED'), 0) AS ai_failed,
                       COALESCE(SUM(ai_feedback = 'ACCEPTED'), 0) AS ai_accepted,
                       COALESCE(SUM(ai_feedback = 'OVERRIDDEN'), 0) AS ai_overridden,
                       AVG(CASE WHEN handled_at IS NOT NULL
                                THEN TIMESTAMPDIFF(SECOND, created_at, handled_at) / 60.0 END) AS avg_minutes
                FROM qa_report WHERE created_at >= ?
                """, (rs, rowNum) -> new Counts(rs.getLong("total"), rs.getLong("pending"),
                rs.getLong("resolved"), rs.getLong("dismissed"), rs.getLong("ai_ready"),
                rs.getLong("ai_failed"), rs.getLong("ai_accepted"), rs.getLong("ai_overridden"),
                rs.getObject("avg_minutes", Double.class)), since);

        Map<String, Long> byReason = new LinkedHashMap<>();
        jdbc.query("SELECT reason, COUNT(*) AS n FROM qa_report WHERE created_at >= ? GROUP BY reason ORDER BY n DESC",
                rs -> { byReason.put(rs.getString("reason"), rs.getLong("n")); }, since);

        List<ReasonStat> reasonStats = jdbc.query("""
                SELECT reason, COUNT(*) AS n,
                       COALESCE(SUM(status = 'RESOLVED'), 0) AS resolved,
                       COALESCE(SUM(status = 'DISMISSED'), 0) AS dismissed
                FROM qa_report WHERE created_at >= ?
                GROUP BY reason ORDER BY n DESC
                """, (rs, rowNum) -> new ReasonStat(rs.getString("reason"), rs.getLong("n"),
                rs.getLong("resolved"), rs.getLong("dismissed")), since);

        List<TopTarget> topTargets = jdbc.query("""
                SELECT question_id, MAX(question_title) AS title, COUNT(*) AS n
                FROM qa_report WHERE created_at >= ?
                GROUP BY question_id ORDER BY n DESC LIMIT 5
                """, (rs, rowNum) -> new TopTarget(rs.getLong("question_id"), rs.getString("title"),
                rs.getLong("n")), since);

        Counts c = counts == null ? new Counts(0, 0, 0, 0, 0, 0, 0, 0, null) : counts;
        return new ReportStatsView(window, c.total(), c.pending(), c.resolved(), c.dismissed(), byReason,
                reasonStats, c.avgMinutes(), c.aiReady(), c.aiFailed(), c.aiAccepted(), c.aiOverridden(),
                topTargets);
    }

    /**
     * 管理员周报：基于同一统计口径生成只读文字汇总，管理员可复制后自行发布；
     * 不自动发送、不改变任何举报状态。AI 关闭时也能稳定生成。
     */
    @GetMapping("/api/v1/admin/reports/weekly-report")
    public WeeklyReportView weeklyReport(@RequestParam(defaultValue = "7") int days) {
        ReportStatsView stats = stats(days);
        StringBuilder text = new StringBuilder();
        text.append("【举报审核周报】统计窗口：近 ").append(stats.days()).append(" 天\n");
        text.append("共收到举报 ").append(stats.total()).append(" 条：待处理 ")
                .append(stats.pending()).append("、已处理 ").append(stats.resolved())
                .append("、已驳回 ").append(stats.dismissed()).append("。\n");
        if (stats.avgHandlingMinutes() != null) {
            text.append("平均处理时长：").append(String.format("%.1f", stats.avgHandlingMinutes()))
                    .append(" 分钟。\n");
        }
        if (!stats.reasonStats().isEmpty()) {
            text.append("原因分布：");
            for (int i = 0; i < stats.reasonStats().size(); i++) {
                ReasonStat reason = stats.reasonStats().get(i);
                if (i > 0) {
                    text.append("；");
                }
                text.append(reason.reason()).append(' ').append(reason.total()).append(" 条")
                        .append("（处理 ").append(reason.resolved()).append(" / 驳回 ")
                        .append(reason.dismissed()).append('）');
            }
            text.append("。\n");
        }
        text.append("AI 建议：成功 ").append(stats.aiReady()).append(" / 失败 ")
                .append(stats.aiFailed()).append("；管理员采纳 ").append(stats.aiAccepted())
                .append(" / 推翻 ").append(stats.aiOverridden()).append("。\n");
        if (!stats.topTargets().isEmpty()) {
            text.append("被举报最多：");
            TopTarget top = stats.topTargets().get(0);
            text.append(top.questionTitle()).append("（").append(top.reportCount()).append(" 条）。\n");
        }
        text.append("建议：优先处理高风险和疑似爆发/组织化举报；AI 建议仅作参考，处理结果以人工结论为准。");
        return new WeeklyReportView(stats.days(), text.toString(), "TEMPLATE");
    }

    public record ReportStatsView(int days, long total, long pending, long resolved, long dismissed,
                                  Map<String, Long> byReason, List<ReasonStat> reasonStats,
                                  Double avgHandlingMinutes, long aiReady, long aiFailed, long aiAccepted,
                                  long aiOverridden, List<TopTarget> topTargets) {
    }

    public record WeeklyReportView(int days, String text, String source) {
    }

    public record ReasonStat(String reason, long total, long resolved, long dismissed) {
    }

    public record TopTarget(long questionId, String questionTitle, long reportCount) {
    }

    private record Counts(long total, long pending, long resolved, long dismissed, long aiReady,
                          long aiFailed, long aiAccepted, long aiOverridden, Double avgMinutes) {
    }
}
