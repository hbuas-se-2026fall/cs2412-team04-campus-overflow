package com.campusoverflow.qa.infrastructure.persistence;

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
                    report.reason(), report.detail(), report.status(), report.createdAt());
            ReportJpaEntity saved = jpa.save(entity);
            report.assignId(saved.getId());
            return report;
        }
        ReportJpaEntity entity = jpa.findById(report.id()).orElseThrow();
        entity.setStatus(report.status());
        entity.setHandledBy(report.handledBy());
        entity.setHandledAt(report.handledAt());
        entity.setResolution(report.resolution());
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
        return Report.reconstitute(e.getId(), e.getTargetType(), e.getTargetId(), e.getQuestionId(),
                e.getQuestionTitle(), e.getReporterId(), e.getTargetAuthorId(), e.getReason(), e.getDetail(),
                e.getStatus(), e.getHandledBy(), e.getHandledAt(), e.getResolution(), e.getCreatedAt(),
                e.getVersion());
    }
}
