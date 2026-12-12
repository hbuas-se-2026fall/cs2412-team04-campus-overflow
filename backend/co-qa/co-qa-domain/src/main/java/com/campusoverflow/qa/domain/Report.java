package com.campusoverflow.qa.domain;

import com.campusoverflow.shared.domain.BusinessRuleException;
import com.campusoverflow.shared.domain.ConflictException;
import com.campusoverflow.shared.domain.ForbiddenException;
import com.campusoverflow.shared.domain.Guard;
import com.campusoverflow.shared.security.Actor;
import com.campusoverflow.shared.security.SystemAccounts;
import java.time.Instant;
import java.util.Objects;

/**
 * 举报聚合：记录举报，并由管理员把 PENDING 处理为 RESOLVED / DISMISSED。
 * 举报不直接删除内容；审核结论由管理员后续处理。
 *
 * <p>第三批 AI 初审建议只读：{@link AiAdvice} 异步生成，状态独立于举报状态机，
 * 失败/超时不影响管理员处理举报。</p>
 */
public class Report {

    private static final int MAX_TEXT = 500;
    private static final int MAX_SUMMARY = 500;
    private static final int MAX_EVIDENCE = 1000;
    private static final int MAX_MODEL = 100;
    private static final int MAX_PROMPT_VERSION = 50;
    private static final int MAX_EXCERPT = 1000;
    private static final int MAX_GUIDANCE = 1000;
    private static final int MAX_APPEAL = 1000;

    private Long id;
    private final ReportTargetType targetType;
    private final long targetId;
    private final long questionId;
    private final String questionTitle;
    private final long reporterId;
    private final long targetAuthorId;
    private final ReportReason reason;
    private final String detail;
    private final String contentHash;
    private final String contentExcerpt;
    private ReportStatus status;
    private Long handledBy;
    private Instant handledAt;
    private String resolution;
    private final Instant createdAt;
    private final long version;
    private AiAdvice aiAdvice;
    private ReportGuidance guidance;
    private ReportAppeal appeal;

    private Report(Long id, ReportTargetType targetType, long targetId, long questionId, String questionTitle,
                   long reporterId, long targetAuthorId, ReportReason reason, String detail,
                   String contentHash, String contentExcerpt, ReportStatus status, Long handledBy,
                   Instant handledAt, String resolution, Instant createdAt, long version, AiAdvice aiAdvice,
                   ReportGuidance guidance, ReportAppeal appeal) {
        this.id = id;
        this.targetType = Objects.requireNonNull(targetType);
        this.targetId = targetId;
        this.questionId = questionId;
        this.questionTitle = Objects.requireNonNull(questionTitle);
        this.reporterId = reporterId;
        this.targetAuthorId = targetAuthorId;
        this.reason = Objects.requireNonNull(reason);
        this.detail = detail;
        this.contentHash = Objects.requireNonNull(contentHash);
        this.contentExcerpt = Objects.requireNonNull(contentExcerpt);
        this.status = Objects.requireNonNull(status);
        this.handledBy = handledBy;
        this.handledAt = handledAt;
        this.resolution = resolution;
        this.createdAt = Objects.requireNonNull(createdAt);
        this.version = version;
        this.aiAdvice = Objects.requireNonNull(aiAdvice);
        this.guidance = Objects.requireNonNull(guidance);
        this.appeal = Objects.requireNonNull(appeal);
    }

    public static Report open(ReportTargetType targetType, long targetId, long questionId, String questionTitle,
                              long reporterId, long targetAuthorId, ReportReason reason, String detail,
                              String contentHash, String contentExcerpt, Instant now) {
        Guard.requireNonNull(targetType, "QA-1024", "举报对象类型");
        Guard.requireNonNull(reason, "QA-1024", "举报原因");
        // targetAuthorId 可能是 AI 助教的系统负 ID（-100），不能按普通用户正 ID 校验。
        if (targetId <= 0 || questionId <= 0 || reporterId <= 0 || targetAuthorId == 0) {
            throw new BusinessRuleException("QA-1024", "举报对象不合法");
        }
        String title = Guard.requireText(questionTitle, 1, 150, "QA-1024", "问题标题");
        String hash = Guard.requireText(contentHash, 1, 64, "QA-1024", "内容快照");
        String excerpt = Guard.requireText(contentExcerpt, 1, MAX_EXCERPT, "QA-1024", "内容快照");
        return new Report(null, targetType, targetId, questionId, title, reporterId, targetAuthorId,
                reason, normalizedDetail(detail), hash, excerpt, ReportStatus.PENDING, null, null, null,
                Objects.requireNonNull(now), 0, AiAdvice.pending(), ReportGuidance.none(), ReportAppeal.none());
    }

