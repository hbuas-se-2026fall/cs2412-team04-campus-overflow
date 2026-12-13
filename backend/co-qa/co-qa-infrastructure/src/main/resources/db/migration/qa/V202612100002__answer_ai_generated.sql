-- AI 助教生成的回答标记（Q-AI 数据底座）：默认 FALSE，存量回答不受影响。
ALTER TABLE qa_answer
    ADD COLUMN is_ai_generated BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否由 AI 助教生成';
