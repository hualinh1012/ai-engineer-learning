package com.shopassist.extract;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import com.shopassist.llm.ModelException;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.stereotype.Component;

/**
 * Turns a customer message into a {@link SupportRequest}.
 * The schema makes a usable answer likely. Only the checks in {@link #parse} make it safe to use.
 * Spring AI has its own retry, {@code entity(type, spec -> spec.validateSchema())}. It checks the shape
 * only, so it cannot know that an order number is made up, and that is why this loop is still here.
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

    /** Makes the schema from the record, and the record from the answer. */
    private static final BeanOutputConverter<SupportRequest> CONVERTER =
            new BeanOutputConverter<>(SupportRequest.class);

    private final ChatClient client;

    public RequestExtractor(ChatClient.Builder client) {
        this.client = client.build();
    }

    public Extraction extract(String message) {
        var messages = new ArrayList<Message>();
        messages.add(new SystemMessage(INSTRUCTIONS));
        messages.add(new UserMessage(message));

        int promptTokens = 0;
        int completionTokens = 0;
        String problem = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            var reply = call(messages);
            promptTokens += reply.getMetadata().getUsage().getPromptTokens();
            completionTokens += reply.getMetadata().getUsage().getCompletionTokens();
            if ("length".equalsIgnoreCase(reply.getResult().getMetadata().getFinishReason())) {
                // The next answer would hit the same limit, so a retry only costs money.
                throw new ExtractionException("The answer was cut off at the token limit");
            }

            var text = reply.getResult().getOutput().getText();
            var answer = text == null ? "" : text;
            try {
                return new Extraction(parse(answer, message), attempt, promptTokens, completionTokens);
            } catch (BadOutputException e) {
                problem = e.getMessage();
                // At temperature 0 the same question gets the same answer. The reason makes it a new one.
                messages.add(new AssistantMessage(answer));
                messages.add(new UserMessage(
                        "Your answer was rejected: " + problem + ". Return the corrected JSON only."));
            }
        }
        throw new ExtractionException("No usable answer after " + MAX_ATTEMPTS + " attempts: " + problem);
    }

    private ChatResponse call(List<Message> messages) {
        ChatResponse reply;
        try {
            reply = client.prompt()
                    .messages(messages)
                    .options(OpenAiChatOptions.builder().temperature(0.0).outputSchema(CONVERTER.getJsonSchema()))
                    .call()
                    .chatResponse();
        } catch (RuntimeException e) {
            throw new ModelException("The model call failed", e);
        }
        if (reply == null || reply.getResult() == null) {
            throw new ModelException("The model returned no answer", null);
        }
        return reply;
    }

    /** Three questions: is it JSON of the right shape, is it complete, and does it match the message? */
    private static SupportRequest parse(String answer, String message) {
        SupportRequest raw;
        try {
            raw = CONVERTER.convert(answer);
        } catch (RuntimeException e) {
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
