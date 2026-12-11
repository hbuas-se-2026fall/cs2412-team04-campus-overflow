package com.campusoverflow.qa.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * 举报的 AI 审核建议。
 *
 * <p>这是只读建议，不参与 {@link ReportStatus} 状态机：建议生成失败或为空时，
 * 举报仍按原流程由管理员处理。管理员可以记录采纳/推翻反馈，供后续评估模型质量。</p>
 */
public record AiAdvice(AiAdviceStatus status, ReportReason suggestedReason, AiRiskLevel riskLevel,
                       Double confidence, String summary, String evidence, String model, String promptVersion,
                       Instant generatedAt, AiAdviceFeedback feedback, Long feedbackBy, Instant feedbackAt,
                       String feedbackNote) {

    public static AiAdvice pending() {
        return new AiAdvice(AiAdviceStatus.PENDING, null, null, null, null, null, null, null, null,
                AiAdviceFeedback.NONE, null, null, null);
    }

    public static AiAdvice ready(ReportReason suggestedReason, AiRiskLevel riskLevel, double confidence,
                                 String summary, String evidence, String model, String promptVersion, Instant now) {
        return new AiAdvice(AiAdviceStatus.READY, suggestedReason, riskLevel, confidence, summary, evidence,
                model, promptVersion, Objects.requireNonNull(now), AiAdviceFeedback.NONE, null, null, null);
    }

    public static AiAdvice failed(String model, String promptVersion, Instant now) {
        return new AiAdvice(AiAdviceStatus.FAILED, null, null, null, null, null, model, promptVersion,
                Objects.requireNonNull(now), AiAdviceFeedback.NONE, null, null, null);
    }

    public AiAdvice withFeedback(AiAdviceFeedback feedback, long feedbackBy, String note, Instant now) {
        return new AiAdvice(status, suggestedReason, riskLevel, confidence, summary, evidence, model,
                promptVersion, generatedAt, feedback, feedbackBy, Objects.requireNonNull(now), note);
    }
}
