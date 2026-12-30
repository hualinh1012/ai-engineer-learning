package com.shopassist.llm;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.Executors;

import com.sun.net.httpserver.HttpServer;

/** A model server that streams whatever a test tells it to, over real HTTP. */
public class FakeModel implements AutoCloseable {

    public static final String FINISH = """
            {"choices":[{"index":0,"delta":{},"finish_reason":"stop"}]}""";
    public static final String USAGE = """
            {"choices":[],"usage":{"prompt_tokens":12,"completion_tokens":3}}""";

    @FunctionalInterface
    public interface Script {
        void play(Stream stream) throws Exception;
    }

    public record Stream(OutputStream out) {

        public void send(String data) throws IOException {
            out.write(("data: " + data + "\n\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
        }

        public void text(String text) throws IOException {
            send("""
                    {"choices":[{"index":0,"delta":{"content":"%s"},"finish_reason":null}]}""".formatted(text));
        }
    }

    private final HttpServer server;
    public volatile String receivedBody;

    public FakeModel(int status, Script script) throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/v1/chat/completions", exchange -> {
            receivedBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(status, 0);
            try (exchange) {
                script.play(new Stream(exchange.getResponseBody()));
            } catch (IOException e) {
                throw e;
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        server.start();
    }

    public LlmClient client(Duration timeout, Duration idleTimeout) {
        var address = server.getAddress();
        var baseUrl = "http://" + address.getAddress().getHostAddress() + ":" + address.getPort() + "/v1";
        return new LlmClient(new LlmProperties(baseUrl, "test", "fake-model", "none", timeout, idleTimeout));
    }

    public LlmClient client() {
        return client(Duration.ofSeconds(5), Duration.ofSeconds(5));
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
