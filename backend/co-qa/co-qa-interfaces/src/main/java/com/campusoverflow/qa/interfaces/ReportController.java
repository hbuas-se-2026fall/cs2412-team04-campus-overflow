package com.campusoverflow.qa.interfaces;

import com.campusoverflow.qa.application.ReportService;
import com.campusoverflow.qa.application.command.CreateReportCommand;
import com.campusoverflow.qa.application.query.AppealContextView;
import com.campusoverflow.qa.application.query.ReportPrecheckView;
import com.campusoverflow.qa.application.query.ReportView;
import com.campusoverflow.qa.domain.AiAdviceFeedback;
import com.campusoverflow.qa.domain.ReportReason;
import com.campusoverflow.qa.domain.ReportStatus;
import com.campusoverflow.qa.domain.ReportTargetType;
import com.campusoverflow.shared.page.PageRequest;
import com.campusoverflow.shared.page.PageResult;
import com.campusoverflow.shared.security.Actor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "举报 Report")
@RestController
public class ReportController {

    private final ReportService reports;

    public ReportController(ReportService reports) {
        this.reports = reports;
    }

    @Operation(summary = "提交举报（登录用户，课程内容需为课程成员/管理员）")
    @PostMapping("/api/v1/reports")
    public ResponseEntity<Map<String, Long>> create(@Parameter(hidden = true) Actor actor,
                                                     @Valid @RequestBody CreateReportRequest req) {
        long id = reports.create(actor,
                new CreateReportCommand(req.targetType(), req.targetId(), req.reason(), req.detail()));
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("id", id));
    }

    @Operation(summary = "举报提交前检查：是否已举报、同内容待处理数量")
    @GetMapping("/api/v1/reports/precheck")
    public ReportPrecheckView precheck(@Parameter(hidden = true) Actor actor,
                                       @RequestParam ReportTargetType targetType,
                                       @RequestParam @Positive long targetId) {
        return reports.precheck(actor, targetType, targetId);
    }

    @Operation(summary = "管理员举报队列（按状态筛选）")
    @GetMapping("/api/v1/admin/reports")
    public PageResult<ReportView> list(@Parameter(hidden = true) Actor actor,
                                       @RequestParam(required = false) ReportStatus status,
                                       @RequestParam(defaultValue = "1") int page,
                                       @RequestParam(defaultValue = "20") int size,
                                       @RequestParam(defaultValue = "time") String sort) {
        PageRequest pageRequest = new PageRequest(page, size);
        return "priority".equalsIgnoreCase(sort)
                ? reports.listByPriority(actor, pageRequest)
                : reports.list(actor, status, pageRequest);
    }

    @Operation(summary = "管理员处理举报：RESOLVE 或 DISMISS")
    @PostMapping("/api/v1/admin/reports/{reportId}/handle")
    public ResponseEntity<Void> handle(@Parameter(hidden = true) Actor actor,
                                       @PathVariable long reportId,
                                       @Valid @RequestBody HandleReportRequest req) {
        reports.handle(actor, reportId, req.decision(), req.note());
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "管理员反馈 AI 建议：采纳或推翻（只记录，不改变处理结果）")
    @PostMapping("/api/v1/admin/reports/{reportId}/ai-advice/feedback")
    public ResponseEntity<Void> feedback(@Parameter(hidden = true) Actor actor,
                                         @PathVariable long reportId,
                                         @Valid @RequestBody AiAdviceFeedbackRequest req) {
        reports.recordAiAdviceFeedback(actor, reportId, req.feedback(), req.note());
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "被举报人查看申诉上下文（不含举报人信息）")
    @GetMapping("/api/v1/reports/{reportId}/appeal")
    public AppealContextView appealContext(@Parameter(hidden = true) Actor actor,
                                           @PathVariable long reportId) {
        return reports.getAppealContext(actor, reportId);
    }

    @Operation(summary = "被举报人提交申诉/修改后复核")
    @PostMapping("/api/v1/reports/{reportId}/appeals")
    public ResponseEntity<Void> appeal(@Parameter(hidden = true) Actor actor,
                                       @PathVariable long reportId,
                                       @Valid @RequestBody AppealRequest req) {
        reports.requestAppeal(actor, reportId, req.reason());
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "管理员生成整改建议草稿")
    @PostMapping("/api/v1/admin/reports/{reportId}/guidance/generate")
    public ResponseEntity<Void> generateGuidance(@Parameter(hidden = true) Actor actor,
                                                 @PathVariable long reportId) {
        reports.generateGuidanceDraft(actor, reportId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "管理员编辑整改建议草稿")
    @PutMapping("/api/v1/admin/reports/{reportId}/guidance")
    public ResponseEntity<Void> updateGuidance(@Parameter(hidden = true) Actor actor,
                                               @PathVariable long reportId,
                                               @Valid @RequestBody GuidanceTextRequest req) {
        reports.updateGuidanceDraft(actor, reportId, req.text());
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "管理员确认并发送整改建议")
    @PostMapping("/api/v1/admin/reports/{reportId}/guidance/send")
    public ResponseEntity<Void> sendGuidance(@Parameter(hidden = true) Actor actor,
                                             @PathVariable long reportId,
                                             @RequestBody(required = false) GuidanceTextRequest req) {
        reports.sendGuidance(actor, reportId, req == null ? null : req.text());
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "管理员处理申诉：UPHELD 或 OVERTURNED")
    @PostMapping("/api/v1/admin/reports/{reportId}/appeal/handle")
    public ResponseEntity<Void> handleAppeal(@Parameter(hidden = true) Actor actor,
                                             @PathVariable long reportId,
                                             @Valid @RequestBody AppealDecisionRequest req) {
        boolean overturn;
        if ("OVERTURNED".equalsIgnoreCase(req.decision())) {
            overturn = true;
        } else if ("UPHELD".equalsIgnoreCase(req.decision())) {
            overturn = false;
        } else {
            throw new com.campusoverflow.shared.domain.BusinessRuleException("QA-1027",
                    "申诉处理动作只能是 UPHELD 或 OVERTURNED");
        }
        reports.decideAppeal(actor, reportId, overturn, req.note());
        return ResponseEntity.noContent().build();
    }

    public record CreateReportRequest(@NotNull ReportTargetType targetType,
                                      @Positive long targetId,
                                      @NotNull ReportReason reason,
                                      @Size(max = 500) String detail) {
    }

    public record HandleReportRequest(@NotBlank String decision,
                                      @Size(max = 500) String note) {
    }

    public record AiAdviceFeedbackRequest(@NotNull AiAdviceFeedback feedback,
                                          @Size(max = 500) String note) {
    }

    public record GuidanceTextRequest(@Size(max = 1000) String text) {
    }

    public record AppealRequest(@NotBlank @Size(max = 1000) String reason) {
    }

    public record AppealDecisionRequest(@NotBlank String decision,
                                        @Size(max = 500) String note) {
    }
}
