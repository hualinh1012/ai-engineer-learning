package com.shopassist.llm;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Puts streamed tool calls back together. The first piece of a call has its id and name,
 * and the later pieces only add characters to its arguments.
 */
class ToolCallAssembler {

    private static class Partial {
        String id;
        String name;
        final StringBuilder arguments = new StringBuilder();
    }

    private final List<Partial> calls = new ArrayList<>();
    private final Map<Integer, Partial> latestAtIndex = new HashMap<>();

    void add(int index, String id, String name, String arguments) {
        var call = latestAtIndex.get(index);
        // Some servers give every call index 0, so a new id also means a new call.
        if (call == null || (id != null && !id.isEmpty() && !id.equals(call.id))) {
            call = new Partial();
            call.id = id == null || id.isEmpty() ? "call_" + calls.size() : id;
            calls.add(call);
            latestAtIndex.put(index, call);
        }
        if (name != null && !name.isEmpty()) {
            call.name = name;
        }
        if (arguments != null) {
            call.arguments.append(arguments);
        }
    }

    List<ToolCall> finish() {
        return calls.stream()
                .map(call -> ToolCall.of(call.id, call.name == null ? "" : call.name, call.arguments.toString()))
                .toList();
    }
}
