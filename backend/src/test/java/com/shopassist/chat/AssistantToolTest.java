package com.shopassist.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.shopassist.llm.FakeModel;
import com.shopassist.llm.ModelException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.ai.tool.annotation.Tool;

@Timeout(10)
class AssistantToolTest {

    /** Repeats its argument, or fails when told to. */
    static class Echo {

        @Tool(description = "Repeats a word")
        Map<String, Object> echo(String word) {
            if ("crash".equals(word)) {
                throw new IllegalStateException("secret database password");
            }
            return Map.of("echoed", String.valueOf(word));
        }
    }

    private final List<String> texts = new ArrayList<>();
    private final List<ToolUse> uses = new ArrayList<>();

    @Test
    void runsTheToolAndSendsTheResultBack() throws Exception {
        try (var model = FakeModel.streaming(
                FakeModel.calls("echo", "{\"word\":\"moon\"}"), FakeModel.says("It says moon"))) {
            var reply = run(model);

            assertEquals("It says moon", reply.content());
            assertEquals("stop", reply.finishReason());
            assertEquals(List.of(new ToolUse("echo", "{\"word\":\"moon\"}", "{\"echoed\":\"moon\"}")), uses);
            assertTrue(model.receivedBodies.get(0).contains("\"name\":\"echo\""), model.receivedBodies.get(0));
            var second = model.receivedBodies.get(1);
            assertTrue(second.contains("\"tool_calls\":[{\"id\":\"call_1\""), second);
            assertTrue(second.contains("\"role\":\"tool\""), second);
            assertTrue(second.contains("\"tool_call_id\":\"call_1\""), second);
            assertTrue(second.contains("{\\\"echoed\\\":\\\"moon\\\"}"), second);
        }
    }

    @Test
    void addsUpTheTokensOfAllCalls() throws Exception {
        try (var model = FakeModel.streaming(FakeModel.calls("echo", "{}"), FakeModel.says("Done"))) {
            var reply = run(model);

            assertEquals(24, reply.promptTokens());
            assertEquals(6, reply.completionTokens());
        }
    }

    @Test
    void joinsCallsThatArriveInPieces() throws Exception {
        try (var model = FakeModel.streaming(stream -> {
            stream.toolCall(0, "a", "echo", "{\"wo");
            stream.toolCall(0, null, null, "rd\":\"one\"}");
            stream.toolCall(1, "b", "echo", "");
            stream.toolCall(1, null, null, "{\"word\":\"two\"}");
            stream.send(FakeModel.FINISH);
        }, FakeModel.says("Done"))) {
            run(model);

            assertEquals(List.of("{\"echoed\":\"one\"}", "{\"echoed\":\"two\"}"),
                    uses.stream().map(ToolUse::result).toList());
        }
    }

    @Test
    void failsWhenTheModelAsksForAToolThatDoesNotExist() throws Exception {
        try (var model = FakeModel.streaming(FakeModel.calls("delete_everything", "{}"))) {
            assertThrows(ModelException.class, () -> run(model));

            assertEquals(List.of(), uses);
        }
    }

    @Test
    void tellsTheModelThatItsArgumentsAreNotJson() throws Exception {
        assertErrorForTheModel("echo", "{oops", "JSON");
    }

    @Test
    void tellsTheModelThatAToolFailedButNotWhy() throws Exception {
        assertErrorForTheModel("echo", "{\"word\":\"crash\"}", "failed");
        assertFalse(uses.getFirst().result().contains("secret"));
    }

    @Test
    void givesUpOnAModelThatNeverStopsAsking() throws Exception {
        try (var model = FakeModel.streaming(FakeModel.calls("echo", "{\"word\":\"again\"}"))) {
            assertThrows(ModelException.class, () -> run(model));

            assertEquals(8, uses.size());
            assertEquals(9, model.receivedBodies.size());
            assertEquals(List.of(), texts, "the customer must not see the internal limit message");
        }
    }

    @Test
    void keepsTextThatCameBeforeTheTool() throws Exception {
        try (var model = FakeModel.streaming(stream -> {
            stream.text("Let me check.");
            FakeModel.calls("echo", "{}").play(stream);
        }, FakeModel.says("Done"))) {
            assertEquals("Let me check.\n\nDone", run(model).content());
            assertEquals("Let me check.\n\nDone", String.join("", texts));
        }
    }

    private void assertErrorForTheModel(String tool, String arguments, String expected) throws Exception {
        try (var model = FakeModel.streaming(FakeModel.calls(tool, arguments), FakeModel.says("Sorry"))) {
            assertEquals("Sorry", run(model).content());

            var result = uses.getFirst().result();
            assertTrue(result.startsWith("{\"error\":"), result);
            assertTrue(result.contains(expected), result);
        }
    }

    private AssistantReply run(FakeModel model) {
        return new Assistant(model.chatClient(), FakeModel.timeouts(), FakeModel.calls(), new Echo())
                .answer(List.of(new ChatMessage("user", "Hi")), 0, texts::add, uses::add);
    }
}
