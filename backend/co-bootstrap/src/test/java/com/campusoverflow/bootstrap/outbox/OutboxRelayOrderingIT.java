package com.campusoverflow.bootstrap.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import com.campusoverflow.shared.event.IntegrationEvent;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Q-71 / #289 的乱序与崩溃窗口回归：真实 MySQL 8 + Flyway 迁移，直接驱动 {@link OutboxRelay}。
 *
 * <p>三条被钉死的语义：
 * <ol>
 *   <li>同分区内，投递失败行后面的行（含批次之外新插入的行）都不能被越过；</li>
 *   <li>不同分区互不阻塞，一个分区失败不拖住别的分区；</li>
 *   <li>达到重试上限成为死信后该分区冻结，{@code replayDeadLetters} 能按原顺序恢复。</li>
 * </ol>
 */
@Testcontainers
class OutboxRelayOrderingIT {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.39")
            .withDatabaseName("campus_overflow")
            .withUsername("campus")
            .withPassword("campus_dev_pwd");

    private static JdbcTemplate jdbc;
    private static TransactionTemplate tx;
    private static OutboxIntegrationEventPublisher publisher;
    private static Clock clock;

    /** 已成功投递到“总线”的事件 id，按投递顺序。 */
    private static final List<String> delivered = Collections.synchronizedList(new ArrayList<>());
    /** eventId → 还需要失败几次；缺省表示成功。 */
    private static final Map<String, Integer> failPlan = new ConcurrentHashMap<>();

    private static OutboxRelay relay;

    @BeforeAll
    static void migrate() {
        DataSource ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        Flyway.configure().dataSource(ds).locations("classpath:db/migration/platform").load().migrate();
        jdbc = new JdbcTemplate(ds);
        DataSourceTransactionManager txManager = new DataSourceTransactionManager(ds);
        tx = new TransactionTemplate(txManager);
        clock = Clock.systemUTC();
        ObjectMapper mapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        publisher = new OutboxIntegrationEventPublisher(jdbc, mapper, clock);
        relay = new OutboxRelay(jdbc, new NamedParameterJdbcTemplate(ds), txManager,
                listeningBus(), mapper, clock, new SimpleMeterRegistry(), 100, 3, "block");
    }

    @BeforeEach
    void reset() {
        jdbc.update("DELETE FROM outbox_event");
        failPlan.clear();
        delivered.clear();
    }

    private static ApplicationEventPublisher listeningBus() {
        // 只认领集成事件；按 failPlan 注入失败，模拟消费者抛异常。
        return event -> {
            if (!(event instanceof TestEvent e)) {
                return;
            }
            int left = failPlan.getOrDefault(e.eventId(), 0);
            if (left > 0) {
                failPlan.put(e.eventId(), left - 1);
                throw new IllegalStateException("模拟消费者失败: " + e.eventId());
            }
            delivered.add(e.eventId());
        };
    }

    /** 在事务内写入发件箱，与生产路径（Propagation.MANDATORY）一致。 */
    private static void append(String eventId, String partition) {
        TestEvent event = new TestEvent(eventId, Instant.now(), partition);
        tx.executeWithoutResult(status -> publisher.publish(event));
    }

    private static boolean published(String eventId) {
        Boolean done = jdbc.queryForObject(
                "SELECT published_at IS NOT NULL FROM outbox_event WHERE event_id = ?", Boolean.class, eventId);
        return Boolean.TRUE.equals(done);
    }

    /** 清掉退避租约，模拟「重试时间已到」。 */
    private static void expireLease(String eventId) {
        jdbc.update("UPDATE outbox_event SET locked_until = NULL WHERE event_id = ?", eventId);
    }

    @Test
    @DisplayName("同分区：失败行后面的事件（含批次外新插入）都不能被越过")
    void newerEventsCannotOvertakeFailedHead() {
        append("A", "question:1");
        append("B", "question:1");
        // 只失败一次。注意一次 relay 每个分区只推进一行：第一次 relay 认领的是分区头 A，
        // B 被 NOT EXISTS 挡住、根本没被 claim，所以失败次数要留到 B 真正成为分区头那一刻消耗。
        failPlan.put("B", 1);

        relay.relay(); // 分区头 A → 成功
        assertThat(delivered).containsExactly("A");
        assertThat(published("B")).isFalse();

        relay.relay(); // 分区头 A 已投递，B 被认领 → 失败并进入退避
        assertThat(delivered).containsExactly("A");
        assertThat(published("B")).isFalse();

        // 关键一步：C 在「B 已失败、且不在任何批次里」之后才插入。
        // 旧实现延长的是批内后续行的租约，管不到这条新事件，下一轮就会把 C 提前投递。
        append("C", "question:1");
        relay.relay();
        assertThat(delivered).containsExactly("A");
        assertThat(published("C")).isFalse();

        // B 的退避时间到了：先 B 再 C，一次 relay 只推进一个分区的一行。
        expireLease("B");
        relay.relay();
        relay.relay();
        assertThat(delivered).containsExactly("A", "B", "C");
    }

    @Test
    @DisplayName("跨分区：一个分区卡住不阻塞另一个分区")
    void partitionsAreIsolated() {
        append("P", "question:2");
        append("Q", "question:3");
        failPlan.put("P", 99);

        relay.relay();

        assertThat(delivered).containsExactly("Q");
        assertThat(published("P")).isFalse();
    }

    @Test
    @DisplayName("死信：达到上限后该分区冻结，重放后按原顺序恢复")
    void deadLetterFreezesPartitionThenReplays() {
        append("D", "question:4");
        append("E", "question:4");
        failPlan.put("D", 99);

        for (int i = 0; i < 3; i++) {
            relay.relay();
            expireLease("D");
        }
        Integer attempts = jdbc.queryForObject(
                "SELECT attempts FROM outbox_event WHERE event_id = 'D'", Integer.class);
        assertThat(attempts).isEqualTo(3);
        assertThat(published("E")).isFalse();      // block 策略：同分区后续事件被冻结
        assertThat(relay.replayDeadLetters("question:4")).isEqualTo(1);

        failPlan.remove("D");
        relay.relay();   // D（分区头）
        relay.relay();   // E（D 投递后成为新头）
        assertThat(delivered).containsExactly("D", "E");
    }

    @Test
    @DisplayName("崩溃窗口：已分发但未标记 published 的行在租约到期后重投，仍不越序")
    void crashBetweenPublishAndMarkIsRedeliveredInOrder() {
        append("F", "question:5");
        append("G", "question:5");
        relay.relay();
        relay.relay();
        assertThat(delivered).containsExactly("F", "G");

        // 模拟崩溃回滚：F 实际分发过，但 published_at 没落库。
        jdbc.update("UPDATE outbox_event SET published_at = NULL WHERE event_id = 'F'");
        relay.relay();
        assertThat(delivered).containsExactly("F", "G", "F");   // 至少一次：F 重投
        assertThat(published("G")).isTrue();                    // 重投期间 G 保持已投递，不会被越过重来
    }

    /** 测试用最小事件：partition 决定分区，其余字段只为让 JSON 往返合法。 */
    record TestEvent(String eventId, Instant occurredAt, String partition) implements IntegrationEvent {
        @Override
        public String partitionKey() {
            return partition;
        }
    }
}
