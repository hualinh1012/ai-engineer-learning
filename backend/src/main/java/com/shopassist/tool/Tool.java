package com.shopassist.tool;

import java.util.Map;

import tools.jackson.databind.JsonNode;

/** A Java function that the model may ask for. It sees everything here except {@link #run}. */
public interface Tool {

    String name();

    /** Tells the model when to use the tool, so write it as an instruction. */
    String description();

    /** The JSON schema of the arguments. */
    Map<String, Object> parameters();

    /** Returns something that can be written as JSON. The model reads it next. */
    Object run(JsonNode arguments);
}
