package com.campusoverflow.reputation.infrastructure.persistence;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LedgerJpaRepository extends JpaRepository<LedgerJpaEntity, Long> {

    boolean existsByEventIdAndUserIdAndReason(String eventId, long userId, String reason);

    Page<LedgerJpaEntity> findByUserIdOrderByIdDesc(long userId, Pageable pageable);

    long countByUserIdAndReason(long userId, String reason);

    @Query("""
            select coalesce(sum(l.delta), 0) from LedgerJpaEntity l
            where l.userId = :userId and l.delta > 0 and l.reason in :reasons and l.createdAt >= :since
            """)
    Long sumPositiveSince(@Param("userId") long userId, @Param("reasons") Collection<String> reasons,
                          @Param("since") Instant since);

    @Query("select l.userId, sum(l.delta) from LedgerJpaEntity l group by l.userId")
    List<Object[]> sumGroupByUser();

    /** 重建排行榜：按 id 升序取出区间内全部流水，保证重放顺序稳定。 */
    List<LedgerJpaEntity> findByCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByIdAsc(Instant from, Instant to);

    @Query("select l.refId from LedgerJpaEntity l where l.reason = 'BOUNTY_AWARDED' and l.refType = 'BOUNTY'")
    List<Long> findBountyAwardRefIds();
}
