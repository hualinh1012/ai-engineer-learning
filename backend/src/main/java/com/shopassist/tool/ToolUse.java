package com.shopassist.tool;

/** One finished tool call, for the page to show. */
public record ToolUse(String name, String arguments, String result) {
}
