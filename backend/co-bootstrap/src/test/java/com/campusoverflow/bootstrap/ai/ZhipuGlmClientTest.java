package com.campusoverflow.bootstrap.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ZhipuGlmClientTest {

    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    @Test
    void postsOpenAiCompatibleRequestAndExtractsAssistantContent() throws IOException {
        AtomicReference<String> authHeader = new AtomicReference<>();
        AtomicReference<String> requestBody = new AtomicReference<>();
        AtomicReference<String> requestPath = new AtomicReference<>();
        server = startServer((status, exchange) -> {
            requestPath.set(exchange.getRequestURI().getPath());
            authHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] resp = """
                    {"choices":[{"message":{"role":"assistant","content":"  请先检查红黑树旋转后的父指针更新。  "}}]}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });

        AiProperties props = readyProps("http://127.0.0.1:" + server.getAddress().getPort() + "/api/paas/v4/");
        ZhipuGlmClient client = new ZhipuGlmClient(props, new ObjectMapper());

        Optional<String> result = client.complete("system-msg", "user-msg");

        assertThat(result).contains("请先检查红黑树旋转后的父指针更新。");
        assertThat(requestPath.get()).isEqualTo("/api/paas/v4/chat/completions");
        assertThat(authHeader.get()).isEqualTo("Bearer test-zhipu-key");
        assertThat(requestBody.get()).contains("\"model\":\"glm-4-flash\"").contains("\"stream\":false");
    }

    @Test
    void handlesOctetStreamContentTypeReturnedByGateway() throws IOException {
        AtomicReference<String> acceptHeader = new AtomicReference<>();
        server = startServer((status, exchange) -> {
            acceptHeader.set(exchange.getRequestHeaders().getFirst("Accept"));
            byte[] resp = """
                    {"choices":[{"message":{"role":"assistant","content":"兼容 octet-stream 的智谱回复"}}]}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/octet-stream");
            exchange.sendResponseHeaders(200, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });

        AiProperties props = readyProps("http://127.0.0.1:" + server.getAddress().getPort() + "/api/paas/v4");
        ZhipuGlmClient client = new ZhipuGlmClient(props, new ObjectMapper());

        assertThat(client.complete("sys", "usr")).contains("兼容 octet-stream 的智谱回复");
        assertThat(acceptHeader.get()).contains("application/json");
    }

    @Test
    void returnsEmptyGracefullyOnUpstreamHttpError() throws IOException {
        server = startServer((status, exchange) -> {
            byte[] resp = "{\"error\":\"rate_limited\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(429, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });

        AiProperties props = readyProps("http://127.0.0.1:" + server.getAddress().getPort() + "/api/paas/v4");
        ZhipuGlmClient client = new ZhipuGlmClient(props, new ObjectMapper());

        assertThat(client.complete("sys", "usr")).isEmpty();
    }

    @Test
    void returnsEmptyWhenDisabledOrApiKeyBlankWithoutCallingNetwork() throws IOException {
        AtomicInteger hits = new AtomicInteger();
        server = startServer((status, exchange) -> {
            hits.incrementAndGet();
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });

        AiProperties props = readyProps("http://127.0.0.1:" + server.getAddress().getPort() + "/api/paas/v4");
        props.setEnabled(false);
        ZhipuGlmClient disabledClient = new ZhipuGlmClient(props, new ObjectMapper());
        assertThat(disabledClient.complete("sys", "usr")).isEmpty();

        props.setEnabled(true);
        props.setApiKey("   ");
        ZhipuGlmClient blankKeyClient = new ZhipuGlmClient(props, new ObjectMapper());
        assertThat(blankKeyClient.complete("sys", "usr")).isEmpty();
        assertThat(hits.get()).isZero();
    }

    private static AiProperties readyProps(String baseUrl) {
        AiProperties props = new AiProperties();
        props.setEnabled(true);
        props.setBaseUrl(baseUrl);
        props.setApiKey("test-zhipu-key");
        props.setModel("glm-4-flash");
        props.setTimeoutMs(3000);
        return props;
    }

    @FunctionalInterface
    interface Handler {
        void handle(int unused, com.sun.net.httpserver.HttpExchange exchange) throws IOException;
    }

    private static HttpServer startServer(Handler handler) throws IOException {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext("/api/paas/v4/chat/completions", ex -> handler.handle(200, ex));
        s.start();
        return s;
    }
}
