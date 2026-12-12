package com.campusoverflow.qa.domain;

/** 被举报人申诉状态；UPHELD 维持原结论，OVERTURNED 推翻原结论。 */
public enum AppealStatus {
    NONE,
    PENDING,
    UPHELD,
    OVERTURNED
}
