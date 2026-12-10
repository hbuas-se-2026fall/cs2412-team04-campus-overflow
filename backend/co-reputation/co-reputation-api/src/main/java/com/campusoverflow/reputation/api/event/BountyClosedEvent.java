package com.campusoverflow.reputation.api.event;

import com.campusoverflow.shared.event.IntegrationEvent;
import java.time.Instant;

/** 悬赏到期未采纳（或被发起人自己的回答获得采纳）而关闭，冻结积分已退回。 */
public record BountyClosedEvent(String eventId, Instant occurredAt, long bountyId, long questionId, long sponsorId,
                                int refundedPoints) implements IntegrationEvent {

    /**
     * 与 Q&A 内容事件共用 {@code question:<id>} 分区：悬赏的搜索投影就落在 question 上
     * （{@code SearchIndexProjector} 按 {@code questionId} 写索引），若与问题的编辑/删除
     * 分到不同分区并发投递，索引可能被旧值覆盖（Q-71 的跨模块缺口）。
     */
    @Override
    public String partitionKey() {
        return "question:" + questionId;
    }
}
