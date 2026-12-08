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
 * <p>分区归属约定（2026-12-05，Q-71 / #289 收口）——<b>按「投影目标聚合」选键，不按发事件的服务选键</b>：
 * <ul>
 *   <li>{@code question:<id>}：question 聚合的全部事件。既包括 8 个 Q&amp;A 内容事件
 *       （发布 / 编辑 / 删除 / 回答 / 采纳 / 背书 / 评论 / 投票），也包括 3 个悬赏事件
 *       （{@code BountyOpened / BountyAwarded / BountyClosed}）——它们的消费端
 *       {@code SearchIndexProjector} 是按 {@code questionId} 改同一份索引，归到 question 分区
 *       才能与问题编辑/删除串行，否则旧值可能覆盖新值。</li>
 *   <li>用户聚合事件（{@code UserRegistered / UserRoleChanged / ReputationChanged / BadgeAwarded}）
 *       保持默认「逐事件分区」：它们的消费者全部可交换且幂等——声誉账本按
 *       {@code (event_id, user_id, reason)} 去重后累加、排行榜是 {@code ZSET increment}、
 *       通知是追加写并按 {@code occurred_at} 排序，没有任何「后写覆盖前写」的绝对赋值。
 *       强行给它们加 {@code user:<id>} 只会把「每人每 poll 一条」的节流套到投票这种最高频事件上，
 *       换不到正确性。</li>
 * </ul>
 *
 * <p>默认实现让事件自成一区，等价于「该事件不参与跨事件顺序约束」。实现方覆写时必须保证：
 * 同一聚合的先后事件返回同一个字符串，且该值不含随机成分（不能包含 {@code eventId}、时间戳），
 * 否则分区退化为逐事件分区、顺序保证失效。
 */
public interface IntegrationEvent {

    String eventId();

    Instant occurredAt();

    /** 发件箱分区键；默认逐事件分区（见类注释的归属约定）。 */
    default String partitionKey() {
        return "event:" + eventId();
    }
}
