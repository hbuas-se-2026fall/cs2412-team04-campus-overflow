package com.campusoverflow.qa.application.command;

import com.campusoverflow.qa.domain.ReportReason;
import com.campusoverflow.qa.domain.ReportTargetType;

public record CreateReportCommand(ReportTargetType targetType, long targetId, ReportReason reason, String detail) {
}
