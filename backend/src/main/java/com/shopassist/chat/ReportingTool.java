package com.shopassist.chat;

import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.execution.ToolExecutionException;
import tools.jackson.core.JacksonException;

/** Wraps a tool to tell the page about each call, and to keep exception messages away from the model. */
class ReportingTool implements ToolCallback {

    private static final Logger log = LoggerFactory.getLogger(ReportingTool.class);

    private final ToolCallback tool;
    private final Consumer<ToolUse> onUse;

    ReportingTool(ToolCallback tool, Consumer<ToolUse> onUse) {
        this.tool = tool;
        this.onUse = onUse;
    }

    @Override
    public ToolDefinition getToolDefinition() {
        return tool.getToolDefinition();
    }

    @Override
    public String call(String arguments) {
        return call(arguments, null);
    }

    @Override
    public String call(String arguments, ToolContext context) {
        String result;
        try {
            result = tool.call(arguments, context);
        } catch (ToolExecutionException e) {
            // By default Spring AI sends e.getMessage() to the model, which could repeat it to the customer.
            log.warn("Tool {} failed", getToolDefinition().name(), e);
            result = e.getCause() instanceof JacksonException
                    ? "{\"error\":\"The arguments are not valid JSON\"}"
                    : "{\"error\":\"The tool failed. Tell the customer that this is not available right now.\"}";
        }
        onUse.accept(new ToolUse(getToolDefinition().name(), arguments, result));
        return result;
    }
}
