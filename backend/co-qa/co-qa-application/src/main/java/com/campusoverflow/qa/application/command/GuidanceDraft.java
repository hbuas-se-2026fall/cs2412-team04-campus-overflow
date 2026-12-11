package com.campusoverflow.qa.application.command;

/** 整改建议生成结果；source 用于区分 AI、人工或模板。 */
public record GuidanceDraft(String text, String source, String model, String promptVersion) {
}
