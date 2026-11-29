package com.campusoverflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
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
                .andExpect(status().isUnauthorized());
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

    private record RegisterPayload(String username, String displayName, String email, String password,
                                   String college, String className) {
    }
}
