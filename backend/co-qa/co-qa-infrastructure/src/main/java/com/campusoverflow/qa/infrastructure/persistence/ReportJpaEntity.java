package com.campusoverflow.qa.infrastructure.persistence;

import com.campusoverflow.qa.domain.ReportReason;
import com.campusoverflow.qa.domain.ReportStatus;
import com.campusoverflow.qa.domain.ReportTargetType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;

@Entity
@Table(name = "qa_report")
public class ReportJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", nullable = false)
    private ReportTargetType targetType;

    @Column(name = "target_id", nullable = false)
    private long targetId;

    @Column(name = "question_id", nullable = false)
    private long questionId;

    @Column(name = "question_title", nullable = false)
    private String questionTitle;

    @Column(name = "reporter_id", nullable = false)
    private long reporterId;

    @Column(name = "target_author_id", nullable = false)
    private long targetAuthorId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReportReason reason;

    @Column
    private String detail;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReportStatus status;

    @Column(name = "handled_by")
    private Long handledBy;

    @Column(name = "handled_at")
    private Instant handledAt;

    @Column
    private String resolution;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Version
    private long version;

    protected ReportJpaEntity() {
    }

    public ReportJpaEntity(ReportTargetType targetType, long targetId, long questionId, String questionTitle,
                           long reporterId, long targetAuthorId, ReportReason reason, String detail,
                           ReportStatus status, Instant createdAt) {
        this.targetType = targetType;
        this.targetId = targetId;
        this.questionId = questionId;
        this.questionTitle = questionTitle;
        this.reporterId = reporterId;
        this.targetAuthorId = targetAuthorId;
        this.reason = reason;
        this.detail = detail;
        this.status = status;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public ReportTargetType getTargetType() { return targetType; }
    public long getTargetId() { return targetId; }
    public long getQuestionId() { return questionId; }
    public String getQuestionTitle() { return questionTitle; }
    public long getReporterId() { return reporterId; }
    public long getTargetAuthorId() { return targetAuthorId; }
    public ReportReason getReason() { return reason; }
    public String getDetail() { return detail; }
    public ReportStatus getStatus() { return status; }
    public void setStatus(ReportStatus status) { this.status = status; }
    public Long getHandledBy() { return handledBy; }
    public void setHandledBy(Long handledBy) { this.handledBy = handledBy; }
    public Instant getHandledAt() { return handledAt; }
    public void setHandledAt(Instant handledAt) { this.handledAt = handledAt; }
    public String getResolution() { return resolution; }
    public void setResolution(String resolution) { this.resolution = resolution; }
    public Instant getCreatedAt() { return createdAt; }
    public long getVersion() { return version; }
}
