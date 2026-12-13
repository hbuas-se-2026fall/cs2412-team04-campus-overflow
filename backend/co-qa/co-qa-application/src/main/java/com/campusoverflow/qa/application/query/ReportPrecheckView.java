package com.campusoverflow.qa.application.query;

/** 举报提交前检查：只返回重复状态和同内容待处理数量，不暴露其他举报人。 */
public record ReportPrecheckView(boolean alreadyPending, long sameTargetPendingCount) {
}
