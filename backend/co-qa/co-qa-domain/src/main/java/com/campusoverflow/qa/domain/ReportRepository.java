package com.campusoverflow.qa.domain;

import com.campusoverflow.shared.page.PageRequest;
import com.campusoverflow.shared.page.PageResult;
import java.time.Instant;
import java.util.Optional;

public interface ReportRepository {
    Report save(Report report);

    Optional<Report> findById(long id);

    /** 同一举报人对同一内容是否有待处理举报；用于防重复提交。 */
    boolean existsPending(long reporterId, ReportTargetType targetType, long targetId);

    /** 管理员审核队列；status 为 null 时查全部。 */
    PageResult<Report> findPage(ReportStatus status, PageRequest page);

    /** 同一目标当前待处理举报数（含本页所有举报）。 */
    long countPendingByTarget(ReportTargetType targetType, long targetId);

    /** 指定时间窗口内同一目标的举报数，用于突发举报预警。 */
    long countSinceByTarget(ReportTargetType targetType, long targetId, Instant since);

    /** 指定时间窗口内同一目标的不同举报人数，用于刷举报/团伙提示。 */
    long countDistinctReportersSince(ReportTargetType targetType, long targetId, Instant since);

    /** 历史 AI 建议为 SKIPPED/FAILED 的举报，用于管理员手动批量补建议。 */
    java.util.List<Report> findAiAdviceBackfillCandidates(Instant since, int limit);
}
