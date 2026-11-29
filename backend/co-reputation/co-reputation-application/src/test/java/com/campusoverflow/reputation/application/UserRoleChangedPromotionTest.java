package com.campusoverflow.reputation.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.campusoverflow.identity.api.event.UserRoleChangedEvent;
import com.campusoverflow.reputation.domain.ReputationAccount;
import com.campusoverflow.shared.security.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 晋升补发（审计 W-67/Q-67，PO 决策 2026-11-29：晋升补发一次/每用户每角色）。
 * 管理员改角色后，被晋升者按目标角色 initialPoints 幂等补发悬赏积分；
 * 降级/平调不动作；反复升降级无法刷分（持久化 marker）。
 */
class UserRoleChangedPromotionTest {

    private final ReputationTestFixtures fx = new ReputationTestFixtures();

    private UserRoleChangedEvent event(String eventId, long userId, Role oldRole, Role newRole) {
        return new UserRoleChangedEvent(eventId, fx.clock.instant(), userId, "用户" + userId, oldRole, newRole);
    }

    @Test
    @DisplayName("学生晋升教师：补发 1000 悬赏积分，账户懒创建")
    void promotionToTeacherGrantsInitialPointsOnce() {
        fx.handlers.on(event("evt-promo-1", 30L, Role.STUDENT, Role.TEACHER));

        ReputationAccount account = fx.accounts.findByUserId(30L).orElseThrow();
        assertThat(account.availablePoints()).isEqualTo(1000);
        assertThat(account.reputation()).isZero();
    }

    @Test
    @DisplayName("同一事件重投：只补发一次")
    void redeliveredEventGrantsOnce() {
        fx.handlers.on(event("evt-promo-2", 31L, Role.STUDENT, Role.TEACHER));
        fx.handlers.on(event("evt-promo-2", 31L, Role.STUDENT, Role.TEACHER));

        assertThat(fx.accounts.findByUserId(31L).orElseThrow().availablePoints()).isEqualTo(1000);
    }

    @Test
    @DisplayName("同用户同角色换 eventId 再发：每用户每角色一次，不叠加")
    void sameRoleSecondPromotionDoesNotStack() {
        fx.handlers.on(event("evt-promo-3a", 32L, Role.STUDENT, Role.TEACHER));
        fx.handlers.on(event("evt-promo-3b", 32L, Role.STUDENT, Role.TEACHER));

        assertThat(fx.accounts.findByUserId(32L).orElseThrow().availablePoints()).isEqualTo(1000);
    }

    @Test
    @DisplayName("降级（TEACHER→STUDENT）与平调：不动作、不扣回已有积分")
    void demotionGrantsNothingAndKeepsExistingPoints() {
        fx.handlers.on(event("evt-promo-4a", 33L, Role.STUDENT, Role.TEACHER));
        int afterPromotion = fx.accounts.findByUserId(33L).orElseThrow().availablePoints();

        fx.handlers.on(event("evt-promo-4b", 33L, Role.TEACHER, Role.STUDENT));

        assertThat(fx.accounts.findByUserId(33L).orElseThrow().availablePoints()).isEqualTo(afterPromotion);
    }

    @Test
    @DisplayName("升降级循环刷分被 marker 拦截：二次晋升不再补发")
    void demotePromoteCycleCannotFarmPoints() {
        fx.handlers.on(event("evt-promo-5a", 34L, Role.STUDENT, Role.TEACHER));
        fx.handlers.on(event("evt-promo-5b", 34L, Role.TEACHER, Role.STUDENT));
        fx.handlers.on(event("evt-promo-5c", 34L, Role.STUDENT, Role.TEACHER));

        assertThat(fx.accounts.findByUserId(34L).orElseThrow().availablePoints()).isEqualTo(1000);
    }

    @Test
    @DisplayName("不同角色各补发一次：TEACHER 后升 TA 再补 TA 份额")
    void differentRolesEachGrantOnce() {
        fx.handlers.on(event("evt-promo-6a", 35L, Role.STUDENT, Role.TEACHER));
        fx.handlers.on(event("evt-promo-6b", 35L, Role.TEACHER, Role.TA));

        assertThat(fx.accounts.findByUserId(35L).orElseThrow().availablePoints()).isEqualTo(2000);
    }

    @Test
    @DisplayName("已有账户的用户（注册事件预建 0 分账户）晋升：在既有余额上叠加")
    void promotionOnRegisteredAccountAddsGrant() {
        fx.handlers.on(new com.campusoverflow.identity.api.event.UserRegisteredEvent(
                "evt-reg-7", fx.clock.instant(), 36L, "小明", Role.STUDENT));
        assertThat(fx.accounts.findByUserId(36L).orElseThrow().availablePoints()).isZero();

        fx.handlers.on(event("evt-promo-7b", 36L, Role.STUDENT, Role.TEACHER));

        assertThat(fx.accounts.findByUserId(36L).orElseThrow().availablePoints()).isEqualTo(1000);
    }
}
