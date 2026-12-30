package com.shopassist.llm;

/** What we keep from a model call: the text, and what it cost. */
public record LlmReply(
        String content,
        String finishReason,
        int promptTokens,
        int completionTokens,
        long latencyMs) {
}
