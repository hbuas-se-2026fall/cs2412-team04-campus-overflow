-- 举报整改建议与被举报人申诉；建议必须管理员确认后发送，AI 回答只生成内部维护单。
ALTER TABLE qa_report
    ADD COLUMN guidance_status         VARCHAR(16)   NOT NULL DEFAULT 'NONE' AFTER ai_feedback_note,
    ADD COLUMN guidance_text           VARCHAR(1000) NULL AFTER guidance_status,
    ADD COLUMN guidance_source         VARCHAR(100)  NULL AFTER guidance_text,
    ADD COLUMN guidance_model          VARCHAR(100)  NULL AFTER guidance_source,
    ADD COLUMN guidance_prompt_version VARCHAR(50)   NULL AFTER guidance_model,
    ADD COLUMN guidance_generated_at   DATETIME(6)   NULL AFTER guidance_prompt_version,
    ADD COLUMN guidance_approved_by    BIGINT        NULL AFTER guidance_generated_at,
    ADD COLUMN guidance_approved_at    DATETIME(6)   NULL AFTER guidance_approved_by,
    ADD COLUMN guidance_sent_at        DATETIME(6)   NULL AFTER guidance_approved_at,
    ADD COLUMN appeal_status           VARCHAR(16)   NOT NULL DEFAULT 'NONE' AFTER guidance_sent_at,
    ADD COLUMN appeal_reason           VARCHAR(1000) NULL AFTER appeal_status,
    ADD COLUMN appeal_requested_at     DATETIME(6)   NULL AFTER appeal_reason,
    ADD COLUMN appeal_decided_by       BIGINT        NULL AFTER appeal_requested_at,
    ADD COLUMN appeal_decided_at       DATETIME(6)   NULL AFTER appeal_decided_by,
    ADD COLUMN appeal_decision_note    VARCHAR(500)  NULL AFTER appeal_decided_at;

CREATE INDEX idx_report_appeal_status ON qa_report (appeal_status, created_at);
