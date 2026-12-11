package com.campusoverflow.qa.application.command;

import com.campusoverflow.qa.domain.Report;

/** 整改建议生成端口；实现可以是大模型，也可以是本地模板。 */
public interface ReportGuidanceGenerator {

    GuidanceDraft generate(Report report);
}
