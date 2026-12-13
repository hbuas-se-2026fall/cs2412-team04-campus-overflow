package com.campusoverflow.qa.infrastructure.persistence;

import com.campusoverflow.qa.domain.Answer;
import com.campusoverflow.qa.domain.AnswerRepository;
import com.campusoverflow.qa.domain.MarkdownBody;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class AnswerRepositoryAdapter implements AnswerRepository {

    private final AnswerJpaRepository jpa;

    public AnswerRepositoryAdapter(AnswerJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<Answer> findById(long id) {
        return jpa.findById(id).map(e -> Answer.reconstitute(e.getId(), e.getQuestionId(), e.getAuthorId(),
                new MarkdownBody(e.getBody()), e.getScore(), e.getEndorsedBy(), e.getCreatedAt(), e.getUpdatedAt(),
                e.getDeletedAt(), e.getVersion(), e.isAiGenerated()));
    }

    @Override
    public Optional<Long> findQuestionId(long answerId) {
        return jpa.findQuestionIdById(answerId);
    }

    @Override
    public Answer save(Answer a) {
        AnswerJpaEntity e = a.id() == null
                ? new AnswerJpaEntity(a.questionId(), a.authorId(), a.createdAt())
                : jpa.findById(a.id()).orElseThrow();
        e.setBody(a.body().value());
        e.setEndorsedBy(a.endorsedBy());
        e.setUpdatedAt(a.updatedAt());
        e.setDeletedAt(a.deletedAt());
        e.setAiGenerated(a.aiGenerated());
        AnswerJpaEntity saved = jpa.save(e);
        if (a.id() == null) {
            a.assignId(saved.getId());
        }
        return a;
    }

    @Override
    public void adjustScore(long answerId, int delta) {
        jpa.adjustScore(answerId, delta);
    }

    @Override
    public boolean existsAiAnswer(long questionId) {
        return jpa.existsAiAnswerByQuestion(questionId);
    }

    @Override
    public Optional<Long> findAiAnswerId(long questionId) {
        return jpa.findAiAnswerIdByQuestion(questionId);
    }
}
