-- 举报审核：qa_report 只追加举报，管理员处理时更新状态；不做跨上下文外键。
CREATE TABLE qa_report (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    target_type      VARCHAR(16)  NOT NULL COMMENT 'QUESTION / ANSWER / COMMENT',
    target_id        BIGINT       NOT NULL,
    question_id      BIGINT       NOT NULL COMMENT '用于详情链接/通知，逻辑引用 qa_question.id',
    question_title   VARCHAR(150) NOT NULL COMMENT '举报时的问题标题快照',
    reporter_id      BIGINT       NOT NULL COMMENT '逻辑引用 id_user.id',
    target_author_id BIGINT       NOT NULL COMMENT '被举报内容作者，逻辑引用 id_user.id',
    reason           VARCHAR(32)  NOT NULL COMMENT 'SPAM / ABUSE / OFF_TOPIC / OTHER',
    detail           VARCHAR(500) NULL,
    status           VARCHAR(16)  NOT NULL COMMENT 'PENDING / RESOLVED / DISMISSED',
    handled_by       BIGINT       NULL,
    handled_at       DATETIME(6)  NULL,
    resolution       VARCHAR(500) NULL,
    created_at       DATETIME(6)  NOT NULL,
    version          BIGINT       NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_report_status_created (status, created_at),
    KEY idx_report_reporter_target (reporter_id, target_type, target_id, status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
