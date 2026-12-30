package com.shopassist.chat;

/** One turn as the browser sends it. Role is "user" or "assistant". */
public record ChatMessage(String role, String content) {
}
