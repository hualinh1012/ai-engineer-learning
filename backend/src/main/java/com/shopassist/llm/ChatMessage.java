package com.shopassist.llm;

/** One turn of a conversation. Role is "system", "user" or "assistant". */
public record ChatMessage(String role, String content) {
}
