package com.shopassist.chat;

import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

import com.shopassist.llm.LlmProperties;
import com.shopassist.llm.ModelCalls;
import com.shopassist.llm.ModelException;
import com.shopassist.llm.ModelTimeoutException;
import com.shopassist.order.OrderLookupTool;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.model.tool.ToolCallLimitExceededException;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import reactor.core.Exceptions;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.core.scheduler.Schedulers;

/**
 * The support assistant, built on Spring AI. {@link ChatClient} makes the HTTP calls, reads the stream,
 * runs the tools and calls the model again. What is left here is what it does not do for us:
 * the timeouts, telling the page about tools, and noticing an answer that is not a real one.
 */
@Component
public class Assistant {

    /** Says nothing about the refund policy. Exercise 3 of Day 1 depends on that gap. */
    static final String SYSTEM_PROMPT = """
            You are ShopAssist, the support assistant of Volt & Wire, an online electronics store.
            Answer in at most three short sentences.
            Look up an order before you say anything about it, and use only what the lookup returns.
            If you need an order number and the customer gave none, ask for it.
            """;

    private final ChatClient client;
    private final LlmProperties props;
    private final ModelCalls calls;
    private final List<ToolCallback> tools;

    @Autowired
    public Assistant(ChatClient.Builder client, LlmProperties props, ModelCalls calls, OrderLookupTool orderLookup) {
        this(client, props, calls, new Object[] {orderLookup});
    }

    /** Each tool is an object with {@code @Tool} methods. */
    Assistant(ChatClient.Builder client, LlmProperties props, ModelCalls calls, Object... tools) {
        this.client = client.defaultSystem(SYSTEM_PROMPT).build();
        this.props = props;
        this.calls = calls;
        this.tools = List.of(ToolCallbacks.from(tools));
    }

    /**
     * Calls {@code onText} with each piece of the answer and {@code onTool} after each tool.
     * If one of them throws, we hang up, and that is what makes the model stop.
     */
    public AssistantReply answer(List<ChatMessage> conversation, double temperature,
            Consumer<String> onText, Consumer<ToolUse> onTool) {
        long start = System.nanoTime();
        var answerId = UUID.randomUUID().toString();
        var answer = new StringBuilder();
        boolean toolRanSinceText = false;
        String finishReason = null;
        int promptTokens = 0;
        int completionTokens = 0;

        // Closing the stream ends the tool loop, and hanging up ends the current model call.
        try (var stream = events(answerId, conversation, temperature).toStream()) {
            var events = stream.iterator();
            while (hasNext(events, start)) {
                switch (events.next()) {
                    case ToolUse use -> {
                        toolRanSinceText = true;
                        onTool.accept(use);
                    }
                    case ChatResponse chunk -> {
                        var usage = chunk.getMetadata().getUsage();
                        if (usage != null && usage.getPromptTokens() > 0) {
                            // Spring AI adds up the calls of the tool loop, so the last value is the total.
                            promptTokens = usage.getPromptTokens();
                            completionTokens = usage.getCompletionTokens();
                        }
                        var result = chunk.getResult();
                        if (result == null) {
                            continue;
                        }
                        var reason = result.getMetadata().getFinishReason();
                        if (ToolCallLimitExceededException.FINISH_REASON.equals(reason)) {
                            // Spring AI returns its internal message as if it were the answer.
                            throw new ModelException("The model asked for too many tools", null);
                        }
                        if (reason != null && !reason.isBlank()) {
                            finishReason = reason.toLowerCase(Locale.ROOT);
                        }
                        var text = result.getOutput().getText();
                        if (text != null && !text.isEmpty()) {
                            var piece = toolRanSinceText && !answer.isEmpty() ? "\n\n" + text : text;
                            toolRanSinceText = false;
                            answer.append(piece);
                            onText.accept(piece);
                        }
                    }
                    default -> throw new IllegalStateException("Unknown event");
                }
            }
        } finally {
            calls.hangUp(answerId);
        }

        if (finishReason == null) {
            throw new ModelException("The model's answer broke off", null);
        }
        if (answer.toString().isBlank()) {
            throw new ModelException("The model gave no answer", null);
        }
        long latencyMs = (System.nanoTime() - start) / 1_000_000;
        return new AssistantReply(answer.toString(), finishReason, promptTokens, completionTokens, latencyMs);
    }

    /** The chunks of the model and the finished tool calls, in one stream in the order they happen. */
    private Flux<Object> events(String answerId, List<ChatMessage> conversation, double temperature) {
        // The tools run on another thread. The sink brings their reports back to ours.
        var toolUses = Sinks.many().unicast().<Object>onBackpressureBuffer();
        var reportingTools = tools.stream()
                .map(tool -> new ReportingTool(tool, toolUses::tryEmitNext))
                .toArray();

        Flux<Object> chunks = client.prompt()
                // Message objects, because user(String) treats { and } in the text as a template.
                .messages(conversation.stream().map(Assistant::toMessage).toList())
                .options(OpenAiChatOptions.builder()
                        .temperature(temperature)
                        .customHeaders(Map.of(ModelCalls.ANSWER_ID, answerId)))
                .tools(reportingTools)
                .stream()
                .chatResponse()
                .cast(Object.class)
                .doOnTerminate(toolUses::tryEmitComplete);

        return Flux.merge(chunks, toolUses.asFlux())
                // Cancelling blocks while the client waits for the model. See ModelCalls.
                // On its own thread, that cannot delay the timeout or the customer.
                .cancelOn(Schedulers.boundedElastic())
                // The first event may take the total time, because the model may still be loading.
                .timeout(Mono.delay(props.timeout()), event -> Mono.delay(props.idleTimeout()));
    }

    /** Waits for the next event. Only failures of the model become a ModelException, not those of our callers. */
    private boolean hasNext(Iterator<Object> events, long start) {
        try {
            if (System.nanoTime() - start > props.timeout().toNanos()) {
                throw new TimeoutException("total time");
            }
            return events.hasNext();
        } catch (Exception e) {
            var cause = Exceptions.unwrap(e);
            if (cause instanceof TimeoutException) {
                throw new ModelTimeoutException(cause);
            }
            throw new ModelException("The model call failed", cause);
        }
    }

    private static Message toMessage(ChatMessage message) {
        return message.role().equals("assistant")
                ? new AssistantMessage(message.content())
                : new UserMessage(message.content());
    }
}
