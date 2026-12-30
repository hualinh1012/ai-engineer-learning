package com.shopassist.llm;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * The whole "AI integration" of Day 1: one HTTP POST.
 * The call is stateless. The model knows only what is in {@code messages}.
 */
@Component
public class LlmClient {

    private static final int MAX_OUTPUT_TOKENS = 800;

    private final RestClient http;
    private final LlmProperties props;

    public LlmClient(LlmProperties props) {
        this.props = props;
        var requestFactory = new JdkClientHttpRequestFactory();
        requestFactory.setReadTimeout(props.timeout());
        this.http = RestClient.builder()
                .baseUrl(props.baseUrl())
                .requestFactory(requestFactory)
                .defaultHeader("Authorization", "Bearer " + props.apiKey())
                .build();
    }

    public LlmReply complete(List<ChatMessage> messages, double temperature) {
        var effort = props.reasoningEffort();
        var request = new CompletionRequest(
                props.model(),
                messages,
                temperature,
                MAX_OUTPUT_TOKENS,
                effort == null || effort.isBlank() ? null : effort);

        long start = System.nanoTime();
        var response = http.post()
                .uri("/chat/completions")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(CompletionResponse.class);
        long latencyMs = (System.nanoTime() - start) / 1_000_000;

        if (response == null || response.choices() == null || response.choices().isEmpty()) {
            throw new IllegalStateException("The model returned no choices");
        }
        var choice = response.choices().getFirst();
        var usage = response.usage() == null ? new Usage(0, 0) : response.usage();
        return new LlmReply(
                choice.message().content(),
                choice.finishReason(),
                usage.promptTokens(),
                usage.completionTokens(),
                latencyMs);
    }

    // The wire format of an OpenAI-compatible /chat/completions endpoint.

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record CompletionRequest(
            String model,
            List<ChatMessage> messages,
            double temperature,
            @JsonProperty("max_tokens") int maxTokens,
            @JsonProperty("reasoning_effort") String reasoningEffort) {
    }

    record CompletionResponse(List<Choice> choices, Usage usage) {
    }

    record Choice(ChatMessage message, @JsonProperty("finish_reason") String finishReason) {
    }

    record Usage(
            @JsonProperty("prompt_tokens") int promptTokens,
            @JsonProperty("completion_tokens") int completionTokens) {
    }
}
