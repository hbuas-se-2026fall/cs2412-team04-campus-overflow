package com.campusoverflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.campusoverflow.identity.application.AdminUserService;
import com.campusoverflow.identity.application.CourseService;
import com.campusoverflow.identity.application.CreateCourseCommand;
import com.campusoverflow.identity.application.CreateStaffCommand;
import com.campusoverflow.qa.application.command.AnswerCommandService;
import com.campusoverflow.qa.application.port.QuestionListCache;
import com.campusoverflow.qa.application.query.AuthorView;
import com.campusoverflow.qa.application.query.QuestionSummaryView;
import com.campusoverflow.qa.infrastructure.cache.RedisViewCounter;
import com.campusoverflow.reputation.application.BountyService;
import com.campusoverflow.shared.page.PageRequest;
import com.campusoverflow.shared.page.PageResult;
import com.campusoverflow.shared.security.Actor;
import com.campusoverflow.shared.security.Role;
import com.campusoverflow.shared.util.UtcTime;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * 端到端集成测试（质量场景 R-2 的验收）：注册 → 登录 → 提问 → 回答 → 采纳 → 声誉结算 → 搜索命中 → 收到通知。
 * 使用真实的 MySQL 8 与 Redis 7（Testcontainers），因此也验证了 Flyway 迁移、ngram 全文索引与发件箱中继。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@TestPropertySource(properties = {
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.session.SessionAutoConfiguration",
        "co.outbox.poll-interval-ms=200",
        // 避免定时 flush 在 Q-42 故障注入用例中途抢走 PENDING/FLUSHING
        "co.qa.view-flush-interval-ms=3600000",
        "spring.flyway.clean-disabled=false"
})
class CampusOverflowFlowIT {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>(DockerImageName.parse("mysql:8.0.39"))
            .withCommand("--character-set-server=utf8mb4", "--collation-server=utf8mb4_0900_ai_ci",
                    "--ngram-token-size=2");

    @Container
    @ServiceConnection(name = "redis")
    static GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
            .withExposedPorts(6379);

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AdminUserService adminUsers;

    @Autowired
    CourseService courses;

    @Autowired
    BountyService bounties;

    @Autowired
    AnswerCommandService answerCommands;

    @Autowired
    StringRedisTemplate redisTemplate;

    @Autowired
    RedisViewCounter viewCounter;

    @Autowired
    QuestionListCache listCache;

    @Autowired
    PlatformTransactionManager txManager;

