package com.campusoverflow.qa.application.query;

import com.campusoverflow.qa.domain.AiAdviceFeedback;
import com.campusoverflow.qa.domain.AiAdviceStatus;
import com.campusoverflow.qa.domain.AiRiskLevel;
import com.campusoverflow.qa.domain.ReportReason;
import java.time.Instant;

/** 管理端 AI 建议视图；只作参考，不包含自动处理动作。 */
public record AiAdviceView(AiAdviceStatus status, ReportReason suggestedReason, AiRiskLevel riskLevel,
                           Double confidence, String summary, String evidence, String model,
                           String promptVersion, Instant generatedAt, AiAdviceFeedback feedback,
                           Long feedbackBy, String feedbackByName, Instant feedbackAt, String feedbackNote) {
}
