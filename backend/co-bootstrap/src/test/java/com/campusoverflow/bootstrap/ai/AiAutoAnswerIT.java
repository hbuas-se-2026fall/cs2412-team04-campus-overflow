package com.campusoverflow.bootstrap.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.campusoverflow.shared.security.SystemAccounts;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * AI 自动回答全链路集成测试（真实 MySQL 8 + Redis 7 + 本地 Mock 智谱 GLM HTTP 服务）：
 * 1) 提问立即返回 201 → 独立异步线程调用 Mock GLM → 自动写入 1 条 aiGenerated=true 的回答；
 * 2) 采纳 AI 回答被领域层拒绝（422 QA-1022），AI 账号无任何声誉流水/徽章；
 * 3) Mock GLM 返回 500 时，提问仍正常成功且 Outbox 搜索投影不受阻塞。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@TestPropertySource(properties = {
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.session.SessionAutoConfiguration",
        "co.outbox.poll-interval-ms=200",
        "co.qa.view-flush-interval-ms=3600000"
})
class AiAutoAnswerIT {

    @Container
    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.0.39"))
            .withDatabaseName("campus_overflow")
            .withUsername("campus")
            .withPassword("campus_test")
            .withCommand("--character-set-server=utf8mb4", "--collation-server=utf8mb4_0900_ai_ci",
                    "--ngram_token_size=2");

    @Container
    @ServiceConnection
    @SuppressWarnings("resource")
    static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
            .withExposedPorts(6379);

    private static HttpServer mockGlm;
    private static final AtomicInteger MOCK_STATUS = new AtomicInteger(200);
    private static final AtomicInteger MOCK_CALLS = new AtomicInteger(0);

    @BeforeAll
    static void startMockGlm() throws IOException {
        mockGlm = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        mockGlm.createContext("/api/paas/v4/chat/completions", exchange -> {
            MOCK_CALLS.incrementAndGet();
            int code = MOCK_STATUS.get();
            byte[] body = code == 200
                    ? """
                      {"choices":[{"message":{"role":"assistant","content":"### 排查建议\\n1. 先确认递归终止条件与空指针边界；\\n2. 打印关键中间变量定位具体分支。"}}]}
                      """.getBytes(StandardCharsets.UTF_8)
                    : "{\"error\":\"upstream_unavailable\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(code, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        mockGlm.start();
    }

    @AfterAll
    static void stopMockGlm() {
        if (mockGlm != null) {
            mockGlm.stop(0);
        }
    }

    @DynamicPropertySource
    static void aiProps(DynamicPropertyRegistry registry) {
        registry.add("co.ai.enabled", () -> "true");
        registry.add("co.ai.base-url", () -> "http://127.0.0.1:" + mockGlm.getAddress().getPort() + "/api/paas/v4");
        registry.add("co.ai.api-key", () -> "it-mock-zhipu-key");
        registry.add("co.ai.model", () -> "glm-4-flash");
        registry.add("co.ai.timeout-ms", () -> "3000");
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper mapper;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void asyncGeneratesAiAnswerGuardsReputationAndDegradesCleanlyOnError() throws Exception {
        MockHttpSession student = registerAndLogin("20249901", "AI测试同学", "ai_test_1@campus.edu.cn");

        // 1) 正常提问：主链路直接 201，异步写入 AI 参考回答
        MOCK_STATUS.set(200);
        long q1 = postQuestion(student, "二叉树递归遍历栈溢出应该如何定位排查",
                "我在写二叉树前序遍历时传入了带环测试数据导致 StackOverflowError，该如何排查？",
                List.of("java", "algorithm"));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                mvc.perform(get("/api/v1/questions/{id}", q1).session(student))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.answerCount").value(1))
                        .andExpect(jsonPath("$.answers[0].aiGenerated").value(true))
                        .andExpect(jsonPath("$.answers[0].author.id").value(SystemAccounts.AI_ASSISTANT_ID))
                        .andExpect(jsonPath("$.answers[0].author.displayName").value(SystemAccounts.AI_ASSISTANT_DISPLAY_NAME))
        );

        MvcResult detailRes = mvc.perform(get("/api/v1/questions/{id}", q1).session(student))
                .andExpect(status().isOk())
                .andReturn();
        long aiAnswerId = mapper.readTree(detailRes.getResponse().getContentAsString())
                .path("answers").path(0).path("id").asLong();

        // 2) 采纳 AI 回答被拒绝（QA-1022），且 AI 账号不产生任何声誉流水或徽章
        mvc.perform(put("/api/v1/questions/{id}/accepted-answer", q1)
                        .session(student)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("answerId", aiAnswerId))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("QA-1022"));

        Integer aiLedgerCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM rep_ledger WHERE user_id = ?", Integer.class, SystemAccounts.AI_ASSISTANT_ID);
        Integer aiBadgeCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM rep_badge WHERE user_id = ?", Integer.class, SystemAccounts.AI_ASSISTANT_ID);
        assertThat(aiLedgerCount).isZero();
        assertThat(aiBadgeCount).isZero();

        // 3) 外部智谱接口返回 500 时：提问照样 201，不产生脏回答，且 Outbox 搜索投影正常推进
        MOCK_STATUS.set(500);
        int callsBefore = MOCK_CALLS.get();
        long q2 = postQuestion(student, "网络波动降级测试问题标题至少十个字",
                "当外部大模型接口不可用时，学生提问与站内全文搜索投影仍必须完全正常运行。",
                List.of("spring", "resilience"));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(MOCK_CALLS.get()).isGreaterThan(callsBefore);
            Integer indexed = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM dis_search_doc WHERE question_id = ?", Integer.class, q2);
            assertThat(indexed).isEqualTo(1);
        });
        mvc.perform(get("/api/v1/questions/{id}", q2).session(student))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answerCount").value(0));
    }

    private MockHttpSession registerAndLogin(String username, String displayName, String email) throws Exception {
        mvc.perform(post("/api/v1/auth/register")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "username", username,
                                "displayName", displayName,
                                "email", email,
                                "password", "Campus2026"))))
                .andExpect(status().isCreated());
        MvcResult login = mvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", "Campus2026"))))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) login.getRequest().getSession(false);
    }

    private long postQuestion(MockHttpSession session, String title, String body, List<String> tags) throws Exception {
        MvcResult res = mvc.perform(post("/api/v1/questions")
                        .session(session)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "title", title,
                                "body", body,
                                "tags", tags))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode json = mapper.readTree(res.getResponse().getContentAsString());
        return json.path("id").asLong();
    }
}
