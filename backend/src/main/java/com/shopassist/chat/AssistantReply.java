package com.shopassist.chat;

/** The whole answer, and what it cost over all model calls. */
public record AssistantReply(
        String content, String finishReason, int promptTokens, int completionTokens, long latencyMs) {
}
