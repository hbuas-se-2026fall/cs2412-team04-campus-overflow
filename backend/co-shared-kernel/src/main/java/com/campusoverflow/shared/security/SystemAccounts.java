package com.campusoverflow.shared.security;

/**
 * 系统内置账号约定。AI 助教不是真实校园用户，跨上下文以固定 ID 识别，
 * 用于声誉 / 徽章 / 悬赏 / 排行榜的统一屏蔽，避免任何上下文把它当作普通用户统计。
 *
 * <p>该账号由 Identity 的 Flyway 迁移以负 ID 插入（离线创建、不可登录），
 * 不占用自增主键空间；上游事件只携带 userId，因此各上下文用 {@link #isAi(long)} 判断即可，
 * 无需跨上下文查询用户角色（符合 FF-2 发布语言约束）。</p>
 */
public final class SystemAccounts {

    /** AI 助教账号固定 ID：负数，避免与 AUTO_INCREMENT 用户 ID 冲突。 */
    public static final long AI_ASSISTANT_ID = -100L;
    public static final String AI_ASSISTANT_USERNAME = "ai_assistant";
    public static final String AI_ASSISTANT_DISPLAY_NAME = "AI助教";

    private SystemAccounts() {
    }

    /** 该用户是否为系统 AI 助教账号。 */
    public static boolean isAi(long userId) {
        return userId == AI_ASSISTANT_ID;
    }
}
