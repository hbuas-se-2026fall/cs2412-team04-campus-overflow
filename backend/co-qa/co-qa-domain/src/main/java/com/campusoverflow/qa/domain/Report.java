package com.campusoverflow.qa.domain;

import com.campusoverflow.shared.domain.BusinessRuleException;
import com.campusoverflow.shared.domain.ConflictException;
import com.campusoverflow.shared.domain.ForbiddenException;
import com.campusoverflow.shared.domain.Guard;
import com.campusoverflow.shared.security.Actor;
import java.time.Instant;
import java.util.Objects;

/**
 * 举报聚合：记录举报，并由管理员把 PENDING 处理为 RESOLVED / DISMISSED。
 * 举报不直接删除内容；审核结论由管理员后续处理。
 */
public class Report {

    private static final int MAX_TEXT = 500;

    private Long id;
    private final ReportTargetType targetType;
    private final long targetId;
    private final long questionId;
    private final String questionTitle;
    private final long reporterId;
    private final long targetAuthorId;
    private final ReportReason reason;
    private final String detail;
    private ReportStatus status;
    private Long handledBy;
    private Instant handledAt;
    private String resolution;
    private final Instant createdAt;
    private final long version;

    private Report(Long id, ReportTargetType targetType, long targetId, long questionId, String questionTitle,
                   long reporterId, long targetAuthorId, ReportReason reason, String detail, ReportStatus status,
                   Long handledBy, Instant handledAt, String resolution, Instant createdAt, long version) {
        this.id = id;
        this.targetType = Objects.requireNonNull(targetType);
        this.targetId = targetId;
        this.questionId = questionId;
        this.questionTitle = Objects.requireNonNull(questionTitle);
        this.reporterId = reporterId;
        this.targetAuthorId = targetAuthorId;
        this.reason = Objects.requireNonNull(reason);
        this.detail = detail;
        this.status = Objects.requireNonNull(status);
        this.handledBy = handledBy;
        this.handledAt = handledAt;
        this.resolution = resolution;
        this.createdAt = Objects.requireNonNull(createdAt);
        this.version = version;
    }

    public static Report open(ReportTargetType targetType, long targetId, long questionId, String questionTitle,
                              long reporterId, long targetAuthorId, ReportReason reason, String detail,
                              Instant now) {
        Guard.requireNonNull(targetType, "QA-1024", "举报对象类型");
        Guard.requireNonNull(reason, "QA-1024", "举报原因");
        // targetAuthorId 可能是 AI 助教的系统负 ID（-100），不能按普通用户正 ID 校验。
        if (targetId <= 0 || questionId <= 0 || reporterId <= 0 || targetAuthorId == 0) {
            throw new BusinessRuleException("QA-1024", "举报对象不合法");
        }
        String title = Guard.requireText(questionTitle, 1, 150, "QA-1024", "问题标题");
        return new Report(null, targetType, targetId, questionId, title, reporterId, targetAuthorId,
                reason, normalizedDetail(detail), ReportStatus.PENDING, null, null, null,
                Objects.requireNonNull(now), 0);
    }

    public static Report reconstitute(Long id, ReportTargetType targetType, long targetId, long questionId,
                                      String questionTitle, long reporterId, long targetAuthorId,
                                      ReportReason reason, String detail, ReportStatus status, Long handledBy,
                                      Instant handledAt, String resolution, Instant createdAt, long version) {
        return new Report(id, targetType, targetId, questionId, questionTitle, reporterId, targetAuthorId,
                reason, detail, status, handledBy, handledAt, resolution, createdAt, version);
    }

    /**
     * 管理员处理一条待处理举报。
     *
     * @param resolve true=RESOLVED，false=DISMISSED
     * @param note    处理备注，可为空
     */
    public void handle(Actor actor, boolean resolve, String note, Instant now) {
        if (!actor.isAdmin()) {
            throw new ForbiddenException("QA-3008", "只有管理员可以处理举报");
        }
        if (status != ReportStatus.PENDING) {
            throw new ConflictException("QA-2005", "该举报已处理");
        }
        this.status = resolve ? ReportStatus.RESOLVED : ReportStatus.DISMISSED;
        this.handledBy = actor.userId();
        this.handledAt = Objects.requireNonNull(now);
        this.resolution = normalizedDetail(note);
    }

    private static String normalizedDetail(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.strip();
        int length = trimmed.codePointCount(0, trimmed.length());
        if (length > MAX_TEXT) {
            throw new BusinessRuleException("QA-1023", "举报说明不能超过 " + MAX_TEXT + " 字");
        }
        return trimmed;
    }

    public void assignId(long id) {
        if (this.id != null) {
            throw new IllegalStateException("ID 已分配");
        }
        this.id = id;
    }

    public Long id() { return id; }
    public ReportTargetType targetType() { return targetType; }
    public long targetId() { return targetId; }
    public long questionId() { return questionId; }
    public String questionTitle() { return questionTitle; }
    public long reporterId() { return reporterId; }
    public long targetAuthorId() { return targetAuthorId; }
    public ReportReason reason() { return reason; }
    public String detail() { return detail; }
    public ReportStatus status() { return status; }
    public Long handledBy() { return handledBy; }
    public Instant handledAt() { return handledAt; }
    public String resolution() { return resolution; }
    public Instant createdAt() { return createdAt; }
    public long version() { return version; }
}
