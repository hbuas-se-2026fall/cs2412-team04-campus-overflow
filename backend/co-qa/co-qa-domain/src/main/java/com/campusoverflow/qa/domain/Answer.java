package com.campusoverflow.qa.domain;

import com.campusoverflow.shared.domain.BusinessRuleException;
import com.campusoverflow.shared.domain.ConflictException;
import com.campusoverflow.shared.domain.ForbiddenException;
import com.campusoverflow.shared.security.Actor;
import java.time.Instant;
import java.util.Objects;

/**
 * 回答聚合根。独立于 Question 聚合以降低并发冲突，通过 questionId 引用问题。
 * “是否被采纳”由 Question.acceptedAnswerId 决定（单一事实来源），这里不重复存储。
 */
public class Answer {

    private Long id;
    private final long questionId;
    private final long authorId;
    private MarkdownBody body;
    private final int score;
    private Long endorsedBy;
    private final Instant createdAt;
    private Instant updatedAt;
    private Instant deletedAt;
    private final long version;
    private final boolean aiGenerated;

    private Answer(Long id, long questionId, long authorId, MarkdownBody body, int score, Long endorsedBy,
                   Instant createdAt, Instant updatedAt, Instant deletedAt, long version, boolean aiGenerated) {
        this.id = id;
        this.questionId = questionId;
        this.authorId = authorId;
        this.body = Objects.requireNonNull(body);
        this.score = score;
        this.endorsedBy = endorsedBy;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.deletedAt = deletedAt;
        this.version = version;
        this.aiGenerated = aiGenerated;
    }

    public static Answer submit(Question question, long authorId, MarkdownBody body, Instant now) {
        return submit(question, authorId, body, now, false);
    }

    /** AI 助教系统回答：由服务层用系统账号 ID 调用，持久化为 ai_generated=true。 */
    public static Answer submitAi(Question question, long authorId, MarkdownBody body, Instant now) {
        return submit(question, authorId, body, now, true);
    }

    private static Answer submit(Question question, long authorId, MarkdownBody body, Instant now,
                                  boolean aiGenerated) {
        Objects.requireNonNull(question, "question");
        Objects.requireNonNull(body, "body");
        Objects.requireNonNull(now, "now");
        question.ensureOpenForAnswers();
        if (question.id() == null) {
            throw new IllegalStateException("问题尚未持久化");
        }
        return new Answer(null, question.id(), authorId, body, 0, null, now, now, null, 0, aiGenerated);
    }

    public static Answer reconstitute(Long id, long questionId, long authorId, MarkdownBody body, int score,
                                      Long endorsedBy, Instant createdAt, Instant updatedAt, Instant deletedAt,
                                      long version) {
        return reconstitute(id, questionId, authorId, body, score, endorsedBy, createdAt, updatedAt, deletedAt,
                version, false);
    }

    public static Answer reconstitute(Long id, long questionId, long authorId, MarkdownBody body, int score,
                                      Long endorsedBy, Instant createdAt, Instant updatedAt, Instant deletedAt,
                                      long version, boolean aiGenerated) {
        return new Answer(id, questionId, authorId, body, score, endorsedBy, createdAt, updatedAt, deletedAt,
                version, aiGenerated);
    }

    public void edit(Actor actor, boolean actorManagesCourse, MarkdownBody newBody, Instant now) {
        ensureNotDeleted();
        if (actor.userId() != authorId && !actorManagesCourse) {
            throw new ForbiddenException("QA-3002", "只有作者或课程管理者可以编辑回答");
        }
        this.body = Objects.requireNonNull(newBody, "newBody");
        this.updatedAt = Objects.requireNonNull(now, "now");
    }

    /** 投票前置校验：已删除和 AI 助教回答都不参与投票（与前端禁用按钮保持一致）。 */
    public void ensureVotable() {
        ensureNotDeleted();
        if (aiGenerated) {
            throw new BusinessRuleException("QA-1022", "AI 助教回答不参与投票");
        }
    }

    /** 教师认证：课程教师/助教为优质回答打上“教师认证”标记。AI 助教回答不参与认证。 */
    public void endorse(Actor actor, boolean actorManagesCourse) {
        ensureNotDeleted();
        if (aiGenerated) {
            throw new BusinessRuleException("QA-1022", "AI 助教回答不能教师认证");
        }
        if (!actorManagesCourse) {
            throw new ForbiddenException("QA-3004", "只有课程教师或助教可以认证回答");
        }
        // 防自认证刷徽章：课程管理者不能认证自己写的回答。
        if (actor.userId() == authorId) {
            throw new BusinessRuleException("QA-1021", "不能认证自己的回答");
        }
        if (endorsedBy != null) {
            throw new ConflictException("QA-2003", "回答已经认证过");
        }
        this.endorsedBy = actor.userId();
    }

    /** 被采纳的回答不能由回答者本人删除（避免“先骗采纳再删除”），课程管理者可删除。 */
    public void softDelete(Actor actor, boolean actorManagesCourse, boolean accepted, Instant now) {
        ensureNotDeleted();
        if (!actorManagesCourse && actor.userId() != authorId) {
            throw new ForbiddenException("QA-3003", "只有作者或课程管理者可以删除回答");
        }
        if (!actorManagesCourse && accepted) {
            throw new BusinessRuleException("QA-1012", "被采纳的回答不能由作者删除");
        }
        this.deletedAt = Objects.requireNonNull(now, "now");
        this.updatedAt = this.deletedAt;
    }

    private void ensureNotDeleted() {
        if (deletedAt != null) {
            throw new BusinessRuleException("QA-1020", "回答已删除");
        }
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public void assignId(long id) {
        if (this.id != null) {
            throw new IllegalStateException("ID 已分配");
        }
        this.id = id;
    }

    public Long id() { return id; }
    public long questionId() { return questionId; }
    public long authorId() { return authorId; }
    public MarkdownBody body() { return body; }
    public int score() { return score; }
    public Long endorsedBy() { return endorsedBy; }
    public Instant createdAt() { return createdAt; }
    public Instant updatedAt() { return updatedAt; }
    public Instant deletedAt() { return deletedAt; }
    public long version() { return version; }
    public boolean aiGenerated() { return aiGenerated; }

    /** AI 助教回答不能被采纳；提问者自答（普通用户）仍允许，声誉 +0。 */
    public boolean cannotBeAccepted() {
        return aiGenerated;
    }
}
