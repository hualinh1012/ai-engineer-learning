package com.shopassist.tool;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import com.shopassist.llm.ChatMessage;
import com.shopassist.llm.LlmClient;
import com.shopassist.llm.LlmReply;
import com.shopassist.llm.ToolCall;
import com.shopassist.llm.ToolDefinition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Calls the model, runs the tools it asks for, and calls it again with the results,
 * until it answers with text. This loop is what people call an "agent".
 */
@Component
public class ToolLoop {

    /** Each model call costs time and money, so a confused model must not go on forever. */
    static final int MAX_MODEL_CALLS = 5;

    private static final Logger log = LoggerFactory.getLogger(ToolLoop.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final LlmClient llm;
    private final List<Tool> tools;
    private final List<ToolDefinition> definitions;

    public ToolLoop(LlmClient llm, List<Tool> tools) {
        this.llm = llm;
        this.tools = tools;
        this.definitions = tools.stream()
                .map(tool -> ToolDefinition.of(tool.name(), tool.description(), tool.parameters()))
                .toList();
    }

    /** Returns one reply with the text and the cost of all model calls together. */
    public LlmReply run(List<ChatMessage> conversation, double temperature,
            Consumer<String> onText, Consumer<ToolUse> onTool) {
        var messages = new ArrayList<>(conversation);
        var answer = new StringBuilder();
        int promptTokens = 0;
        int completionTokens = 0;
        long latencyMs = 0;

        for (int call = 1; call <= MAX_MODEL_CALLS; call++) {
            // The last call offers no tools, so the model has to answer with what it knows.
            var offered = call < MAX_MODEL_CALLS ? definitions : List.<ToolDefinition>of();
            var separator = answer.isEmpty() ? "" : "\n\n";
            int lengthBefore = answer.length();
            var reply = llm.stream(messages, temperature, offered, text -> {
                var piece = answer.length() == lengthBefore ? separator + text : text;
                answer.append(piece);
                onText.accept(piece);
            });
            promptTokens += reply.promptTokens();
            completionTokens += reply.completionTokens();
            latencyMs += reply.latencyMs();

            if (reply.toolCalls().isEmpty()) {
                if (answer.toString().isBlank()) {
                    throw new IllegalStateException("The model gave no answer");
                }
                return new LlmReply(answer.toString(), reply.finishReason(),
                        promptTokens, completionTokens, latencyMs, List.of());
            }
            if (offered.isEmpty()) {
                break;
            }

            // The model is stateless, so it also needs its own request back, not only the result.
            messages.add(ChatMessage.toolRequest(reply.content(), reply.toolCalls()));
            for (var toolCall : reply.toolCalls()) {
                var result = JSON.writeValueAsString(execute(toolCall));
                messages.add(ChatMessage.toolResult(toolCall.id(), result));
                onTool.accept(new ToolUse(toolCall.function().name(), toolCall.function().arguments(), result));
            }
        }
        throw new IllegalStateException("The model asked for tools " + MAX_MODEL_CALLS + " times and never answered");
    }

    /** A problem becomes a result, not an exception: the model can often correct itself. */
    private Object execute(ToolCall call) {
        var name = call.function().name();
        var tool = tools.stream().filter(candidate -> candidate.name().equals(name)).findFirst();
        if (tool.isEmpty()) {
            return Map.of("error", "There is no tool named " + name);
        }
        JsonNode arguments;
        try {
            arguments = JSON.readTree(call.function().arguments());
        } catch (JacksonException e) {
            return Map.of("error", "The arguments are not valid JSON");
        }
        try {
            return tool.get().run(arguments);
        } catch (RuntimeException e) {
            // The details are for us. The model could repeat them to the customer.
            log.warn("Tool {} failed", name, e);
            return Map.of("error", "The tool failed. Tell the customer that this is not available right now.");
        }
    }
}
