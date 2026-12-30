package com.shopassist.llm;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * One turn of a conversation. Role is "system", "user", "assistant" or "tool".
 * An assistant turn can ask for tools, and a tool turn answers one of those calls.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ChatMessage(
        String role,
        String content,
        @JsonProperty("tool_calls") List<ToolCall> toolCalls,
        @JsonProperty("tool_call_id") String toolCallId) {

    public ChatMessage(String role, String content) {
        this(role, content, null, null);
    }

    public static ChatMessage toolRequest(String content, List<ToolCall> toolCalls) {
        return new ChatMessage("assistant", content, toolCalls, null);
    }

    public static ChatMessage toolResult(String toolCallId, String result) {
        return new ChatMessage("tool", result, null, toolCallId);
    }
}
