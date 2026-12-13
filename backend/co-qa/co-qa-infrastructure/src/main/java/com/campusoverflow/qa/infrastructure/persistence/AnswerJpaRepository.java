package com.campusoverflow.qa.infrastructure.persistence;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AnswerJpaRepository extends JpaRepository<AnswerJpaEntity, Long> {

    @Query("select a.questionId from AnswerJpaEntity a where a.id = :id")
    Optional<Long> findQuestionIdById(@Param("id") long id);

    @Modifying
    @Query("update AnswerJpaEntity a set a.score = a.score + :delta where a.id = :id")
    int adjustScore(@Param("id") long id, @Param("delta") int delta);

    @Query("select count(a) > 0 from AnswerJpaEntity a where a.questionId = :qid and a.aiGenerated = true")
    boolean existsAiAnswerByQuestion(@Param("qid") long questionId);

    @Query("select a.id from AnswerJpaEntity a "
            + "where a.questionId = :qid and a.aiGenerated = true and a.deletedAt is null")
    Optional<Long> findAiAnswerIdByQuestion(@Param("qid") long questionId);
}
