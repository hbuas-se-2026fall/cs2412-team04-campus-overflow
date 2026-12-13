package com.campusoverflow.bootstrap.audit;

import java.time.Instant;

/** 管理端审计日志的只读视图（audit_log + 操作人昵称）。 */
public record AuditEntryView(long id, Instant createdAt, String action, Long actorId, String actorName,
                             String targetType, String targetId, String detail) {
}
