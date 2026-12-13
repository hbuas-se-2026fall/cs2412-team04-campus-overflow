-- 举报审核第三批：内容快照 + AI 初审建议（只读建议，不影响举报状态机）。
ALTER TABLE qa_report
    ADD COLUMN content_hash       VARCHAR(64)   NOT NULL DEFAULT '' COMMENT '举报时的内容 SHA-256' AFTER detail,
    ADD COLUMN content_excerpt    VARCHAR(1000) NOT NULL DEFAULT '' COMMENT '举报时的内容快照摘要' AFTER content_hash,
    ADD COLUMN ai_advice_status   VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING / READY / FAILED / SKIPPED' AFTER resolution,
    ADD COLUMN ai_suggested_reason VARCHAR(32)  NULL COMMENT 'AI 建议原因，仅参考' AFTER ai_advice_status,
    ADD COLUMN ai_risk_level      VARCHAR(16)   NULL COMMENT 'LOW / MEDIUM / HIGH，仅参考' AFTER ai_suggested_reason,
    ADD COLUMN ai_confidence      DOUBLE        NULL COMMENT '0..1，仅参考' AFTER ai_risk_level,
    ADD COLUMN ai_summary         VARCHAR(500)  NULL COMMENT 'AI 一句话摘要' AFTER ai_confidence,
    ADD COLUMN ai_evidence        VARCHAR(1000) NULL COMMENT 'AI 提取的证据摘要' AFTER ai_summary,
    ADD COLUMN ai_model           VARCHAR(100)  NULL COMMENT '模型或规则标识' AFTER ai_evidence,
    ADD COLUMN ai_prompt_version  VARCHAR(50)   NULL COMMENT 'prompt 版本' AFTER ai_model,
    ADD COLUMN ai_generated_at    DATETIME(6)   NULL AFTER ai_prompt_version,
    ADD COLUMN ai_feedback        VARCHAR(16)   NOT NULL DEFAULT 'NONE' COMMENT 'NONE / ACCEPTED / OVERRIDDEN' AFTER ai_generated_at,
    ADD COLUMN ai_feedback_by     BIGINT        NULL AFTER ai_feedback,
    ADD COLUMN ai_feedback_at     DATETIME(6)   NULL AFTER ai_feedback_by,
    ADD COLUMN ai_feedback_note   VARCHAR(500)  NULL AFTER ai_feedback_at;

-- 历史举报没有 AI 建议任务，标记为 SKIPPED，避免管理端一直显示“生成中”。
UPDATE qa_report
SET ai_advice_status = 'SKIPPED',
    content_excerpt = question_title
WHERE content_hash = '';
