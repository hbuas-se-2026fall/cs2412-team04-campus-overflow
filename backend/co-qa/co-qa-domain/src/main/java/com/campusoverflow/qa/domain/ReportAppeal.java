package com.campusoverflow.qa.domain;

import java.time.Instant;

/** 被举报人对 RESOLVED 举报的一次申诉；“已修改申请复核”也走同一入口，由管理员结合内容快照判断。 */
public record ReportAppeal(AppealStatus status, String reason, Instant requestedAt, Long decidedBy,
                           Instant decidedAt, String decisionNote) {

    public static ReportAppeal none() {
        return new ReportAppeal(AppealStatus.NONE, null, null, null, null, null);
    }
}
