package com.shopassist.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import com.shopassist.llm.FakeModel;
import com.shopassist.llm.LlmProperties;
import com.shopassist.llm.ModelCalls;
import com.shopassist.llm.ModelException;
import com.shopassist.llm.ModelTimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class AssistantStreamTest {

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
            var reply = answer(model, FakeModel.timeouts(), piece -> {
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
                    // As slow as a real model. With a faster one, a broken Stop goes unnoticed.
                    Thread.sleep(100);
                }
            } catch (IOException e) {
                modelNoticed.countDown();
            }
        })) {
            var stop = new RuntimeException("customer pressed Stop");

            var thrown = assertThrows(RuntimeException.class, () -> answer(model, FakeModel.timeouts(), piece -> {
                throw stop;
            }));

            assertEquals(stop, thrown);
            assertTrue(modelNoticed.await(1, TimeUnit.SECONDS), "the model kept generating");
        }
    }

    @Test
    void givesUpWhenTheModelGoesSilent() throws Exception {
        try (var model = new FakeModel(200, stream -> {
            stream.text("Hel");
            Thread.sleep(4_000);
        })) {
            var timeouts = FakeModel.timeouts(Duration.ofSeconds(60), Duration.ofMillis(200));

            assertTimeout(Duration.ofSeconds(2), () ->
                    assertThrows(ModelTimeoutException.class, () -> answer(model, timeouts, piece -> { })));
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
            var timeouts = FakeModel.timeouts(Duration.ofMillis(500), Duration.ofSeconds(60));

            assertTimeout(Duration.ofSeconds(2), () ->
                    assertThrows(ModelTimeoutException.class, () -> answer(model, timeouts, piece -> { })));
        }
    }

    @Test
    void treatsAStreamThatBreaksOffAsAFailure() throws Exception {
        try (var model = new FakeModel(200, stream -> stream.text("Hel"))) {
            assertThrows(ModelException.class, () -> answer(model, FakeModel.timeouts(), piece -> { }));
        }
    }

    @Test
    void reportsAnErrorStatusFromTheModel() throws Exception {
        try (var model = new FakeModel(404, stream -> stream.send("{\"error\":\"no such model\"}"))) {
            assertThrows(ModelException.class, () -> answer(model, FakeModel.timeouts(), piece -> { }));
        }
    }

    @Test
    void doesNotRetryBehindOurBack() throws Exception {
        try (var model = new FakeModel(500, stream -> { })) {
            assertThrows(ModelException.class, () -> answer(model, FakeModel.timeouts(), piece -> { }));

            assertEquals(1, model.receivedBodies.size());
        }
    }

    @Test
    void keepsOurSettingsWhenARequestAddsItsOwn() throws Exception {
        try (var model = FakeModel.streaming(FakeModel.says("Hello"))) {
            new Assistant(model.chatClient(), FakeModel.timeouts(), FakeModel.calls(), new Object[0])
                    .answer(HI, 0.7, piece -> { }, tool -> { });

            var body = model.receivedBody;
            assertTrue(body.contains("\"temperature\":0.7"), body);
            assertTrue(body.contains("\"max_tokens\":800"), body);
            assertTrue(body.contains("\"reasoning_effort\":\"none\""), body);
            assertTrue(body.contains("\"include_usage\":true"), body);
            assertFalse(model.receivedHeaders.keySet().stream().anyMatch(ModelCalls.ANSWER_ID::equalsIgnoreCase));
        }
    }

    @Test
    void sendsBracesInAMessageUnchanged() throws Exception {
        try (var model = FakeModel.streaming(FakeModel.says("Hello"))) {
            new Assistant(model.chatClient(), FakeModel.timeouts(), FakeModel.calls(), new Object[0]).answer(
                    List.of(new ChatMessage("user", "My code is {name} and {")), 0, piece -> { }, tool -> { });

            assertTrue(model.receivedBody.contains("My code is {name} and {"), model.receivedBody);
        }
    }

    private static AssistantReply answer(FakeModel model, LlmProperties timeouts, Consumer<String> onText) {
        return new Assistant(model.chatClient(), timeouts, FakeModel.calls(), new Object[0]).answer(HI, 0, onText, tool -> { });
    }
}
