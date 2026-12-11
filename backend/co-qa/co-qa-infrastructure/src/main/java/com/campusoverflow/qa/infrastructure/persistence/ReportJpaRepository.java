package com.campusoverflow.qa.infrastructure.persistence;

import com.campusoverflow.qa.domain.ReportStatus;
import com.campusoverflow.qa.domain.ReportTargetType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReportJpaRepository extends JpaRepository<ReportJpaEntity, Long> {

    boolean existsByReporterIdAndTargetTypeAndTargetIdAndStatus(
            long reporterId, ReportTargetType targetType, long targetId, ReportStatus status);

    Page<ReportJpaEntity> findByStatus(ReportStatus status, Pageable pageable);
}