    @Test
    void 提问到采纳的完整链路会异步结算声誉并更新搜索与通知() throws Exception {
        register("2026001", "测试小明", "it-ming@campus.edu.cn");
        long hongId = register("2026002", "测试小红", "it-hong@campus.edu.cn");
        MockHttpSession ming = login("2026001");
        MockHttpSession hong = login("2026002");

        long questionId = idOf(mvc.perform(post("/api/v1/questions").session(ming).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"跳表和红黑树在工程上如何取舍？",
                                 "body":"课程项目里需要一个有序结构，二者的实现复杂度和并发友好程度差别很大，应该怎么选？",
                                 "tags":["数据结构","跳表"]}
                                """))
                .andExpect(status().isCreated()).andReturn());

        long answerId = idOf(mvc.perform(post("/api/v1/questions/" + questionId + "/answers").session(hong).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"body":"并发场景优先跳表：它的插入删除只需局部指针操作，容易做成无锁结构；单线程内存场景红黑树更省内存。"}
                                """))
                .andExpect(status().isCreated()).andReturn());

        mvc.perform(put("/api/v1/questions/" + questionId + "/accepted-answer").session(ming).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answerId\":" + answerId + "}"))
                .andExpect(status().isNoContent());

        // 采纳后：回答者 +15 声誉（经发件箱异步结算）
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                mvc.perform(get("/api/v1/users/" + hongId + "/reputation"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.reputation").value(15))
                        .andExpect(jsonPath("$.badges[?(@.code=='FIRST_ACCEPTED')]").exists()));

        // 搜索投影：中文关键词可命中，且标记为已采纳
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                mvc.perform(get("/api/v1/search/questions").param("q", "跳表"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.items[0].id").value(questionId))
                        .andExpect(jsonPath("$.items[0].accepted").value(true)));

        // 通知中心：回答者收到“被采纳”通知
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                mvc.perform(get("/api/v1/notifications").session(hong))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.items[?(@.type=='ANSWER_ACCEPTED')]").exists()));
    }

    @Test
    void P5迁移在真实MySQL生效且并发投票串行化() throws Exception {
        // H09：确认 P5 新增的 VoteAward 表与通知 link 索引随 Flyway 真正落到 MySQL。
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.tables
                WHERE table_schema = DATABASE() AND table_name = 'rep_vote_award'
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.statistics
                WHERE table_schema = DATABASE() AND table_name = 'dis_notification'
                  AND index_name = 'idx_notification_link'
                """, Integer.class)).isEqualTo(1);

        register("2026010", "并发作者", "it-author@campus.edu.cn");
        register("2026011", "并发回答者", "it-answerer@campus.edu.cn");
        register("2026012", "并发投票甲", "it-voter-a@campus.edu.cn");
        register("2026013", "并发投票乙", "it-voter-b@campus.edu.cn");
        MockHttpSession author = login("2026010");
        MockHttpSession answerer = login("2026011");
        MockHttpSession voterA = login("2026012");
        MockHttpSession voterB = login("2026013");

        long questionId = idOf(mvc.perform(post("/api/v1/questions").session(author).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"并发投票是否只会落一条记录？",
                                 "body":"两个用户同时给同一条回答投票时，问题行锁应该让两个请求串行化，而不是一个 409。",
                                 "tags":["并发","投票","测试"]}
                                """))
                .andExpect(status().isCreated()).andReturn());

        long answerId = idOf(mvc.perform(post("/api/v1/questions/" + questionId + "/answers").session(answerer).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"body\":\"用真实 MySQL + 两个独立会话并发投赞成票，最后应看到 2 条投票、score=2。\"}"))
                .andExpect(status().isCreated()).andReturn());

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        try {
            Future<Integer> first = pool.submit(castVote(voterA, answerId, ready, go));
            Future<Integer> second = pool.submit(castVote(voterB, answerId, ready, go));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            assertThat(first.get(10, TimeUnit.SECONDS)).isEqualTo(200);
            assertThat(second.get(10, TimeUnit.SECONDS)).isEqualTo(200);
        } finally {
            pool.shutdownNow();
        }

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM qa_vote WHERE target_type = 'ANSWER' AND target_id = ?",
                Integer.class, answerId)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT score FROM qa_answer WHERE id = ?", Integer.class, answerId))
                .isEqualTo(2);
    }

    private Callable<Integer> castVote(MockHttpSession session, long answerId, CountDownLatch ready, CountDownLatch go) {
        return () -> {
            ready.countDown();
            if (!go.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("并发投票未同时开始");
            }
            return mvc.perform(put("/api/v1/votes").session(session).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"targetType\":\"ANSWER\",\"targetId\":" + answerId + ",\"value\":1}"))
                    .andReturn().getResponse().getStatus();
        };
    }

    @Test
    void 不能给自己的内容投票() throws Exception {
        register("2026003", "测试小刚", "it-gang@campus.edu.cn");
        MockHttpSession gang = login("2026003");
        long questionId = idOf(mvc.perform(post("/api/v1/questions").session(gang).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"为什么哈希表的负载因子一般取 0.75？",
                                 "body":"JDK HashMap 默认负载因子是 0.75，这个取值是怎么权衡空间与冲突概率得到的？",
                                 "tags":["数据结构"]}
                                """))
                .andExpect(status().isCreated()).andReturn());

        mvc.perform(put("/api/v1/votes").session(gang).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"QUESTION\",\"targetId\":" + questionId + ",\"value\":1}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("QA-1015"));
    }

    @Test
    void 未登录不能提问且缺少CSRF令牌会被拒绝() throws Exception {
        mvc.perform(post("/api/v1/questions").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"未登录的提问测试标题\",\"body\":\"这是一段足够长的正文用于通过参数校验。\",\"tags\":[\"测试\"]}"))
                .andExpect(status().isUnauthorized());

        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"2026001\",\"password\":\"Campus2026\"}"))
                .andExpect(status().isForbidden());
    }


    @Test
    void 大小写变体登录后禁用账号旧会话立即失效且不能重新登录() throws Exception {
        long id = register("ITCase01", "大小写测试", "it-case@campus.edu.cn");
        MockHttpSession session = login("itcase01"); // 与存储的 ITCase01 大小写不同，DB 排序规则视为同一账号
        mvc.perform(get("/api/v1/auth/me").session(session)).andExpect(status().isOk());

        jdbc.update("UPDATE id_user SET status = 'DISABLED' WHERE id = ?", id);

        mvc.perform(get("/api/v1/auth/me").session(session)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH-401"));
        mvc.perform(post("/api/v1/questions").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"禁用后不应还能提问的标题\",\"body\":\"这段正文足够长，用于验证被禁用账号的旧会话不能继续写接口。\",\"tags\":[\"测试\"]}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"itcase01\",\"password\":\"Campus2026\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH-401"))
                .andExpect(jsonPath("$.detail").value("账号已被禁用"));
    }

    @Test
    void 同一用户并发投同一回答只保留一条投票与一条实际入账() throws Exception {
        register("2026021", "同号并发作者", "it-author2@campus.edu.cn");
        register("2026022", "同号并发答主", "it-answerer2@campus.edu.cn");
        long voterId = register("2026023", "同号并发投票者", "it-voter2@campus.edu.cn");
        MockHttpSession author = login("2026021");
        MockHttpSession answerer = login("2026022");
        MockHttpSession voterA = login("2026023");
        MockHttpSession voterB = login("2026023");

        long questionId = idOf(mvc.perform(post("/api/v1/questions").session(author).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"同一用户并发投票会不会重复入账？",
                                 "body":"同一账号两个会话同时给同一回答投赞成票，唯一键与问题行锁应保证只保留一条记录。",
                                 "tags":["并发","投票","测试"]}
                                """))
                .andExpect(status().isCreated()).andReturn());

        long answerId = idOf(mvc.perform(post("/api/v1/questions/" + questionId + "/answers").session(answerer).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"body\":\"用两个同账号会话并发首票，最后应只有一条 qa_vote 与一条 rep_vote_award。\"}"))
                .andExpect(status().isCreated()).andReturn());

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        try {
            Future<Integer> first = pool.submit(castVote(voterA, answerId, ready, go));
            Future<Integer> second = pool.submit(castVote(voterB, answerId, ready, go));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            assertThat(first.get(10, TimeUnit.SECONDS)).isEqualTo(200);
            assertThat(second.get(10, TimeUnit.SECONDS)).isEqualTo(200);
        } finally {
            pool.shutdownNow();
        }

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM qa_vote WHERE target_type = 'ANSWER' AND target_id = ?",
                Integer.class, answerId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT score FROM qa_answer WHERE id = ?", Integer.class, answerId))
                .isEqualTo(1);
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            assertThat(jdbc.queryForObject("""
                    SELECT COUNT(*) FROM rep_vote_award
                    WHERE voter_id = ? AND target_type = 'ANSWER' AND target_id = ?
                    """, Integer.class, voterId, answerId)).isEqualTo(1);
            assertThat(jdbc.queryForObject("""
                    SELECT applied_delta FROM rep_vote_award
                    WHERE voter_id = ? AND target_type = 'ANSWER' AND target_id = ?
                    """, Integer.class, voterId, answerId)).isEqualTo(10);
        });

        // 改投反对：按实际入账值回滚，而不是按票面 10 回滚。
        mvc.perform(put("/api/v1/votes").session(voterA).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"ANSWER\",\"targetId\":" + answerId + ",\"value\":-1}"))
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT score FROM qa_answer WHERE id = ?", Integer.class, answerId))
                .isEqualTo(-1);
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                assertThat(jdbc.queryForObject("""
                        SELECT applied_delta FROM rep_vote_award
                        WHERE voter_id = ? AND target_type = 'ANSWER' AND target_id = ?
                        """, Integer.class, voterId, answerId)).isEqualTo(-2));

        // 撤销投票：实际入账值回到 0，不能留下幽灵票或重复扣分。
        mvc.perform(put("/api/v1/votes").session(voterA).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"ANSWER\",\"targetId\":" + answerId + ",\"value\":0}"))
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT score FROM qa_answer WHERE id = ?", Integer.class, answerId))
                .isZero();
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                assertThat(jdbc.queryForObject("""
                        SELECT applied_delta FROM rep_vote_award
                        WHERE voter_id = ? AND target_type = 'ANSWER' AND target_id = ?
                        """, Integer.class, voterId, answerId)).isZero());
    }

    @Test
    void 并发回复与删除顶层评论不会留下孤儿回复() throws Exception {
        register("2026031", "评论作者甲", "it-comment-author@campus.edu.cn");
        register("2026032", "评论回复者", "it-comment-replier@campus.edu.cn");
        MockHttpSession author = login("2026031");
        MockHttpSession replier = login("2026032");

        long questionId = idOf(mvc.perform(post("/api/v1/questions").session(author).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"删除顶层评论时并发回复应如何处理？",
                                 "body":"评论树要求删除顶层评论级联删除回复；并发回复不能留下孤儿节点。",
                                 "tags":["评论","并发","测试"]}
                                """))
                .andExpect(status().isCreated()).andReturn());
        long answerId = idOf(mvc.perform(post("/api/v1/questions/" + questionId + "/answers").session(author).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"body\":\"这条回答用于挂评论与回复。\"}"))
                .andExpect(status().isCreated()).andReturn());

        long commentId = idOf(mvc.perform(post("/api/v1/comments").session(author).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"ANSWER\",\"targetId\":" + answerId + ",\"body\":\"顶层评论\"}"))
                .andExpect(status().isCreated()).andReturn());

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        try {
            Callable<Integer> deleteComment = () -> {
                ready.countDown();
                if (!go.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("并发删除未开始");
                return mvc.perform(delete("/api/v1/comments/" + commentId).session(author).with(csrf()))
                        .andReturn().getResponse().getStatus();
            };
            Callable<Integer> replyComment = () -> {
                ready.countDown();
                if (!go.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("并发回复未开始");
                return mvc.perform(post("/api/v1/comments").session(replier).with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"targetType\":\"ANSWER\",\"targetId\":" + answerId
                                        + ",\"parentId\":" + commentId + ",\"body\":\"并发回复\"}"))
                        .andReturn().getResponse().getStatus();
            };
            Future<Integer> deleted = pool.submit(deleteComment);
            Future<Integer> replied = pool.submit(replyComment);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            assertThat(deleted.get(10, TimeUnit.SECONDS)).isEqualTo(204);
            assertThat(replied.get(10, TimeUnit.SECONDS)).isIn(201, 404, 409, 422);
        } finally {
            pool.shutdownNow();
        }

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM qa_comment WHERE parent_id = ?", Integer.class, commentId)).isZero();
    }

    @Test
    void 热门标签按课程可见范围过滤且匿名只看公开标签() throws Exception {
        long memberId = register("2026041", "标签成员", "it-tag-member@campus.edu.cn");
        register("2026042", "标签路人", "it-tag-outsider@campus.edu.cn");
        MockHttpSession member = login("2026041");
        MockHttpSession outsider = login("2026042");

        long publicQuestionId = idOf(mvc.perform(post("/api/v1/questions").session(member).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"公开标签应该对匿名访客可见吗？",
                                 "body":"公开问题没有课程归属，它的标签应该出现在匿名热门标签里。",
                                 "tags":["公开标签2001"]}
                                """))
                .andExpect(status().isCreated()).andReturn());
        assertThat(publicQuestionId).isPositive();

        jdbc.update("""
                INSERT INTO id_course (code, name, term, teacher_id, created_at)
                VALUES ('TAG2001', '标签可见性测试课', '2026-秋', ?, NOW(6))
                """, memberId);
        Long courseId = jdbc.queryForObject(
                "SELECT id FROM id_course WHERE code = 'TAG2001' AND term = '2026-秋'", Long.class);
        jdbc.update("""
                INSERT INTO id_course_member (course_id, user_id, role, joined_at)
                VALUES (?, ?, 'STUDENT', NOW(6))
                """, courseId, memberId);

        mvc.perform(post("/api/v1/questions").session(member).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"courseId":%d,"title":"课程标签不应该出现在匿名热门标签里",
                                 "body":"课程问题只有课程成员可见，它的标签也必须按 viewer 的课程范围过滤。",
                                 "tags":["课程标签2001"]}
                                """.formatted(courseId)))
                .andExpect(status().isCreated());

        // 匿名：公开标签可见，课程标签不可见
        mvc.perform(get("/api/v1/tags/popular"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name=='公开标签2001')]").isNotEmpty())
                .andExpect(jsonPath("$[?(@.name=='课程标签2001')]").isEmpty());

        // 非成员：同样只能看到公开标签
        mvc.perform(get("/api/v1/tags/popular").session(outsider))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name=='公开标签2001')]").isNotEmpty())
                .andExpect(jsonPath("$[?(@.name=='课程标签2001')]").isEmpty());

        // 课程成员：公开 + 自己课程标签
        mvc.perform(get("/api/v1/tags/popular").session(member))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name=='公开标签2001')]").isNotEmpty())
                .andExpect(jsonPath("$[?(@.name=='课程标签2001')]").isNotEmpty());
    }

    /**
     * Q-25 / #263：删除已采纳回答与并发编辑共用问题行锁。
     * 删除先进入锁队列时必须先提交；编辑拿到锁后按已删除返回 404，不能把回答复活，
     * 同时 answer_count 只能减一次、accepted_answer_id 必须释放。
     */
    @Test
    void Q25删除已采纳回答与并发编辑在真实MySQL上串行化且计数不回涨() throws Exception {
        long teacherId = createTeacher("it263teacher", "IT263教师", "it263teacher@campus.edu.cn");
        long courseId = createCourse(teacherId, "IT263教师", "IT263");
        register("it263asker", "IT263提问者", "it263asker@campus.edu.cn");
        register("it263answerer", "IT263回答者", "it263answerer@campus.edu.cn");
        MockHttpSession teacher = login("it263teacher");
        MockHttpSession asker = login("it263asker");
        MockHttpSession answerer = login("it263answerer");
        join(asker, courseId);
        join(answerer, courseId);

        long questionId = ask(asker, courseId, "删除已采纳回答时并发编辑会不会复活？",
                "这条问题用于验证删除已采纳回答与并发编辑在真实 MySQL 上按问题行锁串行化。",
                "并发", "删除", "回答");
        long answerId = answer(answerer, questionId, "这条回答会先被采纳，然后再与编辑请求并发删除。");
        accept(asker, questionId, answerId);

        assertThat(jdbc.queryForObject("SELECT answer_count FROM qa_question WHERE id = ?",
                Integer.class, questionId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT accepted_answer_id FROM qa_question WHERE id = ?",
                Long.class, questionId)).isEqualTo(answerId);

        TransactionTemplate tx = new TransactionTemplate(txManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        ExecutorService pool = Executors.newFixedThreadPool(3);
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try {
            Future<?> holder = pool.submit(() -> tx.executeWithoutResult(status -> {
                // 先由测试线程占住问题行，确保删除请求一定排到编辑请求前面。
                jdbc.queryForObject("SELECT id FROM qa_question WHERE id = ? FOR UPDATE", Long.class, questionId);
                locked.countDown();
                try {
                    release.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
            assertThat(locked.await(5, TimeUnit.SECONDS)).isTrue();

            Future<Integer> deleted = pool.submit(() -> mvc.perform(delete("/api/v1/answers/" + answerId)
                            .session(teacher).with(csrf()))
                    .andReturn().getResponse().getStatus());
            Thread.sleep(300);
            Future<Integer> edited = pool.submit(() -> mvc.perform(put("/api/v1/answers/" + answerId)
                            .session(answerer).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"body\":\"并发编辑把正文改成足够长的新内容，但回答已经被删除，不应复活。\"}"))
                    .andReturn().getResponse().getStatus());
            Thread.sleep(300);
            release.countDown();

            assertThat(deleted.get(10, TimeUnit.SECONDS)).isEqualTo(204);
            // 两个请求谁先拿到锁由 InnoDB 队列决定：编辑可能 404，也可能先成功再被删除。
            // 真正的不变量是“事务结束后回答仍然处于删除状态”，不能被编辑复活。
            assertThat(edited.get(10, TimeUnit.SECONDS)).isIn(204, 404);
            holder.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(jdbc.queryForObject("SELECT answer_count FROM qa_question WHERE id = ?",
                Integer.class, questionId)).isZero();
        assertThat(jdbc.queryForObject("SELECT accepted_answer_id FROM qa_question WHERE id = ?",
                Long.class, questionId)).isNull();
        assertThat(jdbc.queryForObject("SELECT deleted_at FROM qa_answer WHERE id = ?",
                java.sql.Timestamp.class, answerId)).isNotNull();
    }

    /**
     * Q-53 / #264：每日上限按实际入账值回滚。
     * 目标用户先预置 195 点“今日被投票”流水；两个并发赞中只有一个能实际入账 +5。
     * 之后改踩只能扣实际入账的 5 分，不能按票面 10 分扣；反复切换也不能继续刷正向分。
     */
    @Test
    void Q53投票日上限截断与撤销在真实MySQL上按实际入账回滚() throws Exception {
        register("it264author", "IT264作者", "it264author@campus.edu.cn");
        long targetId = register("it264target", "IT264目标", "it264target@campus.edu.cn");
        long voterAId = register("it264voter1", "IT264投票甲", "it264voter1@campus.edu.cn");
        long voterBId = register("it264voter2", "IT264投票乙", "it264voter2@campus.edu.cn");
        MockHttpSession author = login("it264author");
        MockHttpSession target = login("it264target");
        MockHttpSession voterA = login("it264voter1");
        MockHttpSession voterB = login("it264voter2");

        // 先等注册事件开出账户，再预置“今日已获得 195 点投票正向分”。
        await().atMost(Duration.ofSeconds(20))
                .ignoreException(EmptyResultDataAccessException.class)
                .untilAsserted(() ->
                assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM rep_account WHERE user_id = ?",
                        Integer.class, targetId)).isEqualTo(1));
        jdbc.update("UPDATE rep_account SET reputation = 195 WHERE user_id = ?", targetId);
        jdbc.update("""
                INSERT INTO rep_ledger (user_id, event_id, reason, delta, ref_type, ref_id, created_at)
                VALUES (?, ?, 'ANSWER_VOTE', 195, 'ANSWER', 999999, UTC_TIMESTAMP(6))
                """, targetId, "it264-seed-" + targetId);

        long questionId = ask(author, null, "投票每日上限如何按实际入账回滚？",
                "这条公开问题用于验证被每日上限截断的赞在改踩、撤销时只回滚实际入账值。",
                "并发", "投票上限", "测试");
        long answerA = answer(target, questionId, "目标用户的第一条回答，用于并发赞与改踩。");
        long answerB = answer(target, questionId, "目标用户的第二条回答，用于并发赞触及每日上限。");

        concurrentVotes(voterA, answerA, voterB, answerB, 1);

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            assertThat(reputationOrSentinel(targetId)).isEqualTo(200);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM rep_vote_award WHERE target_user_id = ?",
                    Integer.class, targetId)).isEqualTo(2);
            assertThat(jdbc.queryForObject("SELECT SUM(applied_delta) FROM rep_vote_award WHERE target_user_id = ?",
                    Integer.class, targetId)).isEqualTo(5);
        });

        // 并发赞谁拿到 +5 由账户行锁决定，不假设一定是 voterA；按实际入账值找出被截断的那一票。
        // 投影写入是异步的，这里必须等两行都出现（appliedDelta 查不到返回 null，await 可重试）。
        int[] applied = new int[2];
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            Integer a = appliedDelta(voterAId, answerA);
            Integer b = appliedDelta(voterBId, answerB);
            assertThat(a).isNotNull();
            assertThat(b).isNotNull();
            applied[0] = a;
            applied[1] = b;
            assertThat(Math.max(a, b)).isEqualTo(5);
            assertThat(Math.min(a, b)).isZero();
        });
        int appliedA = applied[0];
        int appliedB = applied[1];
        MockHttpSession cappedVoter = appliedA == 5 ? voterA : voterB;
        MockHttpSession otherVoter = appliedA == 5 ? voterB : voterA;
        long cappedVoterId = appliedA == 5 ? voterAId : voterBId;
        long cappedAnswer = appliedA == 5 ? answerA : answerB;
        long otherAnswer = appliedA == 5 ? answerB : answerA;

        // 直接改踩：只回滚实际入账的 +5 与 -2 的差，不能按票面 +10 扣成 188。
        assertThat(vote(cappedVoter, cappedAnswer, -1)).isEqualTo(200);
        await().atMost(Duration.ofSeconds(20))
                .ignoreException(EmptyResultDataAccessException.class)
                .untilAsserted(() -> {
            assertThat(appliedDelta(cappedVoterId, cappedAnswer)).isEqualTo(-2);
            assertThat(reputationOrSentinel(targetId)).isEqualTo(193);
        });

        // 再改赞：当日 200 点正向额度已经用满，本次实际入账为 0，不能继续加到 203。
        assertThat(vote(cappedVoter, cappedAnswer, 1)).isEqualTo(200);
        await().atMost(Duration.ofSeconds(20))
                .ignoreException(EmptyResultDataAccessException.class)
                .untilAsserted(() -> {
            assertThat(appliedDelta(cappedVoterId, cappedAnswer)).isZero();
            assertThat(reputationOrSentinel(targetId)).isEqualTo(195);
        });

        // 反复“踩→赞”只在 193 与 195 之间摆动，不会把声誉刷成负数，也不会突破 200。
        for (int i = 0; i < 3; i++) {
            assertThat(vote(cappedVoter, cappedAnswer, -1)).isEqualTo(200);
            await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                    assertThat(reputationOrSentinel(targetId)).isEqualTo(193));
            assertThat(vote(cappedVoter, cappedAnswer, 1)).isEqualTo(200);
            await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                    assertThat(reputationOrSentinel(targetId)).isEqualTo(195));
        }

        assertThat(vote(cappedVoter, cappedAnswer, 0)).isEqualTo(200);
        assertThat(vote(otherVoter, otherAnswer, 0)).isEqualTo(200);
        await().atMost(Duration.ofSeconds(20))
                .ignoreException(EmptyResultDataAccessException.class)
                .untilAsserted(() -> {
            assertThat(jdbc.queryForObject("""
                    SELECT COUNT(*) FROM rep_vote_award
                    WHERE target_user_id = ? AND applied_delta <> 0
                    """, Integer.class, targetId)).isZero();
            assertThat(reputationOrSentinel(targetId)).isEqualTo(195);
        });
    }

    /**
     * Q-57 / #265：到期退款与在途采纳共用问题行锁。
     * 先让采纳请求占住问题行，再触发到期任务；到期任务必须等采纳提交后看到可见采纳，
     * 放弃退款，让 AnswerAccepted 事件把悬赏正常结算给回答者。
     */
    @Test
    void Q57到期退款与在途采纳在真实MySQL上按问题行锁串行化() throws Exception {
        long teacherId = createTeacher("it265teacher", "IT265教师", "it265teacher@campus.edu.cn");
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                assertThat(jdbc.queryForObject("SELECT COALESCE(MAX(available_points), 0) FROM rep_account WHERE user_id = ?",
                        Integer.class, teacherId)).isGreaterThanOrEqualTo(1000));
        long courseId = createCourse(teacherId, "IT265教师", "IT265");
        long askerId = register("it265asker", "IT265提问者", "it265asker@campus.edu.cn");
        long answererId = register("it265answerer", "IT265回答者", "it265answerer@campus.edu.cn");
        MockHttpSession teacher = login("it265teacher");
        MockHttpSession asker = login("it265asker");
        MockHttpSession answerer = login("it265answerer");
        join(asker, courseId);
        join(answerer, courseId);

        long questionId = ask(asker, courseId, "悬赏到期退款与在途采纳如何串行化？",
                "这条问题用于验证到期退款与在途采纳共用问题行锁，不会把应发给回答者的悬赏提前退掉。",
                "悬赏", "并发", "测试");
        long answerId = answer(answerer, questionId, "这条回答会在悬赏到期的同时被采纳，用于验证结算优先。");
        long bountyId = idOf(mvc.perform(post("/api/v1/questions/" + questionId + "/bounty")
                        .session(teacher).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"points\":50,\"days\":1}"))
                .andExpect(status().isCreated()).andReturn());

        // 采纳必须发生在到期之前，到期任务才可能在“事件还没消费”时误退款。
        // 先把到期时间设到 3 秒后，在途采纳完成后等它真正到期，再触发 expireDue。
        jdbc.update("UPDATE rep_bounty SET expires_at = UTC_TIMESTAMP(6) + INTERVAL 3 SECOND WHERE id = ?",
                bountyId);
        assertThat(jdbc.queryForObject("SELECT status FROM rep_bounty WHERE id = ?", String.class, bountyId))
                .isEqualTo("OPEN");

        TransactionTemplate tx = new TransactionTemplate(txManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch acceptedInside = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try {
            // 在未提交事务里真实执行 accept：拿到问题行锁后停住，模拟“采纳在途”。
            Future<?> acceptTx = pool.submit(() -> tx.executeWithoutResult(status -> {
                answerCommands.accept(new Actor(askerId, "IT265提问者", Role.STUDENT), questionId, answerId);
                acceptedInside.countDown();
                try {
                    release.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
            assertThat(acceptedInside.await(5, TimeUnit.SECONDS)).isTrue();

            // 采纳已在未提交事务中完成；现在等悬赏真正到期，再让到期任务进来抢问题行锁。
            await().atMost(Duration.ofSeconds(10))
                    .ignoreException(EmptyResultDataAccessException.class)
                    .untilAsserted(() ->
                    assertThat(jdbc.queryForObject(
                            "SELECT expires_at <= UTC_TIMESTAMP(6) FROM rep_bounty WHERE id = ?",
                            Boolean.class, bountyId)).isTrue());

            Future<Integer> expired = pool.submit(bounties::expireDue);
            Thread.sleep(300);
            release.countDown();

            assertThat(expired.get(10, TimeUnit.SECONDS)).isZero();
            acceptTx.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        await().atMost(Duration.ofSeconds(20))
                .ignoreException(EmptyResultDataAccessException.class)
                .untilAsserted(() -> {
            assertThat(jdbc.queryForObject("SELECT status FROM rep_bounty WHERE id = ?",
                    String.class, bountyId)).isEqualTo("AWARDED");
            assertThat(jdbc.queryForObject("SELECT winner_id FROM rep_bounty WHERE id = ?",
                    Long.class, bountyId)).isEqualTo(answererId);
            assertThat(jdbc.queryForObject("SELECT answer_id FROM rep_bounty WHERE id = ?",
                    Long.class, bountyId)).isEqualTo(answerId);
        });
        assertThat(jdbc.queryForObject("SELECT frozen_points FROM rep_account WHERE user_id = ?",
                Integer.class, teacherId)).isZero();
    }

    /**
     * Q-33 / #282：悬赏发起人账户缺失时，REQUIRES_NEW 子事务失败不能回滚采纳 +15。
     */
    @Test
    void Q33悬赏发起人账户缺失时采纳加15不回滚() throws Exception {
        long teacherId = createTeacher("it282teacher", "IT282教师", "it282teacher@campus.edu.cn");
        await().atMost(Duration.ofSeconds(20))
                .ignoreException(EmptyResultDataAccessException.class)
                .untilAsserted(() ->
                assertThat(jdbc.queryForObject("SELECT available_points FROM rep_account WHERE user_id = ?",
                        Integer.class, teacherId)).isGreaterThanOrEqualTo(1000));
        long courseId = createCourse(teacherId, "IT282教师", "IT282");
        register("it282asker", "IT282提问者", "it282asker@campus.edu.cn");
        long answererId = register("it282answerer", "IT282回答者", "it282answerer@campus.edu.cn");
        MockHttpSession teacher = login("it282teacher");
        MockHttpSession asker = login("it282asker");
        MockHttpSession answerer = login("it282answerer");
        join(asker, courseId);
        join(answerer, courseId);

        long questionId = ask(asker, courseId, "悬赏发起人账户缺失时采纳还会加分吗？",
                "这条问题用于验证悬赏子事务失败时，采纳回答的十五点声誉仍然提交，不会整体回滚。",
                "悬赏", "采纳", "测试");
        long answerId = answer(answerer, questionId, "这条回答会被采纳，但悬赏发起人账户随后被人为删除。");
        long bountyId = openBounty(teacher, questionId, 50);

        jdbc.update("DELETE FROM rep_account WHERE user_id = ?", teacherId);
        assertThat(accept(asker, questionId, answerId)).isEqualTo(204);

        await().atMost(Duration.ofSeconds(20))
                .ignoreException(EmptyResultDataAccessException.class)
                .untilAsserted(() -> {
                    assertThat(jdbc.queryForObject("SELECT reputation FROM rep_account WHERE user_id = ?",
                            Integer.class, answererId)).isEqualTo(15);
                    assertThat(jdbc.queryForObject("""
                            SELECT COUNT(*) FROM rep_ledger
                            WHERE user_id = ? AND reason = 'ANSWER_ACCEPTED'
                            """, Integer.class, answererId)).isEqualTo(1);
                });
        assertThat(jdbc.queryForObject("SELECT status FROM rep_bounty WHERE id = ?", String.class, bountyId))
                .isEqualTo("OPEN");
    }

    /**
     * Q-59 / #287：采纳事件先结算悬赏再记 +15，真实 MySQL 下两条流水各只出现一次。
     */
    @Test
    void Q59悬赏结算与采纳加分各只记一次() throws Exception {
        long teacherId = createTeacher("it287teacher", "IT287教师", "it287teacher@campus.edu.cn");
        await().atMost(Duration.ofSeconds(20))
                .ignoreException(EmptyResultDataAccessException.class)
                .untilAsserted(() ->
                assertThat(jdbc.queryForObject("SELECT available_points FROM rep_account WHERE user_id = ?",
                        Integer.class, teacherId)).isGreaterThanOrEqualTo(1000));
        long courseId = createCourse(teacherId, "IT287教师", "IT287");
        register("it287asker", "IT287提问者", "it287asker@campus.edu.cn");
        long answererId = register("it287answerer", "IT287回答者", "it287answerer@campus.edu.cn");
        MockHttpSession teacher = login("it287teacher");
        MockHttpSession asker = login("it287asker");
        MockHttpSession answerer = login("it287answerer");
        join(asker, courseId);
        join(answerer, courseId);

        long questionId = ask(asker, courseId, "悬赏结算和采纳加分会不会重复记流水？",
                "这条问题用于验证采纳事件先结算悬赏、再记采纳加十五，两个流水各只出现一次。",
                "悬赏", "采纳", "流水");
        long answerId = answer(answerer, questionId, "这条回答会同时触发悬赏结算与采纳加分。");
        long bountyId = openBounty(teacher, questionId, 50);
        assertThat(accept(asker, questionId, answerId)).isEqualTo(204);

        await().atMost(Duration.ofSeconds(20))
                .ignoreException(EmptyResultDataAccessException.class)
                .untilAsserted(() -> {
                    assertThat(jdbc.queryForObject("SELECT reputation FROM rep_account WHERE user_id = ?",
                            Integer.class, answererId)).isEqualTo(65);
                    assertThat(jdbc.queryForObject("SELECT status FROM rep_bounty WHERE id = ?",
                            String.class, bountyId)).isEqualTo("AWARDED");
                    assertThat(jdbc.queryForObject("""
                            SELECT COUNT(*) FROM rep_ledger
                            WHERE user_id = ? AND reason = 'ANSWER_ACCEPTED'
                            """, Integer.class, answererId)).isEqualTo(1);
                    assertThat(jdbc.queryForObject("""
                            SELECT COUNT(*) FROM rep_ledger
                            WHERE user_id = ? AND reason = 'BOUNTY_AWARDED'
                            """, Integer.class, answererId)).isEqualTo(1);
                });
    }

    /**
     * Q-35 / #283：投票请求在回答删除事务提交后才拿到问题锁，不能给已删除回答计分。
     */
    @Test
    void Q35投票与回答删除交错时不会给已删回答计分() throws Exception {
        register("it283author", "IT283作者", "it283author@campus.edu.cn");
        long answererId = register("it283answerer", "IT283回答者", "it283answerer@campus.edu.cn");
        register("it283voter", "IT283投票者", "it283voter@campus.edu.cn");
        MockHttpSession author = login("it283author");
        MockHttpSession answerer = login("it283answerer");
        MockHttpSession voter = login("it283voter");

        long questionId = ask(author, null, "投票和删除回答交错时应该以哪个状态为准？",
                "这条公开问题用于验证投票请求在回答删除提交之后拿到问题锁时，不能读取旧回答快照。",
                "并发", "投票", "删除");
        long answerId = answer(answerer, questionId, "这条回答会在投票请求在途时被作者删除。");

        TransactionTemplate tx = new TransactionTemplate(txManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch deletedInside = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try {
            Future<?> deleteTx = pool.submit(() -> tx.executeWithoutResult(status -> {
                answerCommands.delete(new Actor(answererId, "IT283回答者", Role.STUDENT), answerId);
                deletedInside.countDown();
                try {
                    release.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
            assertThat(deletedInside.await(5, TimeUnit.SECONDS)).isTrue();

            Future<Integer> voteStatus = pool.submit(() -> vote(voter, answerId, 1));
            Thread.sleep(300);
            release.countDown();

            assertThat(voteStatus.get(10, TimeUnit.SECONDS)).isIn(404, 422);
            deleteTx.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(jdbc.queryForObject("SELECT deleted_at FROM qa_answer WHERE id = ?",
                java.sql.Timestamp.class, answerId)).isNotNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM qa_vote WHERE target_type = 'ANSWER' AND target_id = ?",
                Integer.class, answerId)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM rep_vote_award WHERE target_type = 'ANSWER' AND target_id = ?",
                Integer.class, answerId)).isZero();
        assertThat(jdbc.queryForObject("SELECT score FROM qa_answer WHERE id = ?", Integer.class, answerId))
                .isZero();
    }

    /**
     * Q-42 / #284：失败批次合并与“已应用但未清理”批次的故障注入。
     */
    @Test
    void Q42失败批次合并与已应用标记在真实Redis上不重复计数() throws Exception {
        register("it284author", "IT284作者", "it284author@campus.edu.cn");
        MockHttpSession author = login("it284author");
        long questionId = ask(author, null, "浏览量失败批次重放会不会重复计数？",
                "这条公开问题用于验证浏览量失败批次合并回 PENDING 后只落库一次，已应用批次不会被回灌。",
                "浏览量", "故障注入", "测试");

        String pending = "qa:views:pending";
        String flushing = pending + ":flushing";
        String batchField = "__batch_id";
        redisTemplate.delete(pending);
        redisTemplate.delete(flushing);

        // 模拟上一轮 DB 落库失败后留下的 FLUSHING 批次。
        redisTemplate.opsForHash().put(flushing, String.valueOf(questionId), "3");
        redisTemplate.opsForHash().put(flushing, batchField, "it-q42-failed-" + questionId);
        viewCounter.flush();

        assertThat(jdbc.queryForObject("SELECT view_count FROM qa_question WHERE id = ?",
                Integer.class, questionId)).isEqualTo(3);
        assertThat(Boolean.TRUE.equals(redisTemplate.hasKey(flushing))).isFalse();

        // 模拟 DB 已提交、但 Redis 尚未删除 FLUSHING 的批次：只能丢弃，不能再次回灌。
        String appliedBatch = "it-q42-applied-" + questionId;
        redisTemplate.opsForHash().put(flushing, String.valueOf(questionId), "4");
        redisTemplate.opsForHash().put(flushing, batchField, appliedBatch);
        jdbc.update("INSERT INTO qa_view_batch (batch_id, applied_at) VALUES (?, NOW(6))", appliedBatch);
        viewCounter.flush();

        assertThat(jdbc.queryForObject("SELECT view_count FROM qa_question WHERE id = ?",
                Integer.class, questionId)).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM qa_view_batch WHERE batch_id = ?",
                Integer.class, appliedBatch)).isEqualTo(1);
        assertThat(Boolean.TRUE.equals(redisTemplate.hasKey(flushing))).isFalse();

        redisTemplate.delete(pending);
        redisTemplate.delete(flushing);
    }

    /**
     * Q-45 / #285：不同标签输入顺序的并发问题创建不能死锁，计数必须一致。
     */
    @Test
    void Q45不同标签顺序并发创建问题不会死锁() throws Exception {
        register("it285author1", "IT285作者一", "it285author1@campus.edu.cn");
        register("it285author2", "IT285作者二", "it285author2@campus.edu.cn");
        MockHttpSession author1 = login("it285author1");
        MockHttpSession author2 = login("it285author2");

        for (int i = 0; i < 5; i++) {
            final int iteration = i;
            String tagA = "q45t" + i + "a";
            String tagB = "q45t" + i + "b";
            String tagC = "q45t" + i + "c";
            ExecutorService pool = Executors.newFixedThreadPool(2);
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch go = new CountDownLatch(1);
            try {
                Future<Integer> first = pool.submit(() -> {
                    ready.countDown();
                    if (!go.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("并发标签创建未同时开始");
                    }
                    return postQuestion(author1, "不同标签顺序并发创建问题一 " + iteration,
                            "这条公开问题用于验证标签计数按名称排序后并发创建不会死锁。", tagA, tagB, tagC);
                });
                Future<Integer> second = pool.submit(() -> {
                    ready.countDown();
                    if (!go.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("并发标签创建未同时开始");
                    }
                    return postQuestion(author2, "不同标签顺序并发创建问题二 " + iteration,
                            "这条公开问题用于验证标签计数按名称排序后并发创建不会死锁。", tagC, tagB, tagA);
                });
                assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
                go.countDown();
                assertThat(first.get(10, TimeUnit.SECONDS)).isEqualTo(201);
                assertThat(second.get(10, TimeUnit.SECONDS)).isEqualTo(201);
            } finally {
                pool.shutdownNow();
            }
            for (String tag : List.of(tagA, tagB, tagC)) {
                assertThat(jdbc.queryForObject("SELECT question_count FROM qa_tag WHERE name = ?",
                        Integer.class, tag)).isEqualTo(2);
            }
        }
    }

    /**
     * Q-56 / #286：旧代际的列表结果不能写进失效后的新代际缓存。
     * 用真实 Redis 的缓存代际守卫复现“读旧快照 → 事务提交后写回”的核心窗口。
     */
    @Test
    void Q56旧代际列表结果不能写入新代际缓存() throws Exception {
        register("it286author", "IT286作者", "it286author@campus.edu.cn");
        MockHttpSession author = login("it286author");
        long questionId = ask(author, null, "旧代际列表结果能不能写回新缓存？",
                "这条公开问题用于验证列表缓存的代际守卫：失效前读到的旧页不能写进新代际。",
                "缓存", "代际", "测试");

        PageRequest page = new PageRequest(1, 20);
        long viewerId = 999_286L;
        String scope = "it-q56";
        listCache.invalidateAll();
        QuestionListCache.Lookup stale = listCache.get(null, viewerId, page, scope);
        QuestionSummaryView fake = new QuestionSummaryView(questionId, "旧代际缓存测试", "excerpt",
                List.of("缓存"), null, new AuthorView(1L, "测试用户", "STUDENT", true),
                0, 0, 0, false, Instant.now());
        PageResult<QuestionSummaryView> stalePage = new PageResult<>(List.of(fake), 1, 1, 20);

        listCache.invalidateAll();
        listCache.put(null, viewerId, page, scope, stale.generation(), stalePage);
        assertThat(listCache.get(null, viewerId, page, scope).value()).isEmpty();

        QuestionListCache.Lookup current = listCache.get(null, viewerId, page, scope);
        listCache.put(null, viewerId, page, scope, current.generation(), stalePage);
        assertThat(listCache.get(null, viewerId, page, scope).value()).isPresent();
    }

    /**
     * BUG-007 回归 1：ADMIN 把全局 TA 改派为课程 TEACHER 后，课程列表的 teacherName 必须同步。
     * 这是房国栋前端契约中「课程卡片/列表从 GET /courses 与 /courses/mine 取 teacherName」的后端保证。
     */
    @Test
    void BUG007改派后课程列表teacherName同步为新教师() throws Exception {
        Bug007Fixture fixture = prepareBug007("T1");

        mvc.perform(get("/api/v1/courses/mine").session(fixture.newTeacherSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].teacherName").value(fixture.newTeacherName()))
                .andExpect(jsonPath("$[0].myRole").value("TEACHER"));
    }

    /**
     * BUG-007 回归 2：被改派为课程 TEACHER 的全局 TA 重新登录后，必须能管理成员。
     * 这里用「移除课程学生」验证写权限，而不是只看页面按钮。
     */
    @Test
    void BUG007新课程教师重新登录后可以管理成员() throws Exception {
        Bug007Fixture fixture = prepareBug007("T2");
        MockHttpSession newTeacherRelogin = login(fixture.newUsername());

        mvc.perform(delete("/api/v1/courses/" + fixture.courseId() + "/members/" + fixture.studentId())
                        .session(newTeacherRelogin).with(csrf()))
                .andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM id_course_member WHERE course_id = ? AND user_id = ?",
                Integer.class, fixture.courseId(), fixture.studentId())).isZero();
    }

    /**
     * BUG-007 回归 3：原教师被改派后只剩课程 TA，调用成员管理接口必须 403，不能继续管理。
     */
    @Test
    void BUG007原教师被降为课程TA后管理接口返回403() throws Exception {
        Bug007Fixture fixture = prepareBug007("T3");
        MockHttpSession oldTeacherRelogin = login(fixture.oldUsername());

        mvc.perform(get("/api/v1/courses/mine").session(oldTeacherRelogin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].myRole").value("TA"));

        mvc.perform(put("/api/v1/courses/" + fixture.courseId() + "/members/" + fixture.studentId())
                        .session(oldTeacherRelogin).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"TA\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ID-3003"));
    }

    /**
     * 审计查看模块 1 回归：管理员分页读取最近审计；默认 20 条、按 id 倒序、页大小受统一分页上限保护；
     * 学生访问 403、未登录 401。
     */
    @Test
    void 管理员审计日志分页与权限回归() throws Exception {
        String adminUsername = "AUD9001";
        long adminId = adminUsers.createStaff(new Actor(0L, "IT 审计", Role.ADMIN),
                new CreateStaffCommand(adminUsername, "审计管理员",
                        "audit-admin@campus.edu.cn", "Campus2026", Role.ADMIN, "信息中心"));
        MockHttpSession admin = login(adminUsername);

        for (int i = 1; i <= 25; i++) {
            jdbc.update("""
                    INSERT INTO audit_log (action, actor_id, target_type, target_id, detail, created_at)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, "AUDIT_IT_MARKER", adminId, "IT", String.valueOf(i), "seed-" + i,
                    UtcTime.toDb(Instant.now().plusSeconds(i)));
        }
        long latestId = jdbc.queryForObject("SELECT MAX(id) FROM audit_log", Long.class);

        MvcResult firstPage = mvc.perform(get("/api/v1/admin/audit?page=1&size=20").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").isNumber())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.items.length()").value(20))
                .andExpect(jsonPath("$.items[0].actorName").value("审计管理员"))
                .andReturn();
        JsonNode firstItems = json.readTree(firstPage.getResponse().getContentAsString()).get("items");
        assertThat(firstItems.get(0).get("id").asLong()).isEqualTo(latestId);
        assertThat(firstItems.get(0).get("action").asText()).isEqualTo("AUDIT_IT_MARKER");
        for (int i = 1; i < firstItems.size(); i++) {
            assertThat(firstItems.get(i).get("id").asLong())
                    .isLessThan(firstItems.get(i - 1).get("id").asLong());
        }

        long firstPageLastId = firstItems.get(firstItems.size() - 1).get("id").asLong();
        MvcResult secondPage = mvc.perform(get("/api/v1/admin/audit?page=2&size=20").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(2))
                .andReturn();
        JsonNode secondItems = json.readTree(secondPage.getResponse().getContentAsString()).get("items");
        assertThat(secondItems.size()).isGreaterThan(0);
        assertThat(secondItems.get(0).get("id").asLong()).isLessThan(firstPageLastId);

        mvc.perform(get("/api/v1/admin/audit?page=0&size=100").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(50));

        register("2026901", "审计学生", "audit-student@campus.edu.cn");
        MockHttpSession student = login("2026901");
        mvc.perform(get("/api/v1/admin/audit").session(student))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH-403"));
        mvc.perform(get("/api/v1/admin/audit"))
                .andExpect(status().isUnauthorized());
    }

    /**
     * 审计查看模块 3 回归：action / actor / 时间筛选。
     * actor 使用独立账号，避免登录审计行干扰计数。
     */
    @Test
    void 管理员审计日志筛选回归() throws Exception {
        String callerUsername = "AUD9002";
        adminUsers.createStaff(new Actor(0L, "IT 筛选", Role.ADMIN),
                new CreateStaffCommand(callerUsername, "筛选调用员",
                        "audit-filter-caller@campus.edu.cn", "Campus2026", Role.ADMIN, "信息中心"));
        long targetId = adminUsers.createStaff(new Actor(0L, "IT 筛选", Role.ADMIN),
                new CreateStaffCommand("AUD9003", "筛选对象",
                        "audit-filter-target@campus.edu.cn", "Campus2026", Role.ADMIN, "信息中心"));

        Instant base = Instant.now().minus(Duration.ofHours(2));
        insertAudit("AUDIT_IT_FILTER_A", targetId, "1", "old-a", base);
        insertAudit("AUDIT_IT_FILTER_A", targetId, "2", "mid-a", base.plusSeconds(3600));
        insertAudit("AUDIT_IT_FILTER_B", targetId, "3", "new-b", base.plusSeconds(7200));

        MockHttpSession admin = login(callerUsername);

        mvc.perform(get("/api/v1/admin/audit").param("action", "AUDIT_IT_FILTER_A").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].detail").value("mid-a"))
                .andExpect(jsonPath("$.items[1].detail").value("old-a"));

        mvc.perform(get("/api/v1/admin/audit").param("actor", "筛选对象").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3));

        mvc.perform(get("/api/v1/admin/audit").param("actor", "AUD9003").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3));

        mvc.perform(get("/api/v1/admin/audit")
                        .param("actor", "筛选对象")
                        .param("action", "AUDIT_IT_FILTER_A")
                        .session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2));

        mvc.perform(get("/api/v1/admin/audit")
                        .param("actor", "筛选对象")
                        .param("from", base.plusSeconds(1800).toString())
                        .param("to", base.plusSeconds(5400).toString())
                        .session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].detail").value("mid-a"));
    }

    private void insertAudit(String action, long actorId, String targetId, String detail, Instant at) {
        jdbc.update("""
                INSERT INTO audit_log (action, actor_id, target_type, target_id, detail, created_at)
                VALUES (?, ?, 'IT', ?, ?, ?)
                """, action, actorId, targetId, detail, UtcTime.toDb(at));
    }

    @Test
    void 举报审核中心全链路() throws Exception {
        String adminUsername = "MOD9001";
        adminUsers.createStaff(new Actor(0L, "IT 举报", Role.ADMIN),
                new CreateStaffCommand(adminUsername, "举报管理员", "mod-admin@campus.edu.cn",
                        "Campus2026", Role.ADMIN, "信息中心"));
        long studentId = register("2026902", "举报学生", "mod-student@campus.edu.cn");
        MockHttpSession admin = login(adminUsername);
        MockHttpSession student = login("2026902");

        long questionId = idOf(mvc.perform(post("/api/v1/questions").session(student).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"举报烟测问题标题足够长",
                                 "body":"这是一段足够长的举报烟测问题正文，用于验证举报审核全链路与通知。",
                                 "tags":["举报","烟测"]}
                                """))
                .andExpect(status().isCreated()).andReturn());

        MvcResult created = mvc.perform(post("/api/v1/reports").session(student).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"QUESTION\",\"targetId\":" + questionId
                                + ",\"reason\":\"SPAM\",\"detail\":\"垃圾广告\"}"))
                .andExpect(status().isCreated()).andReturn();
        long reportId = idOf(created);

        mvc.perform(post("/api/v1/reports").session(student).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"QUESTION\",\"targetId\":" + questionId
                                + ",\"reason\":\"SPAM\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QA-2004"));

        mvc.perform(get("/api/v1/admin/reports").session(student))
                .andExpect(status().isForbidden());

        // 集成测试共享同一数据库：按 reportId 定位，避免其他用例留下的待处理举报影响断言。
        String reportFilter = "$.items[?(@.id == " + reportId + ")]";
        mvc.perform(get("/api/v1/admin/reports").param("status", "PENDING").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath(reportFilter + ".questionTitle", hasItem("举报烟测问题标题足够长")))
                .andExpect(jsonPath(reportFilter + ".reporterName", hasItem("举报学生")));

        // 发件箱中继异步触发规则版 AI 建议；建议只读，不改变举报状态。
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                mvc.perform(get("/api/v1/admin/reports").param("status", "PENDING").session(admin))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath(reportFilter + ".status", hasItem("PENDING")))
                        .andExpect(jsonPath(reportFilter + ".aiAdvice.status", hasItem("READY")))
                        .andExpect(jsonPath(reportFilter + ".aiAdvice.model", hasItem("RULE_V1")))
                        .andExpect(jsonPath(reportFilter + ".aiAdvice.suggestedReason", hasItem("SPAM"))));

        mvc.perform(post("/api/v1/admin/reports/" + reportId + "/ai-advice/feedback")
                        .session(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"feedback\":\"OVERRIDDEN\",\"note\":\"人工判断不是广告\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/admin/reports").param("status", "PENDING").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath(reportFilter + ".aiAdvice.feedback", hasItem("OVERRIDDEN")))
                .andExpect(jsonPath(reportFilter + ".aiAdvice.feedbackByName", hasItem("举报管理员")))
                .andExpect(jsonPath(reportFilter + ".aiAdvice.feedbackNote", hasItem("人工判断不是广告")));

        // 举报后编辑问题：内容快照 hash 变化，审核台展示当前内容，但举报本身仍是 PENDING。
        mvc.perform(put("/api/v1/questions/" + questionId).session(student).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"举报烟测问题标题足够长",
                                 "body":"这是编辑后的举报烟测问题正文，内容已经发生变化。",
                                 "tags":["举报","烟测"]}
                                """))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/admin/reports").param("status", "PENDING").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath(reportFilter + ".contentChanged", hasItem(true)))
                .andExpect(jsonPath(reportFilter + ".currentContentExcerpt",
                        hasItem(containsString("编辑后的举报烟测问题正文"))));

        mvc.perform(post("/api/v1/admin/reports/" + reportId + "/handle").session(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"RESOLVE\",\"note\":\"已处理\"}"))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/admin/reports").param("status", "RESOLVED").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath(reportFilter + ".status", hasItem("RESOLVED")))
                .andExpect(jsonPath(reportFilter + ".resolution", hasItem("已处理")));

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_log WHERE action = 'REPORT_RESOLVED' AND target_id = ?",
                Integer.class, String.valueOf(reportId))).isPositive();
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM dis_notification WHERE recipient_id = ? AND type = 'REPORT_HANDLED'",
                Integer.class, studentId)).isPositive());
    }

    @Test
    void 整改建议与申诉全链路() throws Exception {
        String adminUsername = "MOD9011";
        adminUsers.createStaff(new Actor(0L, "IT 整改", Role.ADMIN),
                new CreateStaffCommand(adminUsername, "整改管理员", "mod2-admin@campus.edu.cn",
                        "Campus2026", Role.ADMIN, "信息中心"));
        long authorId = register("2026911", "被举报作者", "mod2-author@campus.edu.cn");
        long reporterId = register("2026912", "举报人小李", "mod2-reporter@campus.edu.cn");
        MockHttpSession admin = login(adminUsername);
        MockHttpSession author = login("2026911");
        MockHttpSession reporter = login("2026912");

        long questionId = ask(author, null, "整改建议与申诉烟测问题",
                "这是一段足够长的整改建议与申诉烟测正文，用于验证管理员草稿、被举报人申诉"
                        + "与结果通知，并确认不会暴露举报人身份。", "举报", "申诉");
        MvcResult created = mvc.perform(post("/api/v1/reports").session(reporter).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"QUESTION\",\"targetId\":" + questionId
                                + ",\"reason\":\"ABUSE\",\"detail\":\"包含攻击性表达\"}"))
                .andExpect(status().isCreated()).andReturn();
        long reportId = idOf(created);

        // 普通用户不能生成整改建议；只有管理员可以。
        mvc.perform(post("/api/v1/admin/reports/" + reportId + "/guidance/generate")
                        .session(author).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/admin/reports/" + reportId + "/handle").session(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"RESOLVE\",\"note\":\"已核实\"}"))
                .andExpect(status().isNoContent());

        // 测试环境未配置 AI，整改建议回退模板；只生成草稿，不自动发送。
        mvc.perform(post("/api/v1/admin/reports/" + reportId + "/guidance/generate")
                        .session(admin).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/reports/" + reportId + "/appeal").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guidance.status").value("DRAFT"))
                .andExpect(jsonPath("$.guidance.source").value("TEMPLATE"))
                .andExpect(jsonPath("$.guidance.text").isNotEmpty());
        mvc.perform(get("/api/v1/reports/" + reportId + "/appeal").session(reporter))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("QA-3009"));

        String guidance = "请修改攻击性表达，保留对问题本身的讨论；如有异议可申诉。";
        mvc.perform(post("/api/v1/admin/reports/" + reportId + "/guidance/send")
                        .session(admin).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":" + json.writeValueAsString(guidance) + "}"))
                .andExpect(status().isNoContent());

        MvcResult authorContext = mvc.perform(get("/api/v1/reports/" + reportId + "/appeal")
                        .session(author))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guidance.status").value("SENT"))
                .andExpect(jsonPath("$.guidance.text").value(guidance))
                .andExpect(jsonPath("$.reporterId").doesNotExist())
                .andReturn();
        assertThat(authorContext.getResponse().getContentAsString())
                .doesNotContain("举报人小李")
                .doesNotContain("2026912");

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(jdbc.queryForObject(
                    "SELECT COUNT(*) FROM dis_notification WHERE recipient_id = ? AND type = 'MODERATION_GUIDANCE'",
                    Integer.class, authorId)).isPositive();
            assertThat(jdbc.queryForObject(
                    "SELECT COUNT(*) FROM dis_notification WHERE recipient_id = ? AND type = 'REPORT_HANDLED'",
                    Integer.class, reporterId)).isPositive();
        });

        mvc.perform(post("/api/v1/reports/" + reportId + "/appeals").session(author).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"已按要求修改，申请复核\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/reports/" + reportId + "/appeal").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.appeal.status").value("PENDING"))
                .andExpect(jsonPath("$.appeal.reason").value("已按要求修改，申请复核"));
        mvc.perform(post("/api/v1/admin/reports/" + reportId + "/appeal/handle")
                        .session(author).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"UPHELD\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/admin/reports/" + reportId + "/appeal/handle")
                        .session(admin).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"UPHELD\",\"note\":\"复核后维持\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/reports/" + reportId + "/appeal").session(author))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.appeal.status").value("UPHELD"))
                .andExpect(jsonPath("$.appeal.decisionNote").value("复核后维持"));
        mvc.perform(post("/api/v1/reports/" + reportId + "/appeals").session(author).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"再次申诉\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QA-2006"));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM dis_notification WHERE recipient_id = ? AND type = 'APPEAL_DECIDED'",
                Integer.class, authorId)).isPositive());
        for (String action : List.of("GUIDANCE_GENERATED", "GUIDANCE_SENT", "REPORT_APPEALED",
                "APPEAL_UPHELD")) {
            assertThat(jdbc.queryForObject(
                    "SELECT COUNT(*) FROM audit_log WHERE action = ? AND target_id = ?",
                    Integer.class, action, String.valueOf(reportId))).isPositive();
        }
    }

    @Test
    void 课程匿名趋势与相似举报聚类() throws Exception {
        String adminUsername = "MOD9012";
        adminUsers.createStaff(new Actor(0L, "IT 趋势", Role.ADMIN),
                new CreateStaffCommand(adminUsername, "趋势管理员", "mod3-admin@campus.edu.cn",
                        "Campus2026", Role.ADMIN, "信息中心"));
        long teacherId = createTeacher("MODT9012", "趋势课程老师", "mod3-teacher@campus.edu.cn");
        long courseId = courses.create(new Actor(teacherId, "趋势课程老师", Role.TEACHER),
                new CreateCourseCommand("MODC9012", "举报趋势烟测课程", "2026-秋"));
        register("2026913", "趋势学生甲", "mod3-stu1@campus.edu.cn");
        register("2026914", "趋势学生乙", "mod3-stu2@campus.edu.cn");
        MockHttpSession admin = login(adminUsername);
        MockHttpSession teacher = login("MODT9012");
        MockHttpSession student1 = login("2026913");
        MockHttpSession student2 = login("2026914");
        join(student1, courseId);
        join(student2, courseId);

        long questionId = ask(student1, courseId, "课程趋势烟测问题标题",
                "这是一段足够长的课程趋势烟测问题正文，用于验证匿名统计与相似举报聚类。",
                "趋势", "烟测");
        long firstReport = idOf(mvc.perform(post("/api/v1/reports").session(student1).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"QUESTION\",\"targetId\":" + questionId
                                + ",\"reason\":\"SPAM\",\"detail\":\"广告推广\"}"))
                .andExpect(status().isCreated()).andReturn());
        long secondReport = idOf(mvc.perform(post("/api/v1/reports").session(student2).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"QUESTION\",\"targetId\":" + questionId
                                + ",\"reason\":\"ABUSE\",\"detail\":\"人身攻击\"}"))
                .andExpect(status().isCreated()).andReturn());

        mvc.perform(get("/api/v1/courses/" + courseId + "/report-trends").session(teacher))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.pending").value(2))
                .andExpect(jsonPath("$.topQuestions[0].questionId").value(questionId));
        mvc.perform(get("/api/v1/courses/" + courseId + "/report-trends").session(student1))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ID-3004"));
        mvc.perform(get("/api/v1/courses/" + courseId + "/report-trends").session(admin))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/reports/weekly-report").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days").value(7))
                .andExpect(jsonPath("$.text").isNotEmpty());
        mvc.perform(post("/api/v1/courses/" + courseId + "/report-faq-draft")
                        .session(teacher).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").isNotEmpty());

        MvcResult clusterResult = mvc.perform(get("/api/v1/admin/reports/clusters").session(admin))
                .andExpect(status().isOk()).andReturn();
        JsonNode clusters = json.readTree(clusterResult.getResponse().getContentAsString());
        boolean grouped = false;
        for (JsonNode cluster : clusters) {
            boolean hasFirst = false;
            boolean hasSecond = false;
            for (JsonNode id : cluster.path("reportIds")) {
                hasFirst |= id.asLong() == firstReport;
                hasSecond |= id.asLong() == secondReport;
            }
            grouped |= hasFirst && hasSecond;
        }
        assertThat(grouped).as("同一内容的两条待处理举报应被聚到同一组").isTrue();
        mvc.perform(get("/api/v1/admin/reports/clusters").session(student1))
                .andExpect(status().isForbidden());
    }

    /**
     * 构造 BUG-007 现场：ADMIN + 原 TEACHER + 全局 TA（新教师）+ 学生 + 一门课程，
     * 由 ADMIN 通过正式接口把全局 TA 改派为课程 TEACHER。
     */
    private Bug007Fixture prepareBug007(String suffix) throws Exception {
        String adminUsername = "b7admin" + suffix;
        String oldUsername = "b7old" + suffix;
        String newUsername = "b7new" + suffix;
        String studentUsername = "b7stu" + suffix;
        String oldName = "BUG007王老师" + suffix;
        String newName = "BUG007李助教" + suffix;

        long adminId = adminUsers.createStaff(new Actor(0L, "IT BUG007", Role.ADMIN),
                new CreateStaffCommand(adminUsername, "BUG007管理员" + suffix,
                        adminUsername + "@campus.edu.cn", "Campus2026", Role.ADMIN, "计算机工程学院"));
        long oldTeacherId = adminUsers.createStaff(new Actor(adminId, "BUG007管理员", Role.ADMIN),
                new CreateStaffCommand(oldUsername, oldName, oldUsername + "@campus.edu.cn",
                        "Campus2026", Role.TEACHER, "计算机工程学院"));
        long newTeacherId = adminUsers.createStaff(new Actor(adminId, "BUG007管理员", Role.ADMIN),
                new CreateStaffCommand(newUsername, newName, newUsername + "@campus.edu.cn",
                        "Campus2026", Role.TA, "计算机工程学院"));
        long studentId = register(studentUsername, "BUG007学生" + suffix, studentUsername + "@campus.edu.cn");
        long courseId = courses.create(new Actor(oldTeacherId, oldName, Role.TEACHER),
                new CreateCourseCommand("B7" + suffix + "C", "BUG-007 改派回归课程", "2026-秋"));

        MockHttpSession admin = login(adminUsername);
        MockHttpSession newTeacher = login(newUsername);
        MockHttpSession student = login(studentUsername);
        join(newTeacher, courseId);
        join(student, courseId);

        mvc.perform(put("/api/v1/courses/" + courseId + "/members/" + newTeacherId)
                        .session(admin).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"TEACHER\"}"))
                .andExpect(status().isNoContent());

        return new Bug007Fixture(courseId, studentId, oldUsername, newUsername, newName, newTeacher);
    }

    private record Bug007Fixture(long courseId, long studentId, String oldUsername, String newUsername,
                                 String newTeacherName, MockHttpSession newTeacherSession) {
    }

    /**
     * 声誉查询的「可重试」版本：账户行还没被异步创建时返回哨兵，而不是抛异常。
     *
     * <p>`JdbcTemplate.queryForObject` 在 0 行时抛 `EmptyResultDataAccessException`，
     * 而 Awaitility 只重试 AssertionError —— 异常会直接冒泡，20s 超时形同虚设
     * （Q-57 那条用例就是这样 0.18s 秒挂的）。返回一个不可能等于期望值的哨兵后，
     * 断言失败 → await 正常重试。语义不变：行缺失本来就应视为「还没到位」。</p>
     */
    private Integer reputationOrSentinel(long userId) {
        List<Integer> rows = jdbc.queryForList("SELECT reputation FROM rep_account WHERE user_id = ?",
                Integer.class, userId);
        return rows.isEmpty() ? Integer.MIN_VALUE : rows.get(0);
    }

    private long register(String username, String displayName, String email) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/auth/register").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(new RegisterPayload(username, displayName, email,
                                "Campus2026", "计算机工程学院", "计科2301"))))
                .andExpect(status().isCreated()).andReturn();
        return idOf(result);
    }

    private MockHttpSession login(String username) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"Campus2026\"}"))
                .andExpect(status().isOk()).andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private long idOf(MvcResult result) throws Exception {
        JsonNode node = json.readTree(result.getResponse().getContentAsString());
        return node.get("id").asLong();
    }

    private long createTeacher(String username, String displayName, String email) {
        return adminUsers.createStaff(new Actor(0L, "IT 初始化", Role.ADMIN),
                new CreateStaffCommand(username, displayName, email, "Campus2026", Role.TEACHER, "计算机工程学院"));
    }

    private long createCourse(long teacherId, String teacherName, String code) {
        return courses.create(new Actor(teacherId, teacherName, Role.TEACHER),
                new CreateCourseCommand(code, "并发测试课程", "2026-秋"));
    }

    private void join(MockHttpSession session, long courseId) throws Exception {
        mvc.perform(post("/api/v1/courses/" + courseId + "/join").session(session).with(csrf()))
                .andExpect(status().isNoContent());
    }

    private long ask(MockHttpSession session, Long courseId, String title, String body, String... tags)
            throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        if (courseId != null) {
            payload.put("courseId", courseId);
        }
        payload.put("title", title);
        payload.put("body", body);
        payload.put("tags", List.of(tags));
        MvcResult result = mvc.perform(post("/api/v1/questions").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(payload)))
                .andExpect(status().isCreated()).andReturn();
        return idOf(result);
    }

    private int postQuestion(MockHttpSession session, String title, String body, String... tags) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", title);
        payload.put("body", body);
        payload.put("tags", List.of(tags));
        return mvc.perform(post("/api/v1/questions").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(payload)))
                .andReturn().getResponse().getStatus();
    }

    private long openBounty(MockHttpSession session, long questionId, int points) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/questions/" + questionId + "/bounty")
                        .session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"points\":" + points + ",\"days\":1}"))
                .andExpect(status().isCreated()).andReturn();
        return idOf(result);
    }

    private long answer(MockHttpSession session, long questionId, String body) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/questions/" + questionId + "/answers")
                        .session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"body\":" + json.writeValueAsString(body) + "}"))
                .andExpect(status().isCreated()).andReturn();
        return idOf(result);
    }

    private int accept(MockHttpSession session, long questionId, long answerId) throws Exception {
        return mvc.perform(put("/api/v1/questions/" + questionId + "/accepted-answer")
                        .session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answerId\":" + answerId + "}"))
                .andReturn().getResponse().getStatus();
    }

    private int vote(MockHttpSession session, long answerId, int value) throws Exception {
        return mvc.perform(put("/api/v1/votes").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"ANSWER\",\"targetId\":" + answerId
                                + ",\"value\":" + value + "}"))
                .andReturn().getResponse().getStatus();
    }

    private void concurrentVotes(MockHttpSession firstSession, long firstAnswerId,
                                 MockHttpSession secondSession, long secondAnswerId, int value) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        try {
            Future<Integer> first = pool.submit(() -> {
                ready.countDown();
                if (!go.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("并发投票未同时开始");
                }
                return vote(firstSession, firstAnswerId, value);
            });
            Future<Integer> second = pool.submit(() -> {
                ready.countDown();
                if (!go.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("并发投票未同时开始");
                }
                return vote(secondSession, secondAnswerId, value);
            });
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            assertThat(first.get(10, TimeUnit.SECONDS)).isEqualTo(200);
            assertThat(second.get(10, TimeUnit.SECONDS)).isEqualTo(200);
        } finally {
            pool.shutdownNow();
        }
    }

    /**
     * 实际入账值（**可重试**版本）：投影行还没写入时返回 null，而不是抛异常。
     *
     * <p>同 {@link #reputationOrSentinel}：`queryForObject` 在 0 行时抛
     * `EmptyResultDataAccessException`，Awaitility 只重试 AssertionError，于是 await 会秒挂。
     * 返回 null 后 `assertThat(null).isEqualTo(-2)` 是 AssertionError → 正常重试。</p>
     */
    private Integer appliedDelta(long voterId, long answerId) {
        List<Integer> rows = jdbc.queryForList("""
                SELECT applied_delta FROM rep_vote_award
                WHERE voter_id = ? AND target_type = 'ANSWER' AND target_id = ?
                """, Integer.class, voterId, answerId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private record RegisterPayload(String username, String displayName, String email, String password,
                                   String college, String className) {
    }
}
