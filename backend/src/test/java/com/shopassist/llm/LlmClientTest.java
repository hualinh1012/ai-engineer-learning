package com.shopassist.llm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Runs against a fake model server, so it is fast, free and deterministic. */
class LlmClientTest {

    private static final String REPLY = """
            {"id":"x","choices":[{"index":0,"finish_reason":"stop",
             "message":{"role":"assistant","content":"Hello!"}}],
             "usage":{"prompt_tokens":12,"completion_tokens":3,"total_tokens":15}}
            """;

    private final AtomicReference<String> receivedBody = new AtomicReference<>();
    private HttpServer server;

    @BeforeEach
    void startFakeModel() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] body = REPLY.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopFakeModel() {
        server.stop(0);
    }

    @Test
    void readsTheReplyAndItsTokenUsage() {
        var reply = client("none").complete(List.of(new ChatMessage("user", "Hi")), 0);

        assertEquals("Hello!", reply.content());
        assertEquals("stop", reply.finishReason());
        assertEquals(12, reply.promptTokens());
        assertEquals(3, reply.completionTokens());
        assertTrue(receivedBody.get().contains("\"max_tokens\":800"));
        assertTrue(receivedBody.get().contains("\"reasoning_effort\":\"none\""));
    }

    @Test
    void leavesOutReasoningEffortWhenItIsBlank() {
        client("").complete(List.of(new ChatMessage("user", "Hi")), 0);

        assertFalse(receivedBody.get().contains("reasoning_effort"));
    }

    private LlmClient client(String reasoningEffort) {
        var address = server.getAddress();
        var baseUrl = "http://" + address.getAddress().getHostAddress() + ":" + address.getPort() + "/v1";
        return new LlmClient(new LlmProperties(
                baseUrl, "test", "fake-model", reasoningEffort, Duration.ofSeconds(5), Duration.ofSeconds(5)));
    }
}
