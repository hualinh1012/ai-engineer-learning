package com.shopassist.chat;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.shopassist.llm.ChatMessage;
import com.shopassist.llm.LlmClient;
import com.shopassist.llm.LlmReply;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/chat")
public class ChatController {

    /** Says nothing about the refund policy. Exercise 3 depends on that gap. */
    static final String SYSTEM_PROMPT = """
            You are ShopAssist, the support assistant of Volt & Wire, an online electronics store.
            Answer in at most three short sentences.
            """;

    private static final Set<String> CLIENT_ROLES = Set.of("user", "assistant");
    private static final int MAX_MESSAGES = 40;
    private static final int MAX_CHARS = 4_000;

    private final LlmClient llm;

    public ChatController(LlmClient llm) {
        this.llm = llm;
    }

    public record ChatRequest(List<ChatMessage> messages, Double temperature) {
    }

    @PostMapping
    public LlmReply chat(@RequestBody ChatRequest request) {
        validate(request);

        // The server owns the system prompt. The browser never sends one.
        var messages = new ArrayList<ChatMessage>();
        messages.add(new ChatMessage("system", SYSTEM_PROMPT));
        messages.addAll(request.messages());

        double temperature = request.temperature() == null ? 0.2 : request.temperature();
        try {
            return llm.complete(messages, temperature);
        } catch (RestClientException | IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The model call failed", e);
        }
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
