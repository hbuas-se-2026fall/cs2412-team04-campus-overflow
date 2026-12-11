package com.campusoverflow.qa.domain;

import com.campusoverflow.shared.page.PageRequest;
import com.campusoverflow.shared.page.PageResult;
import java.util.Optional;

public interface ReportRepository {
    Report save(Report report);

    Optional<Report> findById(long id);

    /** 同一举报人对同一内容是否有待处理举报；用于防重复提交。 */
    boolean existsPending(long reporterId, ReportTargetType targetType, long targetId);

    /** 管理员审核队列；status 为 null 时查全部。 */
    PageResult<Report> findPage(ReportStatus status, PageRequest page);
}
