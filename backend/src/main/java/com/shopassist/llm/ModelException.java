package com.shopassist.llm;

/** The model call failed. It hides which library made the call. */
public class ModelException extends RuntimeException {

    public ModelException(String message, Throwable cause) {
        super(message, cause);
    }
}
