package com.campusoverflow.qa.domain;

/** 整改建议状态；SENT 之后不再允许修改，INTERNAL 表示 AI 回答维护单、不发给普通用户。 */
public enum GuidanceStatus {
    NONE,
    DRAFT,
    APPROVED,
    SENT,
    INTERNAL
}
