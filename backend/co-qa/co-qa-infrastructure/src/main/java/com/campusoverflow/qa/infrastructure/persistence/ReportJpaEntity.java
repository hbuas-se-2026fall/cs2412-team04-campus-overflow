package com.campusoverflow.qa.infrastructure.persistence;

import com.campusoverflow.qa.domain.AiAdviceFeedback;
import com.campusoverflow.qa.domain.AiAdviceStatus;
import com.campusoverflow.qa.domain.AiRiskLevel;
import com.campusoverflow.qa.domain.AppealStatus;
import com.campusoverflow.qa.domain.GuidanceStatus;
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

    @Column(name = "content_hash", nullable = false, length = 64)
    private String contentHash;

    @Column(name = "content_excerpt", nullable = false, length = 1000)
    private String contentExcerpt;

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

    @Enumerated(EnumType.STRING)
    @Column(name = "ai_advice_status", nullable = false, length = 16)
    private AiAdviceStatus aiAdviceStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "ai_suggested_reason", length = 32)
    private ReportReason aiSuggestedReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "ai_risk_level", length = 16)
    private AiRiskLevel aiRiskLevel;

    @Column(name = "ai_confidence")
    private Double aiConfidence;

    @Column(name = "ai_summary", length = 500)
    private String aiSummary;

    @Column(name = "ai_evidence", length = 1000)
    private String aiEvidence;

    @Column(name = "ai_model", length = 100)
    private String aiModel;

    @Column(name = "ai_prompt_version", length = 50)
    private String aiPromptVersion;

    @Column(name = "ai_generated_at")
    private Instant aiGeneratedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "ai_feedback", nullable = false, length = 16)
    private AiAdviceFeedback aiFeedback;

    @Column(name = "ai_feedback_by")
    private Long aiFeedbackBy;

    @Column(name = "ai_feedback_at")
    private Instant aiFeedbackAt;

    @Column(name = "ai_feedback_note", length = 500)
    private String aiFeedbackNote;

    @Enumerated(EnumType.STRING)
    @Column(name = "guidance_status", nullable = false, length = 16)
    private GuidanceStatus guidanceStatus;

    @Column(name = "guidance_text", length = 1000)
    private String guidanceText;

    @Column(name = "guidance_source", length = 100)
    private String guidanceSource;

    @Column(name = "guidance_model", length = 100)
    private String guidanceModel;

    @Column(name = "guidance_prompt_version", length = 50)
    private String guidancePromptVersion;

    @Column(name = "guidance_generated_at")
    private Instant guidanceGeneratedAt;

    @Column(name = "guidance_approved_by")
    private Long guidanceApprovedBy;

    @Column(name = "guidance_approved_at")
    private Instant guidanceApprovedAt;

    @Column(name = "guidance_sent_at")
    private Instant guidanceSentAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "appeal_status", nullable = false, length = 16)
    private AppealStatus appealStatus;

    @Column(name = "appeal_reason", length = 1000)
    private String appealReason;

    @Column(name = "appeal_requested_at")
    private Instant appealRequestedAt;

    @Column(name = "appeal_decided_by")
    private Long appealDecidedBy;

    @Column(name = "appeal_decided_at")
    private Instant appealDecidedAt;

    @Column(name = "appeal_decision_note", length = 500)
    private String appealDecisionNote;

    @Version
    private long version;

    protected ReportJpaEntity() {
    }

    public ReportJpaEntity(ReportTargetType targetType, long targetId, long questionId, String questionTitle,
                           long reporterId, long targetAuthorId, ReportReason reason, String detail,
                           String contentHash, String contentExcerpt, ReportStatus status, Instant createdAt) {
        this.targetType = targetType;
        this.targetId = targetId;
        this.questionId = questionId;
        this.questionTitle = questionTitle;
        this.reporterId = reporterId;
        this.targetAuthorId = targetAuthorId;
        this.reason = reason;
        this.detail = detail;
        this.contentHash = contentHash;
        this.contentExcerpt = contentExcerpt;
        this.status = status;
        this.createdAt = createdAt;
        this.aiAdviceStatus = AiAdviceStatus.PENDING;
        this.aiFeedback = AiAdviceFeedback.NONE;
        this.guidanceStatus = GuidanceStatus.NONE;
        this.appealStatus = AppealStatus.NONE;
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
    public String getContentHash() { return contentHash; }
    public String getContentExcerpt() { return contentExcerpt; }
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

    public AiAdviceStatus getAiAdviceStatus() { return aiAdviceStatus; }
    public void setAiAdviceStatus(AiAdviceStatus aiAdviceStatus) { this.aiAdviceStatus = aiAdviceStatus; }
    public ReportReason getAiSuggestedReason() { return aiSuggestedReason; }
    public void setAiSuggestedReason(ReportReason aiSuggestedReason) { this.aiSuggestedReason = aiSuggestedReason; }
    public AiRiskLevel getAiRiskLevel() { return aiRiskLevel; }
    public void setAiRiskLevel(AiRiskLevel aiRiskLevel) { this.aiRiskLevel = aiRiskLevel; }
    public Double getAiConfidence() { return aiConfidence; }
    public void setAiConfidence(Double aiConfidence) { this.aiConfidence = aiConfidence; }
    public String getAiSummary() { return aiSummary; }
    public void setAiSummary(String aiSummary) { this.aiSummary = aiSummary; }
    public String getAiEvidence() { return aiEvidence; }
    public void setAiEvidence(String aiEvidence) { this.aiEvidence = aiEvidence; }
    public String getAiModel() { return aiModel; }
    public void setAiModel(String aiModel) { this.aiModel = aiModel; }
    public String getAiPromptVersion() { return aiPromptVersion; }
    public void setAiPromptVersion(String aiPromptVersion) { this.aiPromptVersion = aiPromptVersion; }
    public Instant getAiGeneratedAt() { return aiGeneratedAt; }
    public void setAiGeneratedAt(Instant aiGeneratedAt) { this.aiGeneratedAt = aiGeneratedAt; }
    public AiAdviceFeedback getAiFeedback() { return aiFeedback; }
    public void setAiFeedback(AiAdviceFeedback aiFeedback) { this.aiFeedback = aiFeedback; }
    public Long getAiFeedbackBy() { return aiFeedbackBy; }
    public void setAiFeedbackBy(Long aiFeedbackBy) { this.aiFeedbackBy = aiFeedbackBy; }
    public Instant getAiFeedbackAt() { return aiFeedbackAt; }
    public void setAiFeedbackAt(Instant aiFeedbackAt) { this.aiFeedbackAt = aiFeedbackAt; }
    public String getAiFeedbackNote() { return aiFeedbackNote; }
    public void setAiFeedbackNote(String aiFeedbackNote) { this.aiFeedbackNote = aiFeedbackNote; }

    public GuidanceStatus getGuidanceStatus() { return guidanceStatus; }
    public void setGuidanceStatus(GuidanceStatus guidanceStatus) { this.guidanceStatus = guidanceStatus; }
    public String getGuidanceText() { return guidanceText; }
    public void setGuidanceText(String guidanceText) { this.guidanceText = guidanceText; }
    public String getGuidanceSource() { return guidanceSource; }
    public void setGuidanceSource(String guidanceSource) { this.guidanceSource = guidanceSource; }
    public String getGuidanceModel() { return guidanceModel; }
    public void setGuidanceModel(String guidanceModel) { this.guidanceModel = guidanceModel; }
    public String getGuidancePromptVersion() { return guidancePromptVersion; }
    public void setGuidancePromptVersion(String guidancePromptVersion) {
        this.guidancePromptVersion = guidancePromptVersion;
    }
    public Instant getGuidanceGeneratedAt() { return guidanceGeneratedAt; }
    public void setGuidanceGeneratedAt(Instant guidanceGeneratedAt) { this.guidanceGeneratedAt = guidanceGeneratedAt; }
    public Long getGuidanceApprovedBy() { return guidanceApprovedBy; }
    public void setGuidanceApprovedBy(Long guidanceApprovedBy) { this.guidanceApprovedBy = guidanceApprovedBy; }
    public Instant getGuidanceApprovedAt() { return guidanceApprovedAt; }
    public void setGuidanceApprovedAt(Instant guidanceApprovedAt) { this.guidanceApprovedAt = guidanceApprovedAt; }
    public Instant getGuidanceSentAt() { return guidanceSentAt; }
    public void setGuidanceSentAt(Instant guidanceSentAt) { this.guidanceSentAt = guidanceSentAt; }

    public AppealStatus getAppealStatus() { return appealStatus; }
    public void setAppealStatus(AppealStatus appealStatus) { this.appealStatus = appealStatus; }
    public String getAppealReason() { return appealReason; }
    public void setAppealReason(String appealReason) { this.appealReason = appealReason; }
    public Instant getAppealRequestedAt() { return appealRequestedAt; }
    public void setAppealRequestedAt(Instant appealRequestedAt) { this.appealRequestedAt = appealRequestedAt; }
    public Long getAppealDecidedBy() { return appealDecidedBy; }
    public void setAppealDecidedBy(Long appealDecidedBy) { this.appealDecidedBy = appealDecidedBy; }
    public Instant getAppealDecidedAt() { return appealDecidedAt; }
    public void setAppealDecidedAt(Instant appealDecidedAt) { this.appealDecidedAt = appealDecidedAt; }
    public String getAppealDecisionNote() { return appealDecisionNote; }
    public void setAppealDecisionNote(String appealDecisionNote) { this.appealDecisionNote = appealDecisionNote; }
}
