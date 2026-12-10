package com.campusoverflow.bootstrap.outbox;

import com.campusoverflow.shared.event.IntegrationEvent;
import com.campusoverflow.shared.util.UtcTime;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 发件箱中继：轮询未投递事件 → 反序列化 → 通过进程内事件总线（ApplicationEventPublisher）分发给订阅者。
 *
 * <h2>顺序保证边界（Q-71 / #289 修订）</h2>
 * <ul>
 *   <li><b>分区内严格顺序</b>：{@code outbox_event.partition_key} 相同的未投递事件，只认领 id 最小的那一条。
 *       判定用 {@code NOT EXISTS(同分区更老的未投递行)} 断言，所以<b>批次之外新插入</b>的事件也无法越过
 *       它前面的事件——这正是旧的「失败后延长后续行租约」做法管不到的地方；</li>
 *   <li><b>跨分区无顺序约束</b>：不同聚合的事件由不同的批次行独立推进，一个聚合卡住不阻塞其他聚合；</li>
 *   <li><b>崩溃窗口</b>：认领靠 30s 租约，进程在「已分发、未标记 published」之间崩溃时该行为租约到期后重投，
 *       语义仍是至少一次；重投期间同分区的后续事件因 NOT EXISTS 断言继续被挡在后面，不会乱序；</li>
 *   <li><b>死信隔离</b>：某行失败次数达到上限即成为该分区的死信。默认 {@code block} 策略下该分区冻结，
 *       由 {@code co_outbox_blocked_partitions} 指标暴露、人工 {@link #replayDeadLetters(String)} 重放；
 *       配 {@code co.outbox.dead-letter-policy=skip} 可让该分区跨过死信继续推进（牺牲该事件的顺序）。</li>
 * </ul>
 *
 * <p>消费者维度的隔离：投递语义为至少一次，同一事件会广播给所有订阅者，订阅者各自用
 * {@code processed_event(event_id, consumer)} 做幂等——某个消费者失败导致整事件重投时，
 * 已成功的消费者会被幂等表跳过，因此重放死信不会产生重复投影（Q-71「死信丢投影」的收口方式）。
 */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final Duration LEASE = Duration.ofSeconds(30);

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;
    private final TransactionTemplate tx;
    private final ApplicationEventPublisher bus;
    private final ObjectMapper mapper;
    private final Clock clock;
    private final int batchSize;
    private final int maxAttempts;
    private final boolean blockOnDeadLetter;
    private final String instanceId = UUID.randomUUID().toString().substring(0, 8);
    private final Counter published;
    private final Counter failed;
    private final Counter replayed;

    private record Row(long id, String partitionKey, String eventId, String type, String payload) {
    }

    public OutboxRelay(JdbcTemplate jdbc, NamedParameterJdbcTemplate named, PlatformTransactionManager txManager,
                       ApplicationEventPublisher bus, ObjectMapper mapper, Clock clock, MeterRegistry registry,
                       @Value("${co.outbox.batch-size:100}") int batchSize,
                       @Value("${co.outbox.max-attempts:10}") int maxAttempts,
                       @Value("${co.outbox.dead-letter-policy:block}") String deadLetterPolicy) {
        this.jdbc = jdbc;
        this.named = named;
        // 容器里没有 TransactionTemplate bean，与 RedisViewCounter / BountyService 一致：
        // 注入 PlatformTransactionManager 后自行构造，避免多一个装配依赖。
        this.tx = new TransactionTemplate(txManager);
        this.bus = bus;
        this.mapper = mapper;
        this.clock = clock;
        this.batchSize = batchSize;
        this.maxAttempts = maxAttempts;
        this.blockOnDeadLetter = !"skip".equalsIgnoreCase(deadLetterPolicy);
        this.published = registry.counter("co_outbox_published_total");
        this.failed = registry.counter("co_outbox_failed_total");
        this.replayed = registry.counter("co_outbox_replayed_total");
        Gauge.builder("co_outbox_backlog", this, OutboxRelay::backlogCount).register(registry);
        Gauge.builder("co_outbox_dead_letters", this, OutboxRelay::deadLetterCount).register(registry);
        Gauge.builder("co_outbox_blocked_partitions", this, OutboxRelay::blockedPartitionCount).register(registry);
    }

    @Scheduled(fixedDelayString = "${co.outbox.poll-interval-ms:500}")
    public void relay() {
        List<Row> claimed = claim();
        // claim 保证「一个分区最多一条」，所以这里的失败天然只阻塞该分区自己，
        // 不需要再像旧实现那样 holdFollowing 或 break 整个批次。
        for (Row row : claimed) {
            dispatch(row);
        }
    }

    /**
     * 认领：每个分区只取 id 最小的未投递事件。
     *
     * <p>先按顺序选出候选 id（普通读），再做带租约条件的 UPDATE 抢占，最后回读真正抢到的行。
     * 不用 {@code SELECT ... FOR UPDATE}：本方法要的语义只是「不重复投递」，靠租约条件更新即可，
     * 且能避免自连接 + 锁定读在 MySQL 上放大锁范围。
     */
    private List<Row> claim() {
        List<Row> rows = tx.execute(status -> {
            LocalDateTime now = UtcTime.toDb(clock.instant());
            String headOnly = """
                    SELECT c.id
                    FROM outbox_event c
                    WHERE c.published_at IS NULL
                      AND c.attempts < :maxAttempts
                      AND (c.locked_until IS NULL OR c.locked_until < :now)
                      AND NOT EXISTS (
                          SELECT 1 FROM outbox_event p
                          WHERE p.partition_key = c.partition_key
                            AND p.published_at IS NULL
                            AND p.id < c.id
                            %s
                      )
                    ORDER BY c.id
                    LIMIT :batchSize
                    """.formatted(blockOnDeadLetter ? "" : "AND p.attempts < :maxAttempts");
            MapSqlParameterSource p = new MapSqlParameterSource()
                    .addValue("now", now)
                    .addValue("maxAttempts", maxAttempts)
                    .addValue("batchSize", batchSize);
            List<Long> ids = named.queryForList(headOnly, p, Long.class);
            if (ids.isEmpty()) {
                return List.of();
            }
            MapSqlParameterSource claim = new MapSqlParameterSource("ids", ids)
                    .addValue("until", UtcTime.toDb(clock.instant().plus(LEASE)))
                    .addValue("owner", instanceId)
                    .addValue("now", now);
            named.update("""
                    UPDATE outbox_event SET locked_until = :until, locked_by = :owner
                    WHERE id IN (:ids) AND published_at IS NULL
                      AND (locked_until IS NULL OR locked_until < :now)
                    """, claim);
            return named.query("""
                    SELECT id, partition_key, event_id, event_type, payload
                    FROM outbox_event
                    WHERE id IN (:ids) AND locked_by = :owner AND published_at IS NULL
                    ORDER BY id
                    """, claim, (rs, i) -> new Row(rs.getLong("id"), rs.getString("partition_key"),
                    rs.getString("event_id"), rs.getString("event_type"), rs.getString("payload")));
        });
        return rows == null ? List.of() : rows;
    }

    private boolean dispatch(Row row) {
        try {
            Class<?> type = Class.forName(row.type());
            if (!IntegrationEvent.class.isAssignableFrom(type)) {
                throw new IllegalStateException("非法事件类型: " + row.type()); // 防御反序列化攻击
            }
            bus.publishEvent(mapper.readValue(row.payload(), type));
            jdbc.update("UPDATE outbox_event SET published_at = ?, locked_until = NULL, locked_by = NULL, last_error = NULL WHERE id = ?",
                    UtcTime.toDb(clock.instant()), row.id());
            published.increment();
            return true;
        } catch (Exception e) {
            failed.increment();
            Integer attempts = jdbc.queryForObject("SELECT attempts FROM outbox_event WHERE id = ?", Integer.class, row.id());
            int next = (attempts == null ? 0 : attempts) + 1;
            Instant retryAt = clock.instant().plusSeconds(Math.min(1L << Math.min(next, 8), 300));
            String error = String.valueOf(e.getMessage());
            jdbc.update("UPDATE outbox_event SET attempts = ?, locked_until = ?, last_error = ? WHERE id = ?",
                    next, UtcTime.toDb(retryAt), error.length() > 500 ? error.substring(0, 500) : error, row.id());
            if (next >= maxAttempts) {
                log.error("事件进入死信（分区冻结，待重放）id={} partition={} type={}: {}",
                        row.id(), row.partitionKey(), row.type(), error);
            } else {
                log.warn("事件投递失败 id={} partition={} type={} attempts={}: {}",
                        row.id(), row.partitionKey(), row.type(), next, error);
            }
            return false;
        }
    }

    /**
     * 重放某个分区的死信：清零 attempts 与租约，让中继按原顺序重新投递。
     * 已成功的消费者会被 {@code processed_event} 幂等跳过，不会重复投影。
     *
     * @return 被重置的行数
     */
    public int replayDeadLetters(String partitionKey) {
        int n = jdbc.update("""
                UPDATE outbox_event
                SET attempts = 0, locked_until = NULL, locked_by = NULL, last_error = NULL
                WHERE published_at IS NULL AND attempts >= ? AND partition_key = ?
                """, maxAttempts, partitionKey);
        if (n > 0) {
            replayed.increment(n);
            log.info("重放分区 {} 的死信 {} 条", partitionKey, n);
        }
        return n;
    }

    /** 已投递事件保留 7 天，便于排查与重放。 */
    @Scheduled(cron = "${co.outbox.cleanup-cron:0 0 4 * * *}")
    public void cleanup() {
        int n = jdbc.update("DELETE FROM outbox_event WHERE published_at IS NOT NULL AND published_at < ?",
                UtcTime.toDb(clock.instant().minus(Duration.ofDays(7))));
        log.info("清理已投递的发件箱事件 {} 条", n);
    }

    /** 待投递条数（尝试次数未到上限）。SQL 为字面量 + 占位符，阈值走绑定参数。 */
    private double backlogCount() {
        return countWhere("SELECT COUNT(*) FROM outbox_event WHERE published_at IS NULL AND attempts < ?",
                maxAttempts);
    }

    /** 死信条数（尝试次数已达上限）。 */
    private double deadLetterCount() {
        return countWhere("SELECT COUNT(*) FROM outbox_event WHERE published_at IS NULL AND attempts >= ?",
                maxAttempts);
    }

    /** 因死信而停滞的分区数（block 策略下这些分区的后续事件不再推进）。 */
    private double blockedPartitionCount() {
        return countWhere("SELECT COUNT(DISTINCT partition_key) FROM outbox_event "
                + "WHERE published_at IS NULL AND attempts >= ?", maxAttempts);
    }

    /**
     * 执行计数 SQL。
     *
     * <p>只接受调用方写死的字面量 SQL，阈值一律用 {@code ?} 绑定参数，不做字符串拼接——
     * 既避免 SQL 注入风险（Sonar java:S2077），也让语句可被数据库预编译缓存。
     */
    private double countWhere(String sql, int threshold) {
        try {
            Long n = jdbc.queryForObject(sql, Long.class, threshold);
            return n == null ? 0 : n;
        } catch (RuntimeException e) {
            return Double.NaN;
        }
    }
}
