package com.campusoverflow.reputation.application;

import java.time.Duration;

/**
 * 排行榜重建的独立锁：全量 rebuild 会先删 key 再重放，不能与另一轮 rebuild 并发。
 * 与事件消费者的幂等键相互独立；实现可用 Redis SET NX EX。
 */
public interface LeaderboardRebuildLock {

    /** @return true 表示拿到锁；false 表示已有重建在进行 */
    boolean tryLock(Duration ttl);

    void unlock();
}
