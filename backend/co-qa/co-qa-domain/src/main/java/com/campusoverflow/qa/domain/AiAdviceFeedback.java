package com.campusoverflow.qa.domain;

/** 管理员对 AI 建议的反馈；只用于统计建议质量，不改变举报处理结果。 */
public enum AiAdviceFeedback {
    NONE,
    ACCEPTED,
    OVERRIDDEN
}
