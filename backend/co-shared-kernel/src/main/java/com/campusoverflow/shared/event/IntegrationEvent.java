package com.campusoverflow.shared.event;

import java.time.Instant;

/**
 * 跨限界上下文传播的集成事件（发布语言）。
 * <ul>
 *   <li>必须是不可变的 record，只包含基本类型与字符串，避免泄露领域模型；</li>
 *   <li>{@code eventId} 全局唯一，消费者据此实现幂等（至少一次投递语义）；</li>
 *   <li>{@code partitionKey} 决定发件箱的投递顺序边界：同一分区的未投递事件严格按写库顺序
 *       （{@code outbox_event.id}）投递，不同分区之间互不阻塞。</li>
 * </ul>
 *
 * <p>分区语义（ADR-002 修订）：默认每个事件自成一分区——只有「同一个聚合上必须保序」的事件
 * 才需要覆写 {@link #partitionKey()} 返回同一个值。例如同一问题的
 * {@code QuestionPosted → QuestionEdited → ContentDeleted} 必须共用 {@code question:<id>}，
 * 否则编辑可能先于发布被投影消费，形成乱序投影（Q-71）。
 */
public interface IntegrationEvent {

    String eventId();

    Instant occurredAt();

    /**
     * 发件箱分区键。默认值使事件自成一区，等价于「该事件不受跨事件顺序约束」。
     *
     * <p>实现方必须保证：同一聚合的先后事件返回同一个字符串，且该值不含随机成分
     * （不能包含 {@code eventId}、时间戳），否则分区退化为逐事件分区、顺序保证失效。
     */
    default String partitionKey() {
        return "event:" + eventId();
    }
}
