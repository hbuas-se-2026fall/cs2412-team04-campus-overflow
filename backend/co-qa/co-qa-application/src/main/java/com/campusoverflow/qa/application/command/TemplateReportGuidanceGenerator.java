package com.campusoverflow.qa.application.command;

import com.campusoverflow.qa.domain.Report;
import org.springframework.stereotype.Component;

/** 无 AI/模型失败时的整改建议模板；管理员仍需编辑确认后发送。 */
@Component
public class TemplateReportGuidanceGenerator implements ReportGuidanceGenerator {

    @Override
    public GuidanceDraft generate(Report report) {
        String text = switch (report.reason()) {
            case SPAM -> "你的内容可能包含广告或推广信息。请删除外部链接、联系方式或推广话术，"
                    + "保留与问题本身相关的说明。";
            case ABUSE -> "你的内容可能包含攻击性表达。请改为针对问题本身的中性讨论，避免针对个人。";
            case OFF_TOPIC -> "你的内容可能与当前问题或课程无关。请补充与问题直接相关的信息，或移到合适的讨论位置。";
            case OTHER -> "管理员认为你的内容可能需要调整。请结合原问题补充依据或修改表述；如有异议可提交申诉。";
        };
        return new GuidanceDraft(text, "TEMPLATE", "RULE_V1", "guidance-template-v1");
    }
}
