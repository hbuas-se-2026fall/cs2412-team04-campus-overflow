package com.campusoverflow.bootstrap.ai;

import com.campusoverflow.qa.api.event.ReportCreatedEvent;
import com.campusoverflow.qa.application.command.AiAdviceCommand;
import com.campusoverflow.qa.domain.AiRiskLevel;
import com.campusoverflow.qa.domain.ReportReason;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * 第三批 3A 的本地规则建议实现：不依赖大模型和 API Key，先打通审核台展示与异步链路。
 * 后续 3B 可以在同一端口上换成真实大模型实现，不需要改举报上下文。
 */
@Component
public class RuleBasedReportAdviceGenerator implements ReportAdviceGenerator {

    private static final String MODEL = "RULE_V1";
    private static final String PROMPT_VERSION = "moderation-rule-v1";

    @Override
    public Optional<AiAdviceCommand> generate(ReportCreatedEvent event) {
        if (event == null) {
            return Optional.empty();
        }
        ReportReason suggested = suggestReason(event);
        AiRiskLevel risk = riskOf(suggested);
        double confidence = switch (risk) {
            case HIGH -> 0.60;
            case MEDIUM -> 0.45;
            case LOW -> 0.35;
        };
        String summary = "本地规则建议：" + reasonLabel(suggested)
                + "，请管理员结合举报说明和内容快照人工核实。";
        StringBuilder evidence = new StringBuilder();
        if (event.detail() != null && !event.detail().isBlank()) {
            evidence.append("举报说明：").append(event.detail()).append('\n');
        }
        evidence.append("内容快照：").append(event.contentExcerpt());
        return Optional.of(new AiAdviceCommand(suggested, risk, confidence, summary,
                limit(evidence.toString(), 1000), MODEL, PROMPT_VERSION));
    }

    static ReportReason suggestReason(ReportCreatedEvent event) {
        String text = ((event.detail() == null ? "" : event.detail()) + "\n" + event.contentExcerpt())
                .toLowerCase(Locale.ROOT);
        if (text.contains("广告") || text.contains("链接") || text.contains("http")) {
            return ReportReason.SPAM;
        }
        if (text.contains("骂") || text.contains("攻击") || text.contains("侮辱")) {
            return ReportReason.ABUSE;
        }
        if (text.contains("离题") || text.contains("无关")) {
            return ReportReason.OFF_TOPIC;
        }
        try {
            return event.reason() == null ? ReportReason.OTHER : ReportReason.valueOf(event.reason());
        } catch (IllegalArgumentException e) {
            return ReportReason.OTHER;
        }
    }

    static AiRiskLevel riskOf(ReportReason reason) {
        return switch (reason) {
            case SPAM, ABUSE -> AiRiskLevel.HIGH;
            case OFF_TOPIC -> AiRiskLevel.MEDIUM;
            case OTHER -> AiRiskLevel.LOW;
        };
    }

    static String reasonLabel(ReportReason reason) {
        return switch (reason) {
            case SPAM -> "疑似垃圾广告";
            case ABUSE -> "疑似辱骂攻击";
            case OFF_TOPIC -> "疑似离题内容";
            case OTHER -> "其他可疑内容";
        };
    }

    private static String limit(String text, int max) {
        if (text == null || text.length() <= max) {
            return text;
        }
        return text.substring(0, max - 1) + "…";
    }
}
