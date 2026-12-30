package com.shopassist.extract;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import com.shopassist.extract.SupportRequest.Intent;
import com.shopassist.llm.ChatMessage;
import com.shopassist.llm.LlmClient;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Turns a customer message into a {@link SupportRequest}.
 * The schema makes a usable answer likely. Only the checks in {@link #parse} make it safe to use.
 */
@Component
public class RequestExtractor {

    static final int MAX_ATTEMPTS = 2;

    private static final String INSTRUCTIONS = """
            You read messages that customers send to an online electronics store.
            Return JSON that describes the last customer message.
            - intent: REFUND if they want their money back, ORDER_STATUS if they ask where an order is,
              PRODUCT_PROBLEM if something does not work, POLICY_QUESTION if they ask about the store's rules,
              OTHER for anything else.
            - orderNumber: only the digits, exactly as written. null if the message has none.
            - product: the product as the customer calls it. null if the message has none.
            - summary: one short sentence.
            Never guess a value that is not in the message.
            """;

    /** Written by hand to show what a schema is. Spring AI derives it from the record on Day 5. */
    private static final Map<String, Object> SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of(
                    "intent", Map.of("type", "string", "enum", Arrays.stream(Intent.values()).map(Enum::name).toList()),
                    "orderNumber", Map.of("type", List.of("string", "null")),
                    "product", Map.of("type", List.of("string", "null")),
                    "summary", Map.of("type", "string")),
            "required", List.of("intent", "orderNumber", "product", "summary"),
            "additionalProperties", false);

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final LlmClient llm;

    public RequestExtractor(LlmClient llm) {
        this.llm = llm;
    }

    public Extraction extract(String message) {
        var messages = new ArrayList<ChatMessage>();
        messages.add(new ChatMessage("system", INSTRUCTIONS));
        messages.add(new ChatMessage("user", message));

        int promptTokens = 0;
        int completionTokens = 0;
        String problem = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            var reply = llm.completeJson(messages, "support_request", SCHEMA);
            promptTokens += reply.promptTokens();
            completionTokens += reply.completionTokens();
            if ("length".equals(reply.finishReason())) {
                // The next answer would hit the same limit, so a retry only costs money.
                throw new ExtractionException("The answer was cut off at the token limit");
            }

            var answer = reply.content() == null ? "" : reply.content();
            try {
                return new Extraction(parse(answer, message), attempt, promptTokens, completionTokens);
            } catch (BadOutputException e) {
                problem = e.getMessage();
                // At temperature 0 the same question gets the same answer. The reason makes it a new one.
                messages.add(new ChatMessage("assistant", answer));
                messages.add(new ChatMessage("user",
                        "Your answer was rejected: " + problem + ". Return the corrected JSON only."));
            }
        }
        throw new ExtractionException("No usable answer after " + MAX_ATTEMPTS + " attempts: " + problem);
    }

    /** Three questions: is it JSON of the right shape, is it complete, and does it match the message? */
    private static SupportRequest parse(String answer, String message) {
        SupportRequest raw;
        try {
            raw = JSON.readValue(answer, SupportRequest.class);
        } catch (JacksonException e) {
            throw new BadOutputException("it is not valid JSON for the schema");
        }
        if (raw == null || raw.intent() == null) {
            throw new BadOutputException("intent is missing");
        }
        if (raw.summary() == null || raw.summary().isBlank()) {
            throw new BadOutputException("summary is missing");
        }

        var orderNumber = blankToNull(raw.orderNumber());
        if (orderNumber != null) {
            orderNumber = orderNumber.replaceFirst("^#\\s*", "");
            // A made-up order number has a perfect shape. Only the customer's own words expose it.
            if (!orderNumber.matches("\\d+") || !containsNumber(message, orderNumber)) {
                throw new BadOutputException("orderNumber is not a number from the customer's message");
            }
        }
        return new SupportRequest(raw.intent(), orderNumber, blankToNull(raw.product()), raw.summary().strip());
    }

    /** True for the whole number only: "884" is not in "order 8841". */
    private static boolean containsNumber(String message, String number) {
        return Pattern.compile("(?<!\\d)" + number + "(?!\\d)").matcher(message).find();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    /** Carries the reason back to the retry loop. */
    private static class BadOutputException extends RuntimeException {

        BadOutputException(String reason) {
            super(reason);
        }
    }
}
