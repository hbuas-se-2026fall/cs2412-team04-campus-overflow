package com.campusoverflow.qa.infrastructure.persistence;

import com.campusoverflow.qa.domain.AiAdvice;
import com.campusoverflow.qa.domain.AiAdviceFeedback;
import com.campusoverflow.qa.domain.AiAdviceStatus;
import com.campusoverflow.qa.domain.Report;
import com.campusoverflow.qa.domain.ReportRepository;
import com.campusoverflow.qa.domain.ReportStatus;
import com.campusoverflow.qa.domain.ReportTargetType;
import com.campusoverflow.shared.page.PageRequest;
import com.campusoverflow.shared.page.PageResult;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

@Repository
public class ReportRepositoryAdapter implements ReportRepository {

    private final ReportJpaRepository jpa;

    public ReportRepositoryAdapter(ReportJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Report save(Report report) {
        if (report.id() == null) {
            ReportJpaEntity entity = new ReportJpaEntity(report.targetType(), report.targetId(),
                    report.questionId(), report.questionTitle(), report.reporterId(), report.targetAuthorId(),
                    report.reason(), report.detail(), report.contentHash(), report.contentExcerpt(),
                    report.status(), report.createdAt());
            ReportJpaEntity saved = jpa.save(entity);
            report.assignId(saved.getId());
            return report;
        }
        ReportJpaEntity entity = jpa.findById(report.id()).orElseThrow();
        entity.setStatus(report.status());
        entity.setHandledBy(report.handledBy());
        entity.setHandledAt(report.handledAt());
        entity.setResolution(report.resolution());
        AiAdvice advice = report.aiAdvice();
        entity.setAiAdviceStatus(advice.status());
        entity.setAiSuggestedReason(advice.suggestedReason());
        entity.setAiRiskLevel(advice.riskLevel());
        entity.setAiConfidence(advice.confidence());
        entity.setAiSummary(advice.summary());
        entity.setAiEvidence(advice.evidence());
        entity.setAiModel(advice.model());
        entity.setAiPromptVersion(advice.promptVersion());
        entity.setAiGeneratedAt(advice.generatedAt());
        entity.setAiFeedback(advice.feedback());
        entity.setAiFeedbackBy(advice.feedbackBy());
        entity.setAiFeedbackAt(advice.feedbackAt());
        entity.setAiFeedbackNote(advice.feedbackNote());
        jpa.save(entity);
        return report;
    }

    @Override
    public Optional<Report> findById(long id) {
        return jpa.findById(id).map(ReportRepositoryAdapter::toDomain);
    }

    @Override
    public boolean existsPending(long reporterId, ReportTargetType targetType, long targetId) {
        return jpa.existsByReporterIdAndTargetTypeAndTargetIdAndStatus(
                reporterId, targetType, targetId, ReportStatus.PENDING);
    }

    @Override
    public long countPendingByTarget(ReportTargetType targetType, long targetId) {
        return jpa.countByTargetTypeAndTargetIdAndStatus(targetType, targetId, ReportStatus.PENDING);
    }

    @Override
    public long countSinceByTarget(ReportTargetType targetType, long targetId, java.time.Instant since) {
        return jpa.countByTargetTypeAndTargetIdAndCreatedAtAfter(targetType, targetId, since);
    }

    @Override
    public long countDistinctReportersSince(ReportTargetType targetType, long targetId, java.time.Instant since) {
        return jpa.countDistinctReportersSince(targetType, targetId, since);
    }

    @Override
    public PageResult<Report> findPage(ReportStatus status, PageRequest page) {
        Pageable pageable = org.springframework.data.domain.PageRequest.of(page.page() - 1, page.size(),
                Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id")));
        Page<ReportJpaEntity> result = status == null
                ? jpa.findAll(pageable)
                : jpa.findByStatus(status, pageable);
        return new PageResult<>(result.getContent().stream().map(ReportRepositoryAdapter::toDomain).toList(),
                result.getTotalElements(), page.page(), page.size());
    }

    private static Report toDomain(ReportJpaEntity e) {
        AiAdviceStatus adviceStatus = e.getAiAdviceStatus() == null ? AiAdviceStatus.SKIPPED : e.getAiAdviceStatus();
        AiAdviceFeedback feedback = e.getAiFeedback() == null ? AiAdviceFeedback.NONE : e.getAiFeedback();
        AiAdvice advice = new AiAdvice(adviceStatus, e.getAiSuggestedReason(), e.getAiRiskLevel(),
                e.getAiConfidence(), e.getAiSummary(), e.getAiEvidence(), e.getAiModel(),
                e.getAiPromptVersion(), e.getAiGeneratedAt(), feedback, e.getAiFeedbackBy(),
                e.getAiFeedbackAt(), e.getAiFeedbackNote());
        return Report.reconstitute(e.getId(), e.getTargetType(), e.getTargetId(), e.getQuestionId(),
                e.getQuestionTitle(), e.getReporterId(), e.getTargetAuthorId(), e.getReason(), e.getDetail(),
                e.getContentHash() == null ? "" : e.getContentHash(),
                e.getContentExcerpt() == null ? "" : e.getContentExcerpt(),
                e.getStatus(), e.getHandledBy(), e.getHandledAt(), e.getResolution(), e.getCreatedAt(),
                e.getVersion(), advice);
    }
}
