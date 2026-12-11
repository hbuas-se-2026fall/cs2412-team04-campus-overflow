package com.campusoverflow.qa.application.command;

import com.campusoverflow.qa.domain.AiRiskLevel;
import com.campusoverflow.qa.domain.ReportReason;

/** AI 建议生成器输出给举报上下文的只读建议；不包含任何处理动作。 */
public record AiAdviceCommand(ReportReason suggestedReason, AiRiskLevel riskLevel, double confidence,
                              String summary, String evidence, String model, String promptVersion) {
}
