package com.shopassist.llm;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import com.shopassist.ShopAssistApplication;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import tools.jackson.databind.json.JsonMapper;

/** A model server that answers whatever a test tells it to, over real HTTP. */
public class FakeModel implements AutoCloseable {

    public static final String FINISH = """
            {"id":"x","created":1,"model":"fake","choices":[{"index":0,"delta":{},"finish_reason":"stop"}]}""";
    public static final String USAGE = """
            {"id":"x","created":1,"model":"fake","choices":[],\
             "usage":{"prompt_tokens":12,"completion_tokens":3,"total_tokens":15}}""";

    @FunctionalInterface
    public interface Script {
        void play(Stream stream) throws Exception;
    }

    public record Stream(OutputStream out) {

        public void send(String data) throws IOException {
            out.write(("data: " + data + "\n\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
        }

        /** The id and the name are null in every piece of a call after the first. */
        public void toolCall(int index, String id, String name, String arguments) throws IOException {
            var function = new HashMap<String, Object>();
            function.put("arguments", arguments);
            var call = new HashMap<String, Object>();
            call.put("index", index);
            call.put("function", function);
            if (id != null) {
                call.put("id", id);
                call.put("type", "function");
                function.put("name", name);
            }
            send(JsonMapper.builder().build().writeValueAsString(
                    Map.of("id", "x", "created", 1, "model", "fake",
                            "choices", List.of(Map.of("index", 0, "delta", Map.of("tool_calls", List.of(call)))))));
        }

        public void text(String text) throws IOException {
            send("""
                    {"id":"x","created":1,"model":"fake",\
                     "choices":[{"index":0,"delta":{"content":"%s"},"finish_reason":null}]}""".formatted(text));
        }
    }

    /** A complete streamed answer. */
    public static Script says(String text) {
        return stream -> {
            stream.text(text);
            stream.send(FINISH);
            stream.send(USAGE);
        };
    }

    /** A complete streamed request to run one tool. */
    public static Script calls(String tool, String arguments) {
        return stream -> {
            stream.toolCall(0, "call_1", tool, arguments);
            stream.send("""
                    {"id":"x","created":1,"model":"fake",\
                     "choices":[{"index":0,"delta":{},"finish_reason":"tool_calls"}]}""");
            stream.send(USAGE);
        };
    }

    private static final HttpServer SERVER = startServer();
    private static volatile FakeModel current;
    private static ConfigurableApplicationContext app;

    private final int status;
    private final String contentType;
    private final Script script;
    public final List<String> receivedBodies = new CopyOnWriteArrayList<>();
    public volatile String receivedBody;
    public volatile Map<String, List<String>> receivedHeaders;

    public FakeModel(int status, Script script) throws IOException {
        this(status, "text/event-stream", script);
    }

    /** Gives one complete answer per call, in this order. Extra calls get the last one again. */
    public static FakeModel answering(String... contents) throws IOException {
        return finishing("stop", contents);
    }

    public static FakeModel finishing(String finishReason, String... contents) throws IOException {
        var calls = new AtomicInteger();
        return new FakeModel(200, "application/json", stream -> {
            var content = contents[Math.min(calls.getAndIncrement(), contents.length - 1)];
            var reply = Map.of(
                    "id", "x", "created", 1, "model", "fake",
                    "choices", List.of(Map.of(
                            "index", 0,
                            "finish_reason", finishReason,
                            "message", Map.of("role", "assistant", "content", content))),
                    "usage", Map.of("prompt_tokens", 10, "completion_tokens", 4, "total_tokens", 14));
            stream.out().write(JsonMapper.builder().build().writeValueAsBytes(reply));
        });
    }

    /** Streams one script per call, in this order. Extra calls get the last one again. */
    public static FakeModel streaming(Script... scripts) throws IOException {
        var calls = new AtomicInteger();
        return new FakeModel(200, stream ->
                scripts[Math.min(calls.getAndIncrement(), scripts.length - 1)].play(stream));
    }

    private FakeModel(int status, String contentType, Script script) {
        this.status = status;
        this.contentType = contentType;
        this.script = script;
        current = this;
    }

    private static HttpServer startServer() {
        try {
            var server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
            server.createContext("/v1/chat/completions", exchange -> current.handle(exchange));
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void handle(HttpExchange exchange) throws IOException {
        receivedBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        receivedBodies.add(receivedBody);
        receivedHeaders = exchange.getRequestHeaders();
        exchange.getResponseHeaders().add("Content-Type", contentType);
        exchange.sendResponseHeaders(status, 0);
        try (exchange) {
            script.play(new Stream(exchange.getResponseBody()));
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static String baseUrl() {
        var address = SERVER.getAddress();
        return "http://" + address.getAddress().getHostAddress() + ":" + address.getPort() + "/v1";
    }

    /** Comes from the real application, so the tests also cover application.yml. It starts only once. */
    public static synchronized ConfigurableApplicationContext app() {
        if (app == null) {
            app = new SpringApplicationBuilder(ShopAssistApplication.class)
                    .web(WebApplicationType.NONE)
                    .run("--LLM_BASE_URL=" + baseUrl(), "--LLM_API_KEY=test",
                            "--LLM_MODEL=fake-model", "--LLM_REASONING_EFFORT=none");
        }
        return app;
    }

    public ChatClient.Builder chatClient() {
        return app().getBean(ChatClient.Builder.class);
    }

    public static ModelCalls calls() {
        return app().getBean(ModelCalls.class);
    }

    public static LlmProperties timeouts(Duration timeout, Duration idleTimeout) {
        return new LlmProperties(timeout, idleTimeout);
    }

    public static LlmProperties timeouts() {
        return timeouts(Duration.ofSeconds(5), Duration.ofSeconds(5));
    }

    @Override
    public void close() {
        // The server stays up for the next test.
    }
}
