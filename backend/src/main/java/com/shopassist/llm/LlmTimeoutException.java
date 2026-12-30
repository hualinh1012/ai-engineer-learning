package com.shopassist.llm;

/** The model was silent for too long, or the whole answer took too long. */
public class LlmTimeoutException extends RuntimeException {

    public LlmTimeoutException(Throwable cause) {
        super("The model took too long to answer", cause);
    }
}
