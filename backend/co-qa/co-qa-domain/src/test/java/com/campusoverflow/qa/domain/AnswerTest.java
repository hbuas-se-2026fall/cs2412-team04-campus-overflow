package com.campusoverflow.qa.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.campusoverflow.shared.domain.BusinessRuleException;
import com.campusoverflow.shared.domain.ConflictException;
import com.campusoverflow.shared.domain.ForbiddenException;
import com.campusoverflow.shared.security.Actor;
import com.campusoverflow.shared.security.Role;
import org.junit.jupiter.api.Test;

class AnswerTest {

    private final Actor answerer = new Actor(3, "回答者", Role.STUDENT);
    private final Actor teacher = new Actor(9, "王老师", Role.TEACHER);

    @Test
    void onlyCourseManagerCanEndorseAndOnlyOnce() {
        Question q = QuestionTest.persistedQuestion();
        Answer a = QuestionTest.persistedAnswer(q, answerer.userId(), 50);
        assertThatThrownBy(() -> a.endorse(answerer, false)).isInstanceOf(ForbiddenException.class);
        a.endorse(teacher, true);
        assertThat(a.endorsedBy()).isEqualTo(9L);
        assertThatThrownBy(() -> a.endorse(teacher, true)).isInstanceOf(ConflictException.class);
    }

    @Test
    void courseManagerCannotEndorseOwnAnswer() {
        Question q = QuestionTest.persistedQuestion();
        Answer own = QuestionTest.persistedAnswer(q, teacher.userId(), 50);

        assertThatThrownBy(() -> own.endorse(teacher, true))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("自己");
    }

    @Test
    void aiGeneratedAnswerCannotBeEndorsed() {
        Question q = QuestionTest.persistedQuestion();
        Answer ai = Answer.submitAi(q, -100L, MarkdownBody.ofAnswer("AI 助教的自动解答内容足够长。"), QuestionTest.NOW);
        assertThat(ai.aiGenerated()).isTrue();
        assertThatThrownBy(() -> ai.endorse(teacher, true))
                .isInstanceOf(BusinessRuleException.class)
                .satisfies(e -> assertThat(((BusinessRuleException) e).code()).isEqualTo("QA-1022"));
    }

    @Test
    void aiGeneratedAnswerCannotBeVoted() {
        Question q = QuestionTest.persistedQuestion();
        Answer ai = Answer.submitAi(q, -100L, MarkdownBody.ofAnswer("AI 助教的自动解答内容足够长。"), QuestionTest.NOW);

        assertThatThrownBy(ai::ensureVotable)
                .isInstanceOf(BusinessRuleException.class)
                .satisfies(e -> assertThat(((BusinessRuleException) e).code()).isEqualTo("QA-1022"));
    }

    @Test
    void acceptedAnswerCannotBeDeletedByItsAuthor() {
        Question q = QuestionTest.persistedQuestion();
        Answer a = QuestionTest.persistedAnswer(q, answerer.userId(), 50);
        assertThatThrownBy(() -> a.softDelete(answerer, false, true, QuestionTest.NOW))
                .isInstanceOf(BusinessRuleException.class);
        a.softDelete(teacher, true, true, QuestionTest.NOW);
        assertThat(a.isDeleted()).isTrue();
    }

    @Test
    void strangersCannotEditOrDelete() {
        Question q = QuestionTest.persistedQuestion();
        Answer a = QuestionTest.persistedAnswer(q, answerer.userId(), 50);
        Actor stranger = new Actor(77, "路人", Role.STUDENT);
        assertThatThrownBy(() -> a.edit(stranger, false, MarkdownBody.ofAnswer("这是被路人篡改后的回答内容"), QuestionTest.NOW))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> a.softDelete(stranger, false, false, QuestionTest.NOW))
                .isInstanceOf(ForbiddenException.class);
    }
}
