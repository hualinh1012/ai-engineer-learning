package com.shopassist.chat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.shopassist.llm.ChatMessage;
import com.shopassist.llm.LlmReply;
import com.shopassist.llm.LlmTimeoutException;
import com.shopassist.tool.ToolLoop;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequestMapping("/api/chat")
public class ChatController {

    /** Says nothing about the refund policy. Exercise 3 depends on that gap. */
    static final String SYSTEM_PROMPT = """
            You are ShopAssist, the support assistant of Volt & Wire, an online electronics store.
            Answer in at most three short sentences.
            Look up an order before you say anything about it, and use only what the lookup returns.
            If you need an order number and the customer gave none, ask for it.
            """;

    private static final Set<String> CLIENT_ROLES = Set.of("user", "assistant");
    private static final int MAX_MESSAGES = 40;
    private static final int MAX_CHARS = 4_000;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ToolLoop assistant;

    public ChatController(ToolLoop assistant) {
        this.assistant = assistant;
    }

    public record ChatRequest(List<ChatMessage> messages, Double temperature) {
    }

    @PostMapping
    public LlmReply chat(@RequestBody ChatRequest request) {
        validate(request);
        try {
            return assistant.run(withSystemPrompt(request), temperature(request), text -> { }, tool -> { });
        } catch (LlmTimeoutException e) {
            throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "The model took too long to answer", e);
        } catch (RestClientException | IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The model call failed", e);
        }
    }

    /**
     * Sends the answer as server-sent events: many "delta" events, a "tool" event for each tool
     * that ran, then one "done" or "error".
     * It blocks its thread for the whole answer, which is cheap because the app uses virtual threads.
     */
    @PostMapping("/stream")
    public void stream(@RequestBody ChatRequest request, HttpServletResponse response) {
        validate(request);
        try {
            var reply = assistant.run(withSystemPrompt(request), temperature(request),
                    text -> sendEvent(response, "delta", Map.of("text", text)),
                    tool -> sendEvent(response, "tool", tool));
            sendEvent(response, "done", reply);
        } catch (UncheckedIOException e) {
            // The browser is gone: the customer pressed Stop or closed the page. The exception
            // has already ended the model call, and there is nobody left to answer.
        } catch (LlmTimeoutException e) {
            fail(response, HttpStatus.GATEWAY_TIMEOUT, "The model took too long to answer", e);
        } catch (RestClientException | IllegalStateException e) {
            fail(response, HttpStatus.BAD_GATEWAY, "The model call failed", e);
        }
    }

    /** After the first event the status 200 is already sent, so an error has to be an event too. */
    private static void fail(HttpServletResponse response, HttpStatus status, String message, Exception cause) {
        if (!response.isCommitted()) {
            throw new ResponseStatusException(status, message, cause);
        }
        try {
            sendEvent(response, "error", Map.of("message", message));
        } catch (UncheckedIOException e) {
            // The browser is gone too.
        }
    }

    private static void sendEvent(HttpServletResponse response, String name, Object data) {
        try {
            if (!response.isCommitted()) {
                response.setContentType("text/event-stream;charset=UTF-8");
                response.setHeader("Cache-Control", "no-cache");
            }
            // JSON escapes line breaks, so the data always fits on one line.
            var event = "event: " + name + "\ndata: " + JSON.writeValueAsString(data) + "\n\n";
            response.getOutputStream().write(event.getBytes(StandardCharsets.UTF_8));
            // Without the flush, the text waits in a buffer and nothing appears to stream.
            response.flushBuffer();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The server owns the system prompt. The browser never sends one. */
    private static List<ChatMessage> withSystemPrompt(ChatRequest request) {
        var messages = new ArrayList<ChatMessage>();
        messages.add(new ChatMessage("system", SYSTEM_PROMPT));
        for (var message : request.messages()) {
            // Copy only these two fields. A browser must not be able to forge a tool call.
            messages.add(new ChatMessage(message.role(), message.content()));
        }
        return messages;
    }

    private static double temperature(ChatRequest request) {
        return request.temperature() == null ? 0.2 : request.temperature();
    }

    private static void validate(ChatRequest request) {
        var messages = request.messages();
        if (messages == null || messages.isEmpty() || messages.size() > MAX_MESSAGES) {
            throw badRequest("Send between 1 and " + MAX_MESSAGES + " messages");
        }
        for (var message : messages) {
            if (message == null || message.role() == null || !CLIENT_ROLES.contains(message.role())) {
                throw badRequest("Role must be user or assistant");
            }
            if (message.content() == null || message.content().isBlank()
                    || message.content().length() > MAX_CHARS) {
                throw badRequest("Each message needs 1 to " + MAX_CHARS + " characters");
            }
        }
        var temperature = request.temperature();
        if (temperature != null && !(temperature >= 0 && temperature <= 2)) {
            throw badRequest("Temperature must be between 0 and 2");
        }
    }

    private static ResponseStatusException badRequest(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
}
