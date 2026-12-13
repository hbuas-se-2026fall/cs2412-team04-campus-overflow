package com.campusoverflow.qa.infrastructure.persistence;

import com.campusoverflow.qa.domain.AiAdviceStatus;
import com.campusoverflow.qa.domain.ReportStatus;
import com.campusoverflow.qa.domain.ReportTargetType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReportJpaRepository extends JpaRepository<ReportJpaEntity, Long> {

    boolean existsByReporterIdAndTargetTypeAndTargetIdAndStatus(
            long reporterId, ReportTargetType targetType, long targetId, ReportStatus status);

    Page<ReportJpaEntity> findByStatus(ReportStatus status, Pageable pageable);

    long countByTargetTypeAndTargetIdAndStatus(ReportTargetType targetType, long targetId, ReportStatus status);

    long countByTargetTypeAndTargetIdAndCreatedAtAfter(ReportTargetType targetType, long targetId, Instant since);

    @Query("""
            select count(distinct r.reporterId)
            from ReportJpaEntity r
            where r.targetType = :targetType and r.targetId = :targetId and r.createdAt >= :since
            """)
    long countDistinctReportersSince(ReportTargetType targetType, long targetId, Instant since);

    @Query("""
            select r from ReportJpaEntity r
            where r.createdAt >= :since and r.aiAdviceStatus in :statuses
            order by r.id asc
            """)
    List<ReportJpaEntity> findBackfillCandidates(@Param("since") Instant since,
                                                 @Param("statuses") Collection<AiAdviceStatus> statuses,
                                                 Pageable pageable);
}