    public static Report reconstitute(Long id, ReportTargetType targetType, long targetId, long questionId,
                                      String questionTitle, long reporterId, long targetAuthorId,
                                      ReportReason reason, String detail, String contentHash, String contentExcerpt,
                                      ReportStatus status, Long handledBy, Instant handledAt, String resolution,
                                      Instant createdAt, long version, AiAdvice aiAdvice,
                                      ReportGuidance guidance, ReportAppeal appeal) {
        return new Report(id, targetType, targetId, questionId, questionTitle, reporterId, targetAuthorId,
                reason, detail, contentHash, contentExcerpt, status, handledBy, handledAt, resolution, createdAt,
                version, aiAdvice, guidance, appeal);
    }

    /**
     * 管理员处理一条待处理举报。
     *
     * @param resolve true=RESOLVED，false=DISMISSED
     * @param note    处理备注，可为空
     */
    public void handle(Actor actor, boolean resolve, String note, Instant now) {
        if (!actor.isAdmin()) {
            throw new ForbiddenException("QA-3008", "只有管理员可以处理举报");
        }
        if (status != ReportStatus.PENDING) {
            throw new ConflictException("QA-2005", "该举报已处理");
        }
        this.status = resolve ? ReportStatus.RESOLVED : ReportStatus.DISMISSED;
        this.handledBy = actor.userId();
        this.handledAt = Objects.requireNonNull(now);
        this.resolution = normalizedDetail(note);
    }

    /**
     * AI 建议异步生成完成。重复投递时如果已经 READY/FAILED 则忽略，避免覆盖管理员已看到的建议。
     */
    public void applyAiAdvice(ReportReason suggestedReason, AiRiskLevel riskLevel, double confidence,
                              String summary, String evidence, String model, String promptVersion, Instant now) {
        // 只拒绝覆盖已经展示过的 READY；历史 SKIPPED/FAILED 允许管理员批量补建议。
        if (aiAdvice.status() == AiAdviceStatus.READY) {
            return;
        }
        if (suggestedReason == null || riskLevel == null) {
            throw new BusinessRuleException("QA-1025", "AI 建议内容不完整");
        }
        this.aiAdvice = AiAdvice.ready(suggestedReason, riskLevel, Math.min(1.0, Math.max(0.0, confidence)),
                requiredText(summary, MAX_SUMMARY, "QA-1025", "AI 建议摘要"),
                optionalText(evidence, MAX_EVIDENCE, "QA-1025", "AI 建议证据"),
                requiredText(model, MAX_MODEL, "QA-1025", "AI 模型"),
                optionalText(promptVersion, MAX_PROMPT_VERSION, "QA-1025", "prompt 版本"),
                Objects.requireNonNull(now));
    }

    /** AI 建议生成失败；失败只影响建议本身，不改变举报状态。 */
    public void failAiAdvice(String model, String promptVersion, Instant now) {
        if (aiAdvice.status() == AiAdviceStatus.READY) {
            return;
        }
        this.aiAdvice = AiAdvice.failed(optionalText(model, MAX_MODEL, "QA-1025", "AI 模型"),
                optionalText(promptVersion, MAX_PROMPT_VERSION, "QA-1025", "prompt 版本"),
                Objects.requireNonNull(now));
    }

    /** 管理员采纳/推翻 AI 建议；只记录反馈用于评估，不能替代处理动作。 */
    public void recordAiAdviceFeedback(Actor actor, AiAdviceFeedback feedback, String note, Instant now) {
        if (!actor.isAdmin()) {
            throw new ForbiddenException("QA-3008", "只有管理员可以反馈 AI 建议");
        }
        if (aiAdvice.status() != AiAdviceStatus.READY) {
            throw new BusinessRuleException("QA-1025", "AI 建议尚未生成或不可用");
        }
        if (feedback == null || feedback == AiAdviceFeedback.NONE) {
            throw new BusinessRuleException("QA-1025", "AI 建议反馈只能是采纳或推翻");
        }
        this.aiAdvice = aiAdvice.withFeedback(feedback, actor.userId(),
                optionalText(note, MAX_TEXT, "QA-1023", "反馈说明"), Objects.requireNonNull(now));
    }

    /** 管理员生成整改建议草稿；只有 RESOLVED 举报可生成，AI 回答转为内部维护单。 */
    public void applyGuidanceDraft(String text, String source, String model, String promptVersion, Instant now) {
        if (status != ReportStatus.RESOLVED) {
            throw new BusinessRuleException("QA-1026", "只有已处理的举报可以生成整改建议");
        }
        if (guidance.status() == GuidanceStatus.SENT) {
            throw new BusinessRuleException("QA-1026", "整改建议已经发送，不能重新生成");
        }
        String body = requiredText(text, MAX_GUIDANCE, "QA-1026", "整改建议");
        boolean internal = SystemAccounts.isAi(targetAuthorId);
        this.guidance = new ReportGuidance(internal ? GuidanceStatus.INTERNAL : GuidanceStatus.DRAFT, body,
                optionalText(source, MAX_MODEL, "QA-1026", "建议来源"),
                optionalText(model, MAX_MODEL, "QA-1026", "建议模型"),
                optionalText(promptVersion, MAX_PROMPT_VERSION, "QA-1026", "prompt 版本"),
                Objects.requireNonNull(now), null, null, null);
    }

