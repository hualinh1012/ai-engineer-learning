package com.shopassist.llm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class LlmClientStreamTest {

    private static final List<ChatMessage> HI = List.of(new ChatMessage("user", "Hi"));

    @Test
    void passesOnEachPieceBeforeTheAnswerIsFinished() throws Exception {
        var firstPieceSeen = new CountDownLatch(1);
        var pieces = new ArrayList<String>();
        try (var model = new FakeModel(200, stream -> {
            stream.text("Hel");
            // A client that waits for the whole answer never lets the model get past this line.
            if (firstPieceSeen.await(3, TimeUnit.SECONDS)) {
                stream.text("lo!");
            }
            stream.send(FakeModel.FINISH);
            stream.send(FakeModel.USAGE);
            stream.send("[DONE]");
        })) {
            var reply = model.client().stream(HI, 0, piece -> {
                pieces.add(piece);
                firstPieceSeen.countDown();
            });

            assertEquals(List.of("Hel", "lo!"), pieces);
            assertEquals("Hello!", reply.content());
            assertEquals("stop", reply.finishReason());
            assertEquals(12, reply.promptTokens());
            assertEquals(3, reply.completionTokens());
            assertTrue(model.receivedBody.contains("\"stream\":true"));
            assertTrue(model.receivedBody.contains("\"include_usage\":true"));
        }
    }

    @Test
    void hangsUpOnTheModelWhenTheReaderStops() throws Exception {
        var modelNoticed = new CountDownLatch(1);
        try (var model = new FakeModel(200, stream -> {
            try {
                while (true) {
                    stream.text("word ");
                    Thread.sleep(10);
                }
            } catch (IOException e) {
                modelNoticed.countDown();
            }
        })) {
            var stop = new RuntimeException("customer pressed Stop");

            var thrown = assertThrows(RuntimeException.class, () -> model.client().stream(HI, 0, piece -> {
                throw stop;
            }));

            assertEquals(stop, thrown);
            assertTrue(modelNoticed.await(3, TimeUnit.SECONDS), "the model kept generating");
        }
    }

    @Test
    void givesUpWhenTheModelGoesSilent() throws Exception {
        try (var model = new FakeModel(200, stream -> {
            stream.text("Hel");
            Thread.sleep(4_000);
        })) {
            var client = model.client(Duration.ofSeconds(60), Duration.ofMillis(200));

            assertThrows(LlmTimeoutException.class, () -> client.stream(HI, 0, piece -> { }));
        }
    }

    @Test
    void givesUpWhenASteadyAnswerTakesTooLongInTotal() throws Exception {
        try (var model = new FakeModel(200, stream -> {
            while (true) {
                stream.text("word ");
                Thread.sleep(20);
            }
        })) {
            var client = model.client(Duration.ofMillis(500), Duration.ofSeconds(60));

            assertThrows(LlmTimeoutException.class, () -> client.stream(HI, 0, piece -> { }));
        }
    }

    @Test
    void treatsAStreamThatBreaksOffAsAFailure() throws Exception {
        try (var model = new FakeModel(200, stream -> stream.text("Hel"))) {
            assertThrows(IllegalStateException.class, () -> model.client().stream(HI, 0, piece -> { }));
        }
    }

    @Test
    void reportsAnErrorStatusFromTheModel() throws Exception {
        try (var model = new FakeModel(404, stream -> stream.send("{\"error\":\"no such model\"}"))) {
            var thrown = assertThrows(IllegalStateException.class,
                    () -> model.client().stream(HI, 0, piece -> { }));

            assertTrue(thrown.getMessage().contains("404"));
        }
    }
}
