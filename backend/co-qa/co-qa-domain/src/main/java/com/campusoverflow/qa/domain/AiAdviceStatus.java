package com.campusoverflow.qa.domain;

/** AI 审核建议的异步生成状态；建议只读，不影响举报本身的状态机。 */
public enum AiAdviceStatus {
    PENDING,
    READY,
    FAILED,
    /** 历史举报没有对应的 AI 建议任务；界面显示为“无建议”，不阻塞处理。 */
    SKIPPED
}
