package com.campusoverflow.qa.infrastructure.persistence;

import com.campusoverflow.qa.domain.ReportStatus;
import com.campusoverflow.qa.domain.ReportTargetType;
import java.time.Instant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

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
}