    /** 管理员确认整改建议；不会自动发送，仍需显式 send。 */
    public void approveGuidance(Actor actor, String text, Instant now) {
        requireAdmin(actor);
        if (status != ReportStatus.RESOLVED) {
            throw new BusinessRuleException("QA-1026", "只有已处理的举报可以确认整改建议");
        }
        if (SystemAccounts.isAi(targetAuthorId)) {
            throw new BusinessRuleException("QA-1026", "AI 回答维护单不支持发送给用户");
        }
        if (guidance.status() == GuidanceStatus.SENT) {
            throw new BusinessRuleException("QA-1026", "整改建议已经发送");
        }
        String body = requiredText(text, MAX_GUIDANCE, "QA-1026", "整改建议");
        this.guidance = new ReportGuidance(GuidanceStatus.APPROVED, body, guidance.source(), guidance.model(),
                guidance.promptVersion(), guidance.generatedAt(), actor.userId(), Objects.requireNonNull(now),
                null);
    }

    /** 管理员确认后发送整改建议；通知事件由应用层发布。 */
    public void markGuidanceSent(Actor actor, Instant now) {
        requireAdmin(actor);
        if (SystemAccounts.isAi(targetAuthorId)) {
            throw new BusinessRuleException("QA-1026", "AI 回答维护单不发送给普通用户");
        }
        if (guidance.status() != GuidanceStatus.APPROVED) {
            throw new BusinessRuleException("QA-1026", "整改建议尚未确认，不能发送");
        }
        this.guidance = new ReportGuidance(GuidanceStatus.SENT, guidance.text(), guidance.source(),
                guidance.model(), guidance.promptVersion(), guidance.generatedAt(), guidance.approvedBy(),
                guidance.approvedAt(), Objects.requireNonNull(now));
    }

    /** 被举报人申诉或“修改后申请复核”；同一举报只允许一次。 */
    public void requestAppeal(Actor actor, String reason, Instant now) {
        if (actor.userId() != targetAuthorId) {
            throw new ForbiddenException("QA-3009", "只有被举报人可以申诉");
        }
        if (status != ReportStatus.RESOLVED) {
            throw new BusinessRuleException("QA-1027", "只有已处理的举报可以申诉");
        }
        if (appeal.status() != AppealStatus.NONE) {
            throw new ConflictException("QA-2006", "该举报已经申诉过");
        }
        String text = requiredText(reason, MAX_APPEAL, "QA-1027", "申诉理由");
        this.appeal = new ReportAppeal(AppealStatus.PENDING, text, Objects.requireNonNull(now), null, null, null);
    }

    /** 管理员处理申诉：维持原结论或推翻。 */
    public void decideAppeal(Actor actor, boolean overturn, String note, Instant now) {
        requireAdmin(actor);
        if (appeal.status() != AppealStatus.PENDING) {
            throw new BusinessRuleException("QA-1027", "申诉不在待处理状态");
        }
        this.appeal = new ReportAppeal(overturn ? AppealStatus.OVERTURNED : AppealStatus.UPHELD,
                appeal.reason(), appeal.requestedAt(), actor.userId(), Objects.requireNonNull(now),
                optionalText(note, MAX_TEXT, "QA-1023", "申诉处理备注"));
    }

    private static void requireAdmin(Actor actor) {
        if (!actor.isAdmin()) {
            throw new ForbiddenException("QA-3008", "只有管理员可以处理举报");
        }
    }

    private static String normalizedDetail(String value) {
        return optionalText(value, MAX_TEXT, "QA-1023", "举报说明");
    }

    private static String requiredText(String value, int max, String code, String label) {
        String normalized = optionalText(value, max, code, label);
        if (normalized == null) {
            throw new BusinessRuleException(code, label + "不能为空");
        }
        return normalized;
    }

    private static String optionalText(String value, int max, String code, String label) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.strip();
        int length = trimmed.codePointCount(0, trimmed.length());
        if (length > max) {
            throw new BusinessRuleException(code, label + "不能超过 " + max + " 字");
        }
        return trimmed;
    }

    public void assignId(long id) {
        if (this.id != null) {
            throw new IllegalStateException("ID 已分配");
        }
        this.id = id;
    }

    public Long id() { return id; }
    public ReportTargetType targetType() { return targetType; }
    public long targetId() { return targetId; }
    public long questionId() { return questionId; }
    public String questionTitle() { return questionTitle; }
    public long reporterId() { return reporterId; }
    public long targetAuthorId() { return targetAuthorId; }
    public ReportReason reason() { return reason; }
    public String detail() { return detail; }
    public String contentHash() { return contentHash; }
    public String contentExcerpt() { return contentExcerpt; }
    public ReportStatus status() { return status; }
    public Long handledBy() { return handledBy; }
    public Instant handledAt() { return handledAt; }
    public String resolution() { return resolution; }
    public Instant createdAt() { return createdAt; }
    public long version() { return version; }
    public AiAdvice aiAdvice() { return aiAdvice; }
    public ReportGuidance guidance() { return guidance; }
    public ReportAppeal appeal() { return appeal; }
}
