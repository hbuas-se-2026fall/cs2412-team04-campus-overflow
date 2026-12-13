package com.campusoverflow.qa.application.query;

import com.campusoverflow.qa.domain.AppealStatus;
import java.time.Instant;

/** 被举报人申诉视图；不包含举报人信息。 */
public record AppealView(AppealStatus status, String reason, Instant requestedAt, Long decidedBy,
                         String decidedByName, Instant decidedAt, String decisionNote) {
}
