package com.campusoverflow.reputation.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.campusoverflow.identity.api.event.UserRegisteredEvent;
import com.campusoverflow.qa.api.event.AnswerAcceptedEvent;
import com.campusoverflow.qa.api.event.AnswerEndorsedEvent;
import com.campusoverflow.qa.api.event.AnswerSubmittedEvent;
import com.campusoverflow.qa.api.event.VoteCastEvent;
import com.campusoverflow.reputation.domain.ReputationReason;
import com.campusoverflow.shared.security.Role;
import com.campusoverflow.shared.security.SystemAccounts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Q-AI 声誉防刷护栏：AI 助教账号（{@link SystemAccounts#AI_ASSISTANT_ID}）不得获得
 * 声誉 / 徽章 / 悬赏，也不得进入任何榜单。
 */
class AiAccountReputationGuardTest {

    private final ReputationTestFixtures fx = new ReputationTestFixtures();
    private final long ai = SystemAccounts.AI_ASSISTANT_ID;

    @Test
    @DisplayName("AI 注册事件：不开声誉账户、不发初始积分")
    void aiRegistrationDoesNotOpenAccount() {
        fx.handlers.on(new UserRegisteredEvent("evt-ai-reg", fx.clock.instant(), ai, "AI助教", Role.AI));

        assertThat(fx.accounts.findByUserId(ai)).isEmpty();
    }

    @Test
    @DisplayName("AI 回答被采纳事件：不加声誉、不发徽章")
    void aiAcceptedAnswerGrantsNothing() {
        fx.seedAccount(ai, 0, 0, 0);
        fx.handlers.on(new AnswerAcceptedEvent("evt-ai-acc", fx.clock.instant(),
                80, 10, ai, 1, 1, "红黑树插入后为什么必须旋转？"));

        assertThat(fx.ledger.countByUserAndReason(ai, ReputationReason.ANSWER_ACCEPTED)).isZero();
        assertThat(fx.badges.findByUser(ai)).isEmpty();
    }

    @Test
    @DisplayName("AI 回答提交/认证事件：不发徽章")
    void aiAnswerEventsGrantNoBadge() {
        fx.handlers.on(new AnswerSubmittedEvent("evt-ai-sub", fx.clock.instant(),
                80, 10, ai, 1, "红黑树插入后为什么必须旋转？"));
        fx.handlers.on(new AnswerEndorsedEvent("evt-ai-end", fx.clock.instant(),
                80, 10, ai, 9, "红黑树插入后为什么必须旋转？"));

        assertThat(fx.badges.findByUser(ai)).isEmpty();
    }

    @Test
    @DisplayName("AI 内容被投票事件：不加声誉")
    void aiVoteGrantsNoReputation() {
        fx.seedAccount(ai, 0, 0, 0);
        fx.handlers.on(new VoteCastEvent("evt-ai-vote", fx.clock.instant(),
                "ANSWER", 80, ai, 1, 10, 0, 1));

        assertThat(fx.ledger.countByUserAndReason(ai, ReputationReason.ANSWER_VOTE)).isZero();
    }
}
