package com.campusoverflow.qa.application.query;

import java.time.Instant;

public record AnswerRow(long id, long authorId, String body, int score, Long endorsedBy, Instant createdAt,
                        Instant updatedAt, boolean aiGenerated) {
    /** 兼容未标记 AI 的历史调用（默认非 AI 回答）。 */
    public AnswerRow(long id, long authorId, String body, int score, Long endorsedBy, Instant createdAt,
                     Instant updatedAt) {
        this(id, authorId, body, score, endorsedBy, createdAt, updatedAt, false);
    }
}
