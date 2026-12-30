package com.shopassist.llm;

/** The model's request to run a function. It is only a request: the model cannot run anything. */
public record ToolCall(String id, String type, Function function) {

    /** The arguments are JSON inside a string, written by the model. Do not trust them. */
    public record Function(String name, String arguments) {
    }

    public static ToolCall of(String id, String name, String arguments) {
        return new ToolCall(id, "function", new Function(name, arguments));
    }
}
