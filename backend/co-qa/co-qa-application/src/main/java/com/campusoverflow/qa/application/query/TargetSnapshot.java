package com.campusoverflow.qa.application.query;

/** 举报前自检使用的内容快照；不包含举报人身份。 */
public record TargetSnapshot(long questionId, String questionTitle, long targetAuthorId,
                             String contentHash, String contentExcerpt) {
}
