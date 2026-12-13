package com.campusoverflow.reputation.infrastructure.leaderboard;

import com.campusoverflow.reputation.application.LeaderboardRebuildLock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/** Redis 实现的排行榜重建锁；token 保证只释放自己持有的锁。 */
@Component
public class RedisLeaderboardRebuildLock implements LeaderboardRebuildLock {

    private static final String KEY = "lb:rebuild:lock";

    /** 只删除 value 等于自己 token 的锁，避免 A 的锁过期后删掉 B 的锁。 */
    private static final RedisScript<Long> UNLOCK = new DefaultRedisScript<>(
            "if redis.call('GET', KEYS[1]) == ARGV[1] then return redis.call('DEL', KEYS[1]) else return 0 end",
            Long.class);

    private final StringRedisTemplate redis;
    private final String token = UUID.randomUUID().toString();

    public RedisLeaderboardRebuildLock(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public boolean tryLock(Duration ttl) {
        Boolean ok = redis.opsForValue().setIfAbsent(KEY, token, ttl);
        return Boolean.TRUE.equals(ok);
    }

    @Override
    public void unlock() {
        redis.execute(UNLOCK, List.of(KEY), token);
    }
}
