package com.shopassist.chat;

/** One finished tool call, for the page to show. */
public record ToolUse(String name, String arguments, String result) {
}
