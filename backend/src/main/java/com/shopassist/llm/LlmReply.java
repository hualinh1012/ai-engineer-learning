package com.shopassist.llm;

import java.util.List;

/** What we keep from a model call: the text, what it cost, and the tools it asks for. */
public record LlmReply(
        String content,
        String finishReason,
        int promptTokens,
        int completionTokens,
        long latencyMs,
        List<ToolCall> toolCalls) {
}
