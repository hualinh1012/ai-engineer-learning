package com.shopassist.llm;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * The whole "AI integration": one HTTP POST. {@link #complete} waits for the full answer (Day 1),
 * {@link #stream} hands over each piece as the model writes it (Day 2),
 * {@link #completeJson} asks for an answer that follows a JSON schema (Day 3).
 * The call is stateless. The model knows only what is in {@code messages}.
 */
@Component
public class LlmClient {

    private static final int MAX_OUTPUT_TOKENS = 800;

    private static final JsonMapper JSON = JsonMapper.builder().build();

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
        return complete(request(messages, temperature, false, null));
    }

    /**
     * Asks for JSON that follows the schema. Not every provider and model enforces it,
     * and a cut-off answer is never valid, so the caller still has to check the content.
     */
    public LlmReply completeJson(List<ChatMessage> messages, String schemaName, Map<String, Object> schema) {
        var format = new ResponseFormat("json_schema", new JsonSchema(schemaName, true, schema));
        return complete(request(messages, 0, false, format));
    }

    private LlmReply complete(CompletionRequest request) {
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

    /**
     * Calls {@code onText} with each piece of the answer, then returns the whole reply.
     * If {@code onText} throws, the connection closes, and that is what makes the model stop.
     */
    public LlmReply stream(List<ChatMessage> messages, double temperature, Consumer<String> onText) {
        long start = System.nanoTime();
        try {
            return http.post()
                    .uri("/chat/completions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request(messages, temperature, true, null))
                    // "false": we close the body. Spring would first read the rest of the answer.
                    .exchange((sent, response) -> {
                        try (var body = response.getBody()) {
                            if (!response.getStatusCode().is2xxSuccessful()) {
                                throw new IllegalStateException(
                                        "The model answered with status " + response.getStatusCode().value());
                            }
                            return readStream(body, start, onText);
                        }
                    }, false);
        } catch (ResourceAccessException e) {
            if (e.getCause() instanceof HttpTimeoutException) {
                throw new LlmTimeoutException(e);
            }
            throw e;
        }
    }

    /** Reads server-sent events: lines of "data: {json}", with "data: [DONE]" at the end. */
    private LlmReply readStream(InputStream body, long start, Consumer<String> onText) throws IOException {
        var content = new StringBuilder();
        String finishReason = null;
        var usage = new Usage(0, 0);

        try (var watchdog = new StreamWatchdog(body, start, props.timeout(), props.idleTimeout())) {
            var lines = new BufferedReader(new InputStreamReader(body, StandardCharsets.UTF_8));
            try {
                String line;
                while ((line = lines.readLine()) != null) {
                    watchdog.sawData();
                    if (!line.startsWith("data:")) {
                        continue;
                    }
                    var data = line.substring("data:".length()).strip();
                    if (data.equals("[DONE]")) {
                        break;
                    }
                    var chunk = JSON.readValue(data, StreamChunk.class);
                    if (chunk.usage() != null) {
                        usage = chunk.usage();
                    }
                    // The chunk that carries the usage has no choices.
                    if (chunk.choices() == null || chunk.choices().isEmpty()) {
                        continue;
                    }
                    var choice = chunk.choices().getFirst();
                    if (choice.finishReason() != null) {
                        finishReason = choice.finishReason();
                    }
                    var text = choice.delta() == null ? null : choice.delta().content();
                    if (text != null && !text.isEmpty()) {
                        content.append(text);
                        onText.accept(text);
                    }
                }
            } catch (IOException e) {
                if (watchdog.fired()) {
                    throw new LlmTimeoutException(e);
                }
                throw e;
            } catch (JacksonException e) {
                throw new IllegalStateException("The model sent a chunk that is not valid JSON", e);
            }
            if (watchdog.fired()) {
                throw new LlmTimeoutException(null);
            }
        }

        // The status was 200 long ago, so a missing finish reason is the only sign of a broken answer.
        if (finishReason == null) {
            throw new IllegalStateException("The model's answer broke off");
        }
        long latencyMs = (System.nanoTime() - start) / 1_000_000;
        return new LlmReply(
                content.toString(), finishReason, usage.promptTokens(), usage.completionTokens(), latencyMs);
    }

    private CompletionRequest request(
            List<ChatMessage> messages, double temperature, boolean stream, ResponseFormat format) {
        var effort = props.reasoningEffort();
        return new CompletionRequest(
                props.model(),
                messages,
                temperature,
                MAX_OUTPUT_TOKENS,
                effort == null || effort.isBlank() ? null : effort,
                stream ? true : null,
                stream ? new StreamOptions(true) : null,
                format);
    }

    // The wire format of an OpenAI-compatible /chat/completions endpoint.

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record CompletionRequest(
            String model,
            List<ChatMessage> messages,
            double temperature,
            @JsonProperty("max_tokens") int maxTokens,
            @JsonProperty("reasoning_effort") String reasoningEffort,
            Boolean stream,
            @JsonProperty("stream_options") StreamOptions streamOptions,
            @JsonProperty("response_format") ResponseFormat responseFormat) {
    }

    record ResponseFormat(String type, @JsonProperty("json_schema") JsonSchema jsonSchema) {
    }

    record JsonSchema(String name, boolean strict, Map<String, Object> schema) {
    }

    /** Without this, a streamed answer does not say how many tokens it used. */
    record StreamOptions(@JsonProperty("include_usage") boolean includeUsage) {
    }

    record StreamChunk(List<StreamChoice> choices, Usage usage) {
    }

    record StreamChoice(Delta delta, @JsonProperty("finish_reason") String finishReason) {
    }

    record Delta(String content) {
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
