package com.shopassist.llm;

import java.util.Map;

/** What the model gets to know about a tool. */
public record ToolDefinition(String type, Function function) {

    public record Function(String name, String description, Map<String, Object> parameters) {
    }

    public static ToolDefinition of(String name, String description, Map<String, Object> parameters) {
        return new ToolDefinition("function", new Function(name, description, parameters));
    }
}
